package com.yugao.service.business.file;

import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.file.light.FileStore;
import com.yugao.service.business.file.light.MediaService;
import com.yugao.vo.file.FileStateVO;
import com.yugao.vo.file.UploadProgressVO;
import com.yugao.vo.file.FileLimitVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.domain.file.UploadFile;
import com.yugao.domain.file.UploadSize;
import com.yugao.enums.LightEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.file.UploadFileMapper;
import com.yugao.vo.file.UploadFilePageVO;
import com.yugao.vo.file.UploadFileVO;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.Duration;
import java.nio.file.StandardOpenOption;
import java.nio.channels.OverlappingFileLockException;
import java.nio.channels.FileLock;
import java.nio.channels.FileChannel;
import java.nio.channels.Channels;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 上传、读取和删除文件。内容存在磁盘上，文件名用随机串，用户起的名字只存数据库。 */
@Service
@RequiredArgsConstructor
public class FileService {

    private static final long MB = 1024 * 1024;
    /** 再大的图，看的人的浏览器会吃不消 */
    private static final int MAX_SIDE = 16_000;
    /** 一页里最多问这么多个视频 */
    private static final int MAX_STATES = 50;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 能在页面里直接播放的 */
    private static final Map<String, String> MEDIA = Map.of(
            "mp4", "video/mp4", "m4v", "video/mp4", "webm", "video/webm", "mov", "video/quicktime",
            "mp3", "audio/mpeg", "m4a", "audio/mp4", "ogg", "audio/ogg", "wav", "audio/wav", "flac", "audio/flac");

    /** 只能下载的。网页、脚本和安装程序不收，免得有人拿来骗人。 */
    private static final Set<String> DOCUMENTS = Set.of(
            "pdf", "txt", "md", "csv", "json", "log", "srt",
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub",
            "zip", "rar", "7z", "gz", "tar", "psd", "ai", "sketch", "fig", "ttf", "otf", "woff2");

    /** 在页面里显示的图片。只有一块一块传的时候才看名字，传完还要看内容，见 ImageProbe */
    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg", "gif", "webp");

    /** 正在一块一块地传，还没传完 */
    private static final int UPLOADING = 2;
    /** 一块最大多少。前端每次传 8 MB */
    private static final long MAX_PIECE = 16 * MB;
    /** 这么久没有新的一块，就当不传了 */
    private static final Duration ABANDONED = Duration.ofHours(12);

    private final UploadFileMapper fileMapper;
    private final UploadSettings settings;
    private final TransactionTemplate transaction;

    private final FileStore store;
    private final MediaService media;

    public FileLimitVO limitOf(Long userId) {
        UploadSize mine = settings.of(userId);
        return new FileLimitVO(mine.imageMb() * MB, mine.fileMb() * MB, fileMapper.usedBy(userId), mine.spaceMb() * MB, settings.next(userId, mine));
    }

    private void checkSize(Long userId, long size, boolean image) {
        UploadSize mine = settings.of(userId);
        if (size > (image ? mine.imageMb() : mine.fileMb()) * MB)
            throw new BusinessException(ResultCodeEnum.FILE_TOO_LARGE);
        if (fileMapper.usedBy(userId) + size > mine.spaceMb() * MB)
            throw new BusinessException(ResultCodeEnum.FILE_QUOTA_EXCEEDED);
    }

    /** 同一个人同时传好几个时，一个一个地算，不然每一个都以为空间还够 */
    private void insert(UploadFile file) {
        transaction.executeWithoutResult(status -> {
            fileMapper.lockOwner(file.getUserId());
            checkSize(file.getUserId(), file.getSize(), file.getImage());
            fileMapper.insert(file);
        });
    }

    public UploadFileVO save(Long userId, MultipartFile upload) throws IOException {
        if (upload.isEmpty())
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        String name = FileNames.clean(upload.getOriginalFilename());
        String extension = FileNames.extensionOf(name);
        ImageProbe.Image image;
        try (InputStream content = upload.getInputStream()) {
            image = ImageProbe.probe(content);
        }
        checkSide(image);
        if (image == null && !MEDIA.containsKey(extension) && !DOCUMENTS.contains(extension))
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        checkSize(userId, upload.getSize(), image != null);

        UploadFile file = newFile(userId, name, upload.getSize(), 1);
        if (image != null)
            describe(file, image);

        Path path = store.path(file.getFileKey(), null);
        Files.createDirectories(path.getParent());
        try {
            upload.transferTo(path);
            arrived(file, path);
            insert(file);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(path);
            throw e;
        }
        media.enqueue(file);
        return toVO(file);
    }

