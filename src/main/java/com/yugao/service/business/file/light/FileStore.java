package com.yugao.service.business.file.light;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 磁盘上的文件放在哪儿、叫什么。
 * 原来传的叫 {key}，压好的叫 {key}.{version}，封面叫 {key}.poster，三样放在一起。
 * 压缩的服务只能写 inbox 这个文件夹，做好的由这里搬走。同一个硬盘，搬是一下子的事。
 */
@Component
public class FileStore {

    private static final String POSTER = "poster";

    private final Path dir, inbox;

    public FileStore(@Value("${gforo.files.dir}") Path dir, @Value("${gforo.files.light-dir}") Path inbox) {
        this.dir = dir.toAbsolutePath().normalize();
        this.inbox = inbox.toAbsolutePath().normalize();
    }

    /** version 空的就是原来传的那一份 */
    public Path path(String key, String version) {
        // 一个文件夹里放太多文件会变慢，按前两位分开放
        return dir.resolve(key.substring(0, 2)).resolve(version == null ? key : key + "." + version);
    }

    public Path poster(String key) {
        return path(key, POSTER);
    }

    /** 压好的搬到正式的位置。上一次搬到一半停了的，也算搬好了。没有就是 false。 */
    boolean take(String key, String token) throws IOException {
        return take(inbox.resolve(key + "." + token), path(key, token));
    }

    boolean takePoster(String key, String token) throws IOException {
        return take(inbox.resolve(key + "." + token + "." + POSTER), poster(key));
    }

    private static boolean take(Path made, Path target) throws IOException {
        try {
            Files.move(made, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (NoSuchFileException e) {
            return Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        }
        // 那边读的是陌生人的文件，万一被钻了空子，可能放一个指向密钥的链接进来，骗我们发出去。搬过来以后它就改不了了，这时再看
        if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.getAttribute(target, "unix:nlink", LinkOption.NOFOLLOW_LINKS).equals(1))
            return true;
        Files.delete(target);
        return false;
    }

    /** 不要的成品，不等它自己过期 */
    void discard(String key, String token) throws IOException {
        Files.deleteIfExists(inbox.resolve(key + "." + token));
        Files.deleteIfExists(inbox.resolve(key + "." + token + "." + POSTER));
    }

    /** 只留现在用的这一份和封面，别的都删掉。现在用的这一份不在，就什么都不动。 */
    void keepOnly(String key, String version) throws IOException {
        if (Files.isRegularFile(path(key, version)))
            delete(key, path(key, version), poster(key));
    }

    /** 原来的、压好的、封面，全部删掉 */
    public void deleteAll(String key) throws IOException {
        delete(key, null, null);
    }

    private void delete(String key, Path keep, Path andKeep) throws IOException {
        Path folder = path(key, null).getParent();
        if (!Files.isDirectory(folder))
            return;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder, path -> path.getFileName().toString().equals(key) || path.getFileName().toString().startsWith(key + "."))) {
            for (Path path : all)
                if (!path.equals(keep) && !path.equals(andKeep))
                    Files.deleteIfExists(path);
        }
    }
}
