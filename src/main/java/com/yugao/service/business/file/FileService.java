package com.yugao.service.business.file;

import com.yugao.vo.file.UploadProgressVO;
import com.yugao.vo.file.FileLimitVO;
import com.yugao.mapper.title.TitleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.domain.file.UploadFile;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.file.UploadFileMapper;
import com.yugao.vo.file.UploadFilePageVO;
import com.yugao.vo.file.UploadFileVO;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 上传、读取和删除文件。内容存在磁盘上，文件名用随机串，用户起的名字只存数据库。 */
@Service
@RequiredArgsConstructor
public class FileService {

    private static final long MB = 1024 * 1024;
    private static final int MAX_NAME = 100;
    /** 再大的图，看的人的浏览器会吃不消 */
    private static final int MAX_SIDE = 16_000;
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

    /** 正在一块一块地传，还没传完 */
    private static final int UPLOADING = 2;
    /** 一块最大多少。前端每次传 8 MB */
    private static final long MAX_PIECE = 16 * MB;
    /** 这么久没有新的一块，就当不传了 */
    private static final Duration ABANDONED = Duration.ofHours(12);

    private final UploadFileMapper fileMapper;
    private final TitleMapper titleMapper;

    @Value("${gforo.files.dir}")
    private Path dir;
    @Value("${gforo.files.max-image-mb}")
    private long maxImageMb;
    @Value("${gforo.files.max-file-mb}")
    private long maxFileMb;
    @Value("${gforo.files.start-file-mb}")
    private long startFileMb;
    @Value("${gforo.files.quota-times}")
    private long quotaTimes;

    /** 单个文件最大能传多少 MB：看这个人有的称号，等级越高越大 */
    private long fileMbOf(Long userId) {
        Integer byTitle = titleMapper.selectFileMb(userId);
        return Math.min(maxFileMb, Math.max(startFileMb, byTitle == null ? 0 : byTitle));
    }

    public FileLimitVO limitOf(Long userId) {
        long mb = fileMbOf(userId);
        return new FileLimitVO(maxImageMb * MB, mb * MB, fileMapper.usedBy(userId), mb * quotaTimes * MB,
                mb >= maxFileMb ? null : titleMapper.selectNextFileLevel(userId, mb));
    }

    private void checkSize(Long userId, long size, boolean image) {
        long mb = fileMbOf(userId);
        if (size > (image ? maxImageMb : mb) * MB)
            throw new BusinessException(ResultCodeEnum.FILE_TOO_LARGE);
        if (fileMapper.usedBy(userId) + size > mb * quotaTimes * MB)
            throw new BusinessException(ResultCodeEnum.FILE_QUOTA_EXCEEDED);
    }

    public UploadFileVO save(Long userId, MultipartFile upload) throws IOException {
        if (upload.isEmpty())
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        String name = cleanName(upload.getOriginalFilename());
        String extension = extensionOf(name);
        ImageProbe.Image image;
        try (InputStream content = upload.getInputStream()) {
            image = ImageProbe.probe(content);
        }
        if (image != null && Math.max(image.width(), image.height()) > MAX_SIDE)
            throw new BusinessException(ResultCodeEnum.FILE_TOO_LARGE);
        if (image == null && !MEDIA.containsKey(extension) && !DOCUMENTS.contains(extension))
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        checkSize(userId, upload.getSize(), image != null);

        UploadFile file = newFile(userId, name, upload.getSize(), 1);
        if (image != null) {
            file.setMime(image.mime());
            file.setImage(true);
            file.setWidth(image.width());
            file.setHeight(image.height());
        }

        Path path = pathOf(file.getFileKey());
        Files.createDirectories(path.getParent());
        try {
            upload.transferTo(path);
            fileMapper.insert(file);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(path);
            throw e;
        }
        return toVO(file);
    }

