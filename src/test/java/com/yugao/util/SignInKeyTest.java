package com.yugao.util;

import com.yugao.util.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.*;

/** 不依赖数据库和 Redis，可以单独运行 */
class SignInKeyTest {

    @TempDir
    Path dir;

    private JwtUtil start(String file, String configured) {
        JwtUtil jwt = new JwtUtil();
        ReflectionTestUtils.setField(jwt, "accessTokenExpiredMillis", 60_000L);
        ReflectionTestUtils.setField(jwt, "refreshTokenExpiredMillis", 60_000L);
        ReflectionTestUtils.setField(jwt, "secretKey", configured);
        ReflectionTestUtils.setField(jwt, "keyFile", dir.resolve(file).toString());
        jwt.init();
        return jwt;
    }

    @Test
    void theKeyIsMadeOnceAndSurvivesARestart() throws IOException {
        String token = start("data/a.key", "").generateAccessToken("7");
        assertTrue(start("data/a.key", "").validateToken(token));
        Path key = dir.resolve("data/a.key");
        if (Files.getFileStore(key).supportsFileAttributeView("posix"))
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(key)));
    }

    @Test
    void anotherForumsTokenIsWorthless() {
        String token = start("a.key", "").generateAccessToken("7");
        JwtUtil other = start("b.key", "");
        assertFalse(other.validateToken(token));
        assertNull(other.getUserIdWithToken(token));
    }

    @Test
    void aKeyOfYourOwnIsUsedInstead() {
        start("c.key", "bXktb3duLWtleS1teS1vd24ta2V5LW15LW93bi1rZXkh");
        assertFalse(Files.exists(dir.resolve("c.key")));
    }

    @Test
    void aDamagedKeyStopsTheServerAndIsNotShown() throws IOException {
        Files.writeString(dir.resolve("d.key"), "??half-a-key");
        Exception error = assertThrows(IllegalStateException.class, () -> start("d.key", ""));
        assertFalse(error.toString().contains("half-a-key"));
        assertNull(error.getCause());
    }
}
