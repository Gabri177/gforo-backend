package com.yugao.service.system;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.UpdateMailSettingDTO;
import com.yugao.enums.MailEncryptionEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.system.MailSettingService;
import com.yugao.util.security.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 不依赖数据库和 Redis，可以单独运行 */
class MailSettingServiceTest {

    @TempDir
    Path dir;

    private final Map<String, SystemSetting> table = new LinkedHashMap<>();
    private MailSettingService service;
    private SystemSettingMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = mock(SystemSettingMapper.class);
        when(mapper.selectList(any())).thenAnswer(i -> new ArrayList<>(table.values()));
        when(mapper.upsert(anyString(), any(), any())).thenAnswer(i -> {
            SystemSetting row = new SystemSetting();
            row.setSettingKey(i.getArgument(0));
            row.setSettingValue(i.getArgument(1));
            table.put(row.getSettingKey(), row);
            return 1;
        });
        service = newService("k1.key");
    }

    private MailSettingService newService(String keyFile) {
        MailSettingService s = new MailSettingService(mapper, new SecretCipher(dir.resolve(keyFile).toString()));
        ReflectionTestUtils.setField(s, "fileHost", "");
        ReflectionTestUtils.setField(s, "filePort", 587);
        ReflectionTestUtils.setField(s, "fileUsername", "");
        ReflectionTestUtils.setField(s, "filePassword", "");
        return s;
    }

    private UpdateMailSettingDTO dto(String host, String password) {
        UpdateMailSettingDTO dto = new UpdateMailSettingDTO();
        dto.setHost(host);
        dto.setPort(587);
        dto.setEncryption(MailEncryptionEnum.STARTTLS);
        dto.setUsername("forum@example.com");
        dto.setPassword(password);
        return dto;
    }

    @Test
    void storesPasswordEncryptedAndNeverReturnsIt() {
        service.update(dto("smtp.example.com", "abcd efgh"), 1L);

        String stored = table.get("mail.password").getSettingValue();
        assertFalse(stored.contains("abcdefgh"));
        assertEquals("abcdefgh", service.getActiveAccount().password());
        assertTrue(service.getSetting().getPasswordSet());
        assertFalse(service.getSetting().toString().contains("abcdefgh"));
        assertFalse(service.getActiveAccount().toString().contains("abcdefgh"));
        assertTrue(Files.exists(dir.resolve("k1.key")));
    }

    @Test
    void blankPasswordKeepsTheSavedOne() {
        service.update(dto("smtp.example.com", "secret-1"), 1L);
        service.update(dto("smtp.example.com", ""), 1L);
        assertEquals("secret-1", service.getActiveAccount().password());
    }

    @Test
    void changingTheServerRequiresThePasswordAgain() {
        service.update(dto("smtp.example.com", "secret-1"), 1L);
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.update(dto("evil.example.net", ""), 1L));
        assertEquals(ResultCodeEnum.MAIL_PASSWORD_REQUIRED, e.getResultCode());
        assertEquals("smtp.example.com", service.getActiveAccount().host());
    }

    @Test
    void fallsBackToTheConfigFileUntilSomethingIsSaved() {
        assertNull(service.getActiveAccount());
        assertEquals("none", service.getSetting().getSource());

        ReflectionTestUtils.setField(service, "fileHost", "smtp.file.example");
        ReflectionTestUtils.setField(service, "fileUsername", "file@example.com");
        ReflectionTestUtils.setField(service, "filePassword", "from-file");
        assertEquals("file", service.getSetting().getSource());
        assertEquals("from-file", service.getActiveAccount().password());

        service.update(dto("smtp.example.com", "secret-1"), 1L);
        assertEquals("database", service.getSetting().getSource());
        assertEquals("secret-1", service.getActiveAccount().password());
    }

    @Test
    void aLostKeyFileMeansThePasswordMustBeEnteredAgain() {
        service.update(dto("smtp.example.com", "secret-1"), 1L);
        MailSettingService afterKeyLoss = newService("k2.key");
        assertNull(afterKeyLoss.getActiveAccount());
        assertFalse(afterKeyLoss.getSetting().getPasswordSet());
        assertThrows(BusinessException.class, () -> afterKeyLoss.update(dto("smtp.example.com", ""), 1L));
    }
}
