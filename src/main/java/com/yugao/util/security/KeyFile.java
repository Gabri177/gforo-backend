package com.yugao.util.security;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;

/** 第一次用到时自动生成的密钥，存在本地文件里，不进数据库也不进 Git。每次备份都会带上。 */
@Slf4j
final class KeyFile {

    private static final int BYTES = 32;

    private KeyFile() {}

    static byte[] loadOrCreate(String file) {
        Path path = Path.of(file).toAbsolutePath().normalize();
        try {
            if (!Files.exists(path))
                create(path);
            byte[] key = Base64.getDecoder().decode(Files.readString(path).trim());
            if (key.length != BYTES)
                throw new IllegalStateException("Invalid secret key file: " + path);
            return key;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read or create secret key file: " + path, e);
        } catch (IllegalArgumentException e) {
            // 不带上原来的错误：里面可能有密钥的内容
            throw new IllegalStateException("Invalid secret key file: " + path);
        }
    }

    private static void create(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        byte[] fresh = new byte[BYTES];
        new SecureRandom().nextBytes(fresh);
        try {
            Files.writeString(path, Base64.getEncoder().encodeToString(fresh), StandardOpenOption.CREATE_NEW);
            if (Files.getFileStore(path).supportsFileAttributeView("posix"))
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
            log.info("Created secret key file {}", path);
        } catch (FileAlreadyExistsException ignored) {
            // 另一个进程刚刚创建，直接读取它的内容
        }
    }
}
