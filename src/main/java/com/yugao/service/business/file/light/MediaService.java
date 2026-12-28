package com.yugao.service.business.file.light;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.EventTopics;
import com.yugao.domain.event.Event;
import com.yugao.domain.file.Compression;
import com.yugao.domain.file.UploadFile;
import com.yugao.domain.system.SystemSetting;
import com.yugao.enums.LightEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.event.EventSubscriber;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.file.UploadFileMapper;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.file.FileNames;
import com.yugao.service.business.file.ImageProbe;
import com.yugao.service.business.file.UploadSettings;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.vo.file.MediaStatusVO;
import com.yugao.vo.file.MediaStatusVO.Saved;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 图片和视频传上来以后压小。真正动手的是另一个容器（media 文件夹里的小程序），这里只管排队、记结果、换文件。
 * 谁在等、谁压好了，数据库说了算；Redis 里的队丢了会重新排上，那个容器没开着也只是一直用原来的。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService implements EventSubscriber {

    /** 换好以后，原来的再留这么久，给正在看、正在下载的人用完。备份也来得及 */
    private static final Duration KEEP_FIRST = Duration.ofHours(6);
    /** 正在压旧文件，值是一共有多少个。没有或者是 0 就是没在压 */
    private static final String OLDER = "media.older";
    /** 队里最多排这么多，别的留在数据库里慢慢来 */
    private static final int MOST_QUEUED = 100, OLDER_AT_ONCE = 20;
    private static final int FAILED_SHOWN = 50;
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{8}");

    /** 那一头的报告，见 media/queue.go。看过了 LOOK，有更小的一份 LIGHT，不用换 KEPT，没办成 FAILED */
    record Report(String type, String key, String token, String note, String mime, Integer width, Integer height,
                  Integer seconds, boolean poster, boolean playable) {
    }

    private final UploadFileMapper files;
    private final FileStore store;
    private final MediaQueue queue;
    private final UploadSettings settings;
    private final SystemSettingMapper values;
    private final ObjectMapper objectMapper;

    /** 刚收到的文件要不要压。存进数据库之前先问这个 */
    public LightEnum plan(UploadFile file) {
        return (file.getImage() || file.isVideo()) && settings.compression().enabled() ? LightEnum.WAITING : LightEnum.NONE;
    }

    /** 存进数据库以后，马上排上 */
    public void enqueue(UploadFile file) {
        if (file.getLight() != null && file.getLight().isWaiting())
            queue.add(file, settings.compression());
    }

    /** 文件删掉了，不用压了 */
    public void forget(String key) {
        queue.remove(key);
    }

    public int percent(UploadFile file) {
        return queue.percent(file.getFileKey());
    }

    public boolean isWorking() {
        MediaQueue.Alive alive = queue.alive();
        return alive != null && !StringUtils.hasText(alive.problem());
    }

    @Override
    public Map<String, Handler> topics() {
        return Map.of(EventTopics.MEDIA_DONE, event -> done(event.getPayloadAs(Report.class, objectMapper)));
    }

    /** 收到一份报告。可能收到两遍，也可能文件刚刚被删掉，所以每一步都看数据库现在是什么样。 */
    void done(Report report) throws IOException {
        if (report == null || report.key() == null || report.token() == null || !TOKEN.matcher(report.token()).matches()) {
            log.warn("压缩的报告看不懂：{}", report);
            return;
        }
        UploadFile file = files.selectOne(new LambdaQueryWrapper<UploadFile>().eq(UploadFile::getFileKey, report.key()).eq(UploadFile::getStatus, 1));
        if (file == null || !file.getLight().isWaiting()) {
            if (FileNames.isKey(report.key()))
                store.discard(report.key(), report.token());
            return;
        }
        file.setPoster(report.poster() && store.takePoster(file.getFileKey(), report.token()) || Boolean.TRUE.equals(file.getPoster()));
        if (file.isVideo() && report.seconds() != null && report.seconds() > 0) {
            file.setSeconds(report.seconds());
            file.setPlayable(report.playable());
            file.setWidth(report.width());
            file.setHeight(report.height());
        }
        file.setLightTime(new Date());
        int changed = switch (report.type()) {
            case "LOOK" -> files.updateLight(file);
            case "KEPT" -> {
                file.setLight(LightEnum.KEPT);
                yield files.updateLight(file);
            }
            case "LIGHT" -> switchTo(file, report);
            default -> {
                file.setLight(LightEnum.FAILED);
                file.setLightNote(report.note());
                yield files.updateLight(file);
            }
        };
        // 就在这一会儿里被删掉了，刚搬过去的也不能留
        if (changed == 0 && files.selectCount(new LambdaQueryWrapper<UploadFile>().eq(UploadFile::getId, file.getId()).eq(UploadFile::getStatus, 1)) == 0)
            store.deleteAll(file.getFileKey());
    }

    private int switchTo(UploadFile file, Report report) throws IOException {
        String key = file.getFileKey();
        // 搬走之前后端停过太久，做好的已经过期清掉了：什么都不改，过一会儿会重新排上
        if (!store.take(key, report.token()))
            return 1;
        Path made = store.path(key, report.token());
        String extension = "mp4", mime = "video/mp4";
        if (file.getImage()) {
            ImageProbe.Image image;
            try (var content = Files.newInputStream(made)) {
                image = ImageProbe.probe(content);
            }
            if (image == null || !"image/webp".equals(image.mime())) {
                Files.deleteIfExists(made);
                file.setLight(LightEnum.FAILED);
                file.setLightNote("broken");
                return files.updateLight(file);
            }
            extension = "webp";
            mime = image.mime();
            file.setWidth(image.width());
            file.setHeight(image.height());
        }
        file.setFirstSize(file.getSize());
        file.setFirstMime(file.getMime());
        file.setSize(Files.size(made));
        file.setMime(mime);
        file.setName(FileNames.withExtension(file.getName(), extension));
        file.setVersion(report.token());
        file.setPlayable(true);
        file.setLight(LightEnum.SWITCHED);
        int changed = files.updateLight(file);
        if (changed == 0)
            Files.deleteIfExists(made);
        return changed;
    }

    /** 数据库里等着的，补到队里去：Redis 清空过、那个容器刚开起来、旧文件一批一批地放，都靠这里。 */
    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "PT20S")
    public void feed() {
        Compression how = settings.compression();
        if (!how.enabled()) {
            putBack(List.of(LightEnum.WAITING, LightEnum.OLDER));
            if (olderTotal() > 0)
                values.upsert(OLDER, "0", null);
            return;
        }
        if (olderTotal() > 0 && files.countLight(LightEnum.OLDER) < OLDER_AT_ONCE / 4 && files.markOlder(OLDER_AT_ONCE) == 0
                && files.countLight(LightEnum.OLDER) == 0)
            values.upsert(OLDER, "0", null);
        files.selectWaiting(MOST_QUEUED).forEach(file -> queue.add(file, how));
    }

    /** 不压了，回到没压过的样子 */
    private void putBack(List<LightEnum> from) {
        for (UploadFile file : files.selectList(new LambdaQueryWrapper<UploadFile>().in(UploadFile::getLight, from).last("LIMIT 500"))) {
            if (files.putBack(file.getId()) > 0)
                queue.remove(file.getFileKey());
        }
    }

    /** 换好一阵子的，原来的那一份删掉 */
    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT10M")
    public void dropFirst() throws IOException {
        for (UploadFile file : files.selectList(new LambdaQueryWrapper<UploadFile>().eq(UploadFile::getLight, LightEnum.SWITCHED)
                .lt(UploadFile::getLightTime, Date.from(Instant.now().minus(KEEP_FIRST))).last("LIMIT 500"))) {
            store.keepOnly(file.getFileKey(), file.getVersion());
            files.finishSwitch(file.getId());
        }
    }

    public MediaStatusVO status() {
        MediaQueue.Alive alive = queue.alive();
        Map<Boolean, Saved> saved = files.saved().stream().collect(Collectors.toMap(Saved::image, Function.identity()));
        List<MediaQueue.Now> now = queue.now();
        Map<String, UploadFile> doing = now.isEmpty() ? Map.of() : files.selectList(new LambdaQueryWrapper<UploadFile>()
                .in(UploadFile::getFileKey, now.stream().map(MediaQueue.Now::key).toList()).eq(UploadFile::getStatus, 1)).stream()
                .collect(Collectors.toMap(UploadFile::getFileKey, Function.identity()));
        List<UploadFile> failed = files.selectList(new LambdaQueryWrapper<UploadFile>().eq(UploadFile::getLight, LightEnum.FAILED)
                .eq(UploadFile::getStatus, 1).orderByDesc(UploadFile::getId).last("LIMIT " + FAILED_SHOWN));
        long total = olderTotal();
        return new MediaStatusVO(alive != null, alive == null ? null : alive.problem(),
                now.stream().filter(one -> doing.containsKey(one.key())).map(one -> {
                    UploadFile file = doing.get(one.key());
                    return new MediaStatusVO.Now(file.getFileKey(), file.getName(), file.getImage(), file.getSize(), one.percent());
                }).toList(),
                files.countLight(LightEnum.WAITING), new MediaStatusVO.Older(total > 0, files.countOlder(), total),
                saved.getOrDefault(true, new Saved(true, 0, 0, 0)), saved.getOrDefault(false, new Saved(false, 0, 0, 0)),
                failed.size() < FAILED_SHOWN ? failed.size() : files.countLight(LightEnum.FAILED),
                failed.stream().map(file -> new MediaStatusVO.Failed(file.getFileKey(), file.getName(), file.getImage(), file.getSize(), file.getLightNote(), file.getLightTime())).toList());
    }

    /** key 是空的就是全部再试一次 */
    public void retry(String key) {
        Compression how = mustBeOn();
        List<UploadFile> again = files.selectList(new LambdaQueryWrapper<UploadFile>().eq(UploadFile::getLight, LightEnum.FAILED)
                .eq(UploadFile::getStatus, 1).eq(key != null, UploadFile::getFileKey, key));
        int count = 0;
        for (UploadFile file : again) {
            if (files.retry(file.getId()) == 0)
                continue;
            file.setLight(LightEnum.WAITING);
            // 太多的先不排，feed 会一批一批地补
            if (count++ < MOST_QUEUED)
                queue.add(file, how);
        }
        if (count == 0)
            throw new BusinessException(ResultCodeEnum.NOTHING_TO_RETRY);
        if (key != null)
            AdminNote.about(again.getFirst().getName());
        else
            AdminNote.add("count", count);
    }

    /** 以前传的也压一遍，排在新传的后面，一次只放一小批 */
    public void startOlder(Long userId) {
        mustBeOn();
        long count = files.countOlder();
        if (olderTotal() > 0 || count == 0) {
            AdminNote.skip();
            return;
        }
        values.upsert(OLDER, String.valueOf(count), userId);
        AdminNote.add("count", count);
        feed();
    }

    public void stopOlder(Long userId) {
        if (olderTotal() == 0)
            AdminNote.skip();
        values.upsert(OLDER, "0", userId);
        putBack(List.of(LightEnum.OLDER));
        AdminNote.add("left", files.countOlder());
    }

    private Compression mustBeOn() {
        Compression how = settings.compression();
        if (!how.enabled())
            throw new BusinessException(ResultCodeEnum.COMPRESSION_OFF);
        return how;
    }

    private long olderTotal() {
        SystemSetting row = values.selectById(OLDER);
        return row == null || row.getSettingValue() == null ? 0 : Long.parseLong(row.getSettingValue());
    }
}
