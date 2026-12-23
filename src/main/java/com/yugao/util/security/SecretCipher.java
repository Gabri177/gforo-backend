package com.yugao.util.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 加密数据库里的敏感设置（AES-256-GCM）
 * 密钥在首次使用时自动生成并保存到本地文件，不进数据库也不进 Git
 */
@Slf4j
@Component
public class SecretCipher {

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final Path keyFile;
    private final SecureRandom random = new SecureRandom();
    private volatile SecretKeySpec key;

    public SecretCipher(@Value("${gforo.secret-key-file:./data/gforo-secret.key}") String keyFile) {
        this.keyFile = Path.of(keyFile).toAbsolutePath().normalize();
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] body = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_LENGTH + body.length];
            System.arraycopy(iv, 0, out, 0, IV_LENGTH);
            System.arraycopy(body, 0, out, IV_LENGTH, body.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to encrypt setting", e);
        }
    }

    /**
     * @return 解密结果；密钥文件丢失或内容被改动时返回 null
     */
    public String decrypt(String encoded) {
        try {
            byte[] in = Base64.getDecoder().decode(encoded);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, in, 0, IV_LENGTH));
            return new String(cipher.doFinal(in, IV_LENGTH, in.length - IV_LENGTH), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.error("Failed to decrypt a stored setting. The key file {} may have been replaced.", keyFile);
            return null;
        }
    }

    private SecretKeySpec key() {
        if (key == null) {
            synchronized (this) {
                if (key == null)
                    key = new SecretKeySpec(loadOrCreateKey(), "AES");
            }
        }
        return key;
    }

    private byte[] loadOrCreateKey() {
        try {
            if (!Files.exists(keyFile)) {
                Files.createDirectories(keyFile.getParent());
                byte[] fresh = new byte[32];
                random.nextBytes(fresh);
                try {
                    Files.writeString(keyFile, Base64.getEncoder().encodeToString(fresh), StandardOpenOption.CREATE_NEW);
                    if (Files.getFileStore(keyFile).supportsFileAttributeView("posix"))
                        Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"));
                    log.info("Created secret key file {}", keyFile);
                } catch (FileAlreadyExistsException ignored) {
                    // 另一个进程刚刚创建，直接读取它的内容
                }
            }
            byte[] loaded = Base64.getDecoder().decode(Files.readString(keyFile).trim());
            if (loaded.length != 32)
                throw new IllegalStateException("Invalid secret key file: " + keyFile);
            return loaded;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read or create secret key file: " + keyFile, e);
        }
    }
}
