package com.yugao.service.business.file;

import com.yugao.domain.file.Compression;
import com.yugao.domain.file.UploadSize;
import com.yugao.domain.system.SystemSetting;
import com.yugao.domain.title.Title;
import com.yugao.dto.system.CompressionDTO;
import com.yugao.dto.system.UploadLimitsDTO;
import com.yugao.dto.system.UploadLimitsDTO.Change;
import com.yugao.enums.CompressQualityEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.mapper.title.TitleMapper;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.util.serialize.SerializeUtil;
import com.yugao.vo.file.FileLimitVO;
import com.yugao.vo.file.NextLevelVO;
import com.yugao.vo.system.UploadSettingsVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 上传能传多大、存下来以后要不要压缩，站长在后台“图片和视频”里改。
 * 还没有等级的人能传多大在 system_setting，每个称号的在 title。用的时候现查，不留在内存里，所以几台后端改完马上都一样。
 */
@Service
@RequiredArgsConstructor
public class UploadSettings {

    static final long MB = 1024 * 1024;
    static final String IMAGE = "upload.image-mb";
    static final String FILE = "upload.file-mb";
    static final String SPACE = "upload.space-mb";
    static final String COMPRESS = "upload.compress";
    static final String QUALITY = "upload.quality";
    static final String MAX_SIDE = "upload.max-side";
    static final Compression COMPRESSION = new Compression(true, CompressQualityEnum.BALANCED, 1920);
    /** 一个人最多能存 1 TB，再大就是填错了 */
    static final int MAX_SPACE_MB = 1024 * 1024;

    private final SystemSettingMapper settings;
    private final TitleMapper titles;

    @Value("${gforo.files.max-file-mb}")
    private int maxFileMb;

    private UploadSize most() {
        return new UploadSize(maxFileMb, maxFileMb, MAX_SPACE_MB);
    }

    /** 还没有等级的人 */
    private UploadSize start() {
        Map<String, String> saved = values(IMAGE, FILE, SPACE);
        return new UploadSize(number(saved, IMAGE), number(saved, FILE), number(saved, SPACE));
    }

    private Map<String, String> values(String... keys) {
        return settings.selectByIds(Arrays.asList(keys)).stream().filter(row -> row.getSettingValue() != null)
                .collect(Collectors.toMap(SystemSetting::getSettingKey, SystemSetting::getSettingValue));
    }