    /**
     * 大一点的文件分成很多块传：断网了从断的地方接着传，也不受一次请求最多传多大、多久的限制。
     * 图片不走这里，它们不大，而且要先看内容。
     */
    public UploadProgressVO start(Long userId, String original, long size) {
        String name = cleanName(original);
        String extension = extensionOf(name);
        if (!MEDIA.containsKey(extension) && !DOCUMENTS.contains(extension))
            throw new BusinessException(ResultCodeEnum.FILE_TYPE_NOT_ALLOWED);
        checkSize(userId, size, false);
        UploadFile file = newFile(userId, name, size, UPLOADING);
        fileMapper.insert(file);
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
        Path path = pathOf(key);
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
        }
        if (received < file.getSize())
            return new UploadProgressVO(key, received, null);
        file.setCreateTime(new Date());
        fileMapper.finish(file.getId(), file.getCreateTime());
        return new UploadProgressVO(key, received, toVO(file));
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
            Path path = pathOf(file.getFileKey());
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
        file.setMime(MEDIA.getOrDefault(extensionOf(name), "application/octet-stream"));
        file.setSize(size);
        file.setImage(false);
        file.setDownloads(0);
        file.setStatus(status);
        file.setCreateTime(new Date());
        return file;
    }

    public UploadFile find(String key) {
        UploadFile file = fileMapper.selectOne(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getFileKey, key).eq(UploadFile::getStatus, 1));
        if (file == null || !Files.isRegularFile(pathOf(file.getFileKey())))
            throw new BusinessException(ResultCodeEnum.FILE_NOT_FOUND);
        return file;
    }

    public Resource open(UploadFile file) {
        return new FileSystemResource(pathOf(file.getFileKey()));
    }

    public void countDownload(UploadFile file) {
        fileMapper.countDownload(file.getId());
    }

    public UploadFilePageVO getMine(Long userId, int page, int size) {
        Page<UploadFile> rows = fileMapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getUserId, userId).eq(UploadFile::getStatus, 1).orderByDesc(UploadFile::getId));
        return new UploadFilePageVO(rows.getTotal(), rows.getRecords().stream().map(FileService::toVO).toList(),
                fileMapper.usedBy(userId), fileMbOf(userId) * quotaTimes * MB);
    }

    /** 只能删自己的，除非有权限删别人的 */
    public void delete(Long userId, boolean anyone, String key) throws IOException {
        UploadFile file = fileMapper.selectOne(new LambdaQueryWrapper<UploadFile>()
                .eq(UploadFile::getFileKey, key).in(UploadFile::getStatus, 1, UPLOADING));
        if (file == null || !anyone && !file.getUserId().equals(userId))
            throw new BusinessException(ResultCodeEnum.FILE_NOT_FOUND);
        file.setStatus(0);
        fileMapper.updateById(file);
        Files.deleteIfExists(pathOf(key));
    }

    private Path pathOf(String key) {
        // 一个文件夹里放太多文件会变慢，按前两位分开放
        return dir.toAbsolutePath().normalize().resolve(key.substring(0, 2)).resolve(key);
    }

    private static String newKey() {
        byte[] bytes = new byte[15];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 去掉路径和看不见的字符（有的字符能让 exe 看起来像 pdf），太长时从中间截，留住后缀 */
    static String cleanName(String original) {
        String name = (original == null ? "" : original).replaceAll(".*[/\\\\]", "")
                .replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", "").trim();
        if (name.isEmpty())
            return "file";
        if (name.length() <= MAX_NAME)
            return name;
        String extension = extensionOf(name);
        String tail = extension.isEmpty() || extension.length() > 10 ? "" : "." + extension;
        String head = name.substring(0, MAX_NAME - tail.length());
        // 别把表情切成半个
        if (Character.isHighSurrogate(head.charAt(head.length() - 1)))
            head = head.substring(0, head.length() - 1);
        return head + tail;
    }

    private static UploadFileVO toVO(UploadFile file) {
        UploadFileVO vo = new UploadFileVO();
        BeanUtils.copyProperties(file, vo);
        return vo;
    }
}