    /** 内容都到了，还没有人能看到：先去掉拍摄地点这些，再定要不要压小 */
    private void arrived(UploadFile file, Path path) throws IOException {
        if (file.getImage() || file.isVideo()) {
            PrivateData.remove(path);
            file.setSize(Files.size(path));
        }
        file.setLight(media.plan(file));
    }

    /**
     * 大一点的文件分成很多块传：断网了从断的地方接着传，也不受一次请求最多传多大、多久的限制。
     * 图片要看内容才知道是不是真的，所以传完再看一次。
     */
    public UploadProgressVO start(Long userId, String original, long size) {
        String name = FileNames.clean(original);
        String extension = FileNames.extensionOf(name);
        boolean image = IMAGES.contains(extension);
        if (!image && !MEDIA.containsKey(extension) && !DOCUMENTS.contains(extension))
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        UploadFile file = newFile(userId, name, size, UPLOADING);
        file.setImage(image);
        insert(file);
        return new UploadProgressVO(file.getFileKey(), 0, null);
    }

    /** 收一块。offset 对不上时什么都不写，告诉对方该从哪儿接着传 */
    public UploadProgressVO receive(Long userId, String key, long offset, InputStream content) throws IOException {
        UploadFile file = fileMapper.selectOne(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getFileKey, key).eq(UploadFile::getUserId, userId).in(UploadFile::getStatus, 1, UPLOADING));
        if (file == null) {
            // 不收完就回答，连接会断，对方会以为是断网，一直重试
            drain(content);
            throw new BusinessException(ResultCodeEnum.FILE_NOT_FOUND);
        }
        // 最后一块收到了，但回答在路上丢了，对方又传了一遍
        if (file.getStatus() == 1) {
            drain(content);
            return new UploadProgressVO(key, file.getSize(), toVO(file));
        }
        Path path = store.path(key, null);
        Files.createDirectories(path.getParent());
        long received;
        try (FileChannel out = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            // 上一次的同一块可能还没断干净，不能两边一起写
            FileLock lock;
            try {
                lock = out.tryLock();
            } catch (OverlappingFileLockException e) {
                lock = null;
            }
            if (lock == null || offset < 0 || offset > out.size()) {
                drain(content);
                return new UploadProgressVO(key, lock == null ? Math.max(0, offset) : out.size(), null);
            }
            long room = Math.min(MAX_PIECE, file.getSize() - offset);
            long written = out.transferFrom(Channels.newChannel(content), offset, room);
            if (content.read() >= 0)
                throw new BusinessException(ResultCodeEnum.FILE_TOO_LARGE);
            received = offset + written;
            out.truncate(received);
            // 马上写到磁盘上。攒在内存里等系统慢慢写，传 1 GB 的文件时会把容器的内存占满，后端会被系统关掉
            out.force(false);
        }
        if (received < file.getSize())
            return new UploadProgressVO(key, received, null);
        if (file.getImage())
            lookAtImage(file, path);
        arrived(file, path);
        file.setCreateTime(new Date());
        if (fileMapper.finish(file) > 0)
            media.enqueue(file);
        return new UploadProgressVO(key, received, toVO(file));
    }

    /** 一块一块传来的图片，到齐了才能看。不是图片的，不留 */
    private void lookAtImage(UploadFile file, Path path) throws IOException {
        ImageProbe.Image image;
        try (InputStream content = Files.newInputStream(path)) {
            image = ImageProbe.probe(content);
        }
        try {
            if (image == null)
                throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
            checkSide(image);
        } catch (BusinessException e) {
            fileMapper.deleteById(file.getId());
            Files.deleteIfExists(path);
            throw e;
        }
        describe(file, image);
    }

    private static void checkSide(ImageProbe.Image image) {
        if (image != null && Math.max(image.width(), image.height()) > MAX_SIDE)
            throw new BusinessException(ResultCodeEnum.FILE_TOO_LARGE);
    }

    private static void describe(UploadFile file, ImageProbe.Image image) {
        file.setMime(image.mime());
        file.setImage(true);
        file.setWidth(image.width());
        file.setHeight(image.height());
    }

    /** 用不上的内容也要读完，不然连接会直接断掉，对方收不到回答 */
    private static void drain(InputStream content) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long left = MAX_PIECE;
        for (int n; left > 0 && (n = content.read(buffer)) >= 0; )
            left -= n;
    }

    /** 传到一半不传了的，清掉。最后一块是什么时候收到的，看磁盘上的文件 */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    public void dropAbandoned() throws IOException {
        Instant before = Instant.now().minus(ABANDONED);
        for (UploadFile file : fileMapper.selectList(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getStatus, UPLOADING).lt(UploadFile::getCreateTime, Date.from(before)))) {
            Path path = store.path(file.getFileKey(), null);
            if (Files.exists(path) && Files.getLastModifiedTime(path).toInstant().isAfter(before))
                continue;
            fileMapper.deleteById(file.getId());
            Files.deleteIfExists(path);
        }
    }

    private static UploadFile newFile(Long userId, String name, long size, int status) {
        UploadFile file = new UploadFile();
        file.setFileKey(newKey());
        file.setUserId(userId);
        file.setName(name);
        file.setMime(MEDIA.getOrDefault(FileNames.extensionOf(name), "application/octet-stream"));
        file.setSize(size);
        file.setImage(false);
        file.setDownloads(0);
        file.setLight(LightEnum.NONE);
        file.setPoster(false);
        file.setPlayable(true);
        file.setStatus(status);
        file.setCreateTime(new Date());
        return file;
    }

    public UploadFile find(String key) {
        UploadFile file = fileMapper.selectOne(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getFileKey, key).eq(UploadFile::getStatus, 1));
        if (file == null || !Files.isRegularFile(store.path(key, file.getVersion())))
            throw new BusinessException(ResultCodeEnum.FILE_NOT_FOUND);
        return file;
    }

    /** 视频现在各是什么样，页面用来换成压好的。没有的、删掉的不回答 */
    public List<FileStateVO> states(List<String> keys) {
        List<String> known = keys.stream().filter(FileNames::isKey).distinct().limit(MAX_STATES).toList();
        if (known.isEmpty())
            return List.of();
        List<UploadFile> files = fileMapper.selectList(new LambdaQueryWrapper<UploadFile>().in(UploadFile::getFileKey, known).eq(UploadFile::getStatus, 1));
        // 压缩的容器没开着，就不说“正在转”，不然看的人会一直等
        boolean working = files.stream().anyMatch(file -> file.getLight().isWaiting()) && media.isWorking();
        return files.stream()
                .map(file -> new FileStateVO(file.getFileKey(), FileServing.versionOf(file), working && file.getLight().isWaiting(),
                        file.getLight().isWaiting() ? media.percent(file) : 100, file.getPlayable(), file.getPoster(),
                        file.getName(), file.getSize(), file.getWidth(), file.getHeight(), file.getSeconds())).toList();
    }

    public void countDownload(UploadFile file) {
        fileMapper.countDownload(file.getId());
    }

    public UploadFilePageVO getMine(Long userId, int page, int size) {
        Page<UploadFile> rows = fileMapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getUserId, userId).eq(UploadFile::getStatus, 1).orderByDesc(UploadFile::getId));
        return new UploadFilePageVO(rows.getTotal(), rows.getRecords().stream().map(FileService::toVO).toList(),
                fileMapper.usedBy(userId), settings.of(userId).spaceMb() * MB, fileMapper.savedFor(userId));
    }

    /** 只能删自己的，除非有权限删别人的 */
    public void delete(Long userId, boolean anyone, String key) throws IOException {
        UploadFile file = fileMapper.selectOne(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getFileKey, key).in(UploadFile::getStatus, 1, UPLOADING));
        if (file == null || !anyone && !file.getUserId().equals(userId))
            throw new BusinessException(ResultCodeEnum.FILE_NOT_FOUND);
        AdminNote.about(file.getName());
        if (file.getUserId().equals(userId))
            AdminNote.skip();
        file.setStatus(0);
        fileMapper.updateById(file);
        media.forget(key);
        store.deleteAll(key);
    }

    private static String newKey() {
        byte[] bytes = new byte[15];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static UploadFileVO toVO(UploadFile file) {
        UploadFileVO vo = new UploadFileVO();
        BeanUtils.copyProperties(file, vo);
        vo.setPending(file.getLight().isWaiting());
        return vo;
    }
}