    /** V25 已经写好了，后台也不能清空。有人在数据库里弄坏了，就当作 1，不当作没有上限 */
    private static Integer number(Map<String, String> saved, String key) {
        try {
            return Integer.valueOf(saved.getOrDefault(key, "1"));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** 这个人现在能传多大，三样都有。有好几个称号的，每一样都按最大的算 */
    public UploadSize of(Long userId) {
        UploadSize byTitles = titles.selectUploadSize(userId);
        return (byTitles == null ? start() : start().orMore(byTitles)).atMost(most());
    }

    /** 再升到哪一级会比 mine 大，三样各看各的。已经最大了就是 null */
    public FileLimitVO.Next next(Long userId, UploadSize mine) {
        List<TitleMapper.Ahead> ahead = titles.selectAhead(userId, mine);
        return new FileLimitVO.Next(first(ahead, TitleMapper.Ahead::imageMb, mine.imageMb(), maxFileMb),
                first(ahead, TitleMapper.Ahead::fileMb, mine.fileMb(), maxFileMb), first(ahead, TitleMapper.Ahead::spaceMb, mine.spaceMb(), MAX_SPACE_MB));
    }

    private static NextLevelVO first(List<TitleMapper.Ahead> ahead, Function<TitleMapper.Ahead, Integer> size, int mine, int most) {
        return mine >= most ? null : ahead.stream().filter(level -> size.apply(level) != null && size.apply(level) > mine).findFirst()
                .map(level -> new NextLevelVO(level.name(), Math.min(most, size.apply(level)) * MB, level.exp())).orElse(null);
    }

    /** 每一级的人能传多大：空着的跟着低一级。只有等级，别的称号有多少就是多少 */
    public Map<Long, UploadSize> byLevel() {
        Map<Long, UploadSize> sizes = new HashMap<>();
        UploadSize reached = start();
        for (Title title : titles.selectWithLimits()) {
            if (title.getConditionType() != TitleConditionTypeEnum.EXP)
                continue;
            reached = reached.orMore(title.uploadSize());
            sizes.put(title.getId(), reached.atMost(most()));
        }
        return sizes;
    }

    public Compression compression() {
        Map<String, String> saved = values(COMPRESS, QUALITY, MAX_SIDE);
        return new Compression(Boolean.parseBoolean(saved.getOrDefault(COMPRESS, String.valueOf(COMPRESSION.enabled()))),
                CompressQualityEnum.valueOf(saved.getOrDefault(QUALITY, COMPRESSION.quality().name())),
                Integer.parseInt(saved.getOrDefault(MAX_SIDE, String.valueOf(COMPRESSION.maxSide()))));
    }

    @Transactional
    public void saveCompression(CompressionDTO dto, Long userId) {
        Compression before = compression(), after = new Compression(dto.enabled(), dto.quality(), dto.maxSide());
        if (before.equals(after))
            AdminNote.skip();
        settings.upsert(COMPRESS, dto.enabled().toString(), userId);
        settings.upsert(QUALITY, dto.quality().name(), userId);
        settings.upsert(MAX_SIDE, dto.maxSide().toString(), userId);
        AdminNote.add("before", before);
        AdminNote.add("after", after);
    }

    public UploadSettingsVO view() {
        UploadSize start = start();
        List<Title> all = titles.selectWithLimits();
        Date updated = settings.selectByIds(List.of(IMAGE, FILE, SPACE)).stream().map(SystemSetting::getUpdateTime)
                .filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        return new UploadSettingsVO(start, most(), all.stream().map(title -> new UploadSettingsVO.Row(title.getId(), title.getName(), title.getDescription(), title.getIconUrl(),
                title.getEffect(), title.getConditionType(), title.getConditionValue(), title.getImageMb(), title.getFileMb(), title.getSpaceMb())).toList(),
                version(start, all), updated, compression());
    }

    /** 保存之前先看看，这样改会让多少人变少 */
    @Transactional(readOnly = true)
    public UploadSettingsVO.Effect check(UploadLimitsDTO dto) {
        UploadSize start = start();
        List<Title> all = titles.selectWithLimits();
        Map<Long, Change> changes = changes(dto, start, all);
        List<BeforeAfter> both = all.stream().map(title -> new BeforeAfter(title.getId(), title.uploadSize(),
                changes.containsKey(title.getId()) ? changes.get(title.getId()).size() : title.uploadSize())).toList();
        return titles.countLosing(start, dto.start(), SerializeUtil.toJson(both), most());
    }

    /** 一个称号改之前和改之后，给 countLosing 用 */
    private record BeforeAfter(Long id, UploadSize before, UploadSize after) {}

    /** 只有打开页面以后没人改过才存。先锁住再比，两个人同时按保存，后到的那个会被告知。 */
    @Transactional
    public void save(UploadLimitsDTO dto, Long userId) {
        settings.lock(IMAGE);
        UploadSize start = start();
        List<Title> all = titles.selectWithLimitsForUpdate();
        Map<Long, Change> changes = changes(dto, start, all);

        List<Map<String, Object>> log = new ArrayList<>();
        note(log, null, start, dto.start());
        for (Title title : all) {
            Change change = changes.get(title.getId());
            if (change != null && note(log, title.getName(), title.uploadSize(), change.size()))
                titles.updateUploadSize(title.getId(), change.size());
        }
        if (log.isEmpty()) {
            AdminNote.skip();
            return;
        }
        settings.upsert(IMAGE, dto.start().imageMb().toString(), userId);
        settings.upsert(FILE, dto.start().fileMb().toString(), userId);
        settings.upsert(SPACE, dto.start().spaceMb().toString(), userId);
        AdminNote.add("sizes", log);
    }

    /** 改了哪几样、从多少改到多少。name 是空的，就是还没有等级的人 */
    private static boolean note(List<Map<String, Object>> log, String name, UploadSize before, UploadSize after) {
        if (before.equals(after))
            return false;
        Map<String, Object> row = new LinkedHashMap<>();
        if (name != null)
            row.put("name", name);
        row.put("before", Arrays.asList(before.imageMb(), before.fileMb(), before.spaceMb()));
        row.put("after", Arrays.asList(after.imageMb(), after.fileMb(), after.spaceMb()));
        log.add(row);
        return true;
    }

    private Map<Long, Change> changes(UploadLimitsDTO dto, UploadSize start, List<Title> all) {
        UploadSize first = dto.start();
        if (first.imageMb() == null || first.fileMb() == null || first.spaceMb() == null)
            throw new BusinessException(ResultCodeEnum.UPLOAD_LIMIT_RANGE);
        checkRange(first);
        dto.titles().forEach(change -> checkRange(change.size()));
        // 少了一个称号、多了一级，也是有人改过
        if (!version(start, all).equals(dto.version()))
            throw new BusinessException(ResultCodeEnum.UPLOAD_LIMITS_CHANGED);
        Map<Long, Title> known = all.stream().collect(Collectors.toMap(Title::getId, Function.identity()));
        Map<Long, Change> changes = new HashMap<>();
        for (Change change : dto.titles())
            if (!known.containsKey(change.id()) || changes.put(change.id(), change) != null)
                throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        return changes;
    }

    private void checkRange(UploadSize size) {
        checkRange(size.imageMb(), maxFileMb);
        checkRange(size.fileMb(), maxFileMb);
        checkRange(size.spaceMb(), MAX_SPACE_MB);
    }

    private static void checkRange(Integer mb, int most) {
        if (mb != null && (mb < 1 || mb > most))
            throw new BusinessException(ResultCodeEnum.UPLOAD_LIMIT_RANGE);
    }

    /** 数字和等级的先后都一样，才是同一版。改名字、换图案不算 */
    private static String version(UploadSize start, List<Title> all) {
        String text = start + all.stream().map(title -> title.getId() + " " + title.getConditionType() + title.getConditionValue() + title.uploadSize())
                .collect(Collectors.joining("\n"));
        return DigestUtils.md5DigestAsHex(text.getBytes(StandardCharsets.UTF_8));
    }
}
