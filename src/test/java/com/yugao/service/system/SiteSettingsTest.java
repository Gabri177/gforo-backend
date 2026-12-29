package com.yugao.service.system;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.SiteSettingDTO;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.system.SiteSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 后台“网站”里的设置。不依赖数据库，可以单独运行 */
class SiteSettingsTest {

    private final Map<String, String> table = new HashMap<>();
    private final SystemSettingMapper mapper = mock(SystemSettingMapper.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final SiteSettings settings = new SiteSettings(mapper, transaction);

    @BeforeEach
    void setUp() {
        when(mapper.selectById(anyString())).thenAnswer(i -> {
            String value = table.get(i.<String>getArgument(0));
            if (value == null)
                return null;
            SystemSetting row = new SystemSetting();
            row.setSettingValue(value);
            return row;
        });
        when(mapper.upsert(anyString(), anyString(), any())).thenAnswer(i -> {
            table.put(i.getArgument(0), i.getArgument(1));
            return 1;
        });
        doAnswer(i -> {
            i.<Consumer<Object>>getArgument(0).accept(null);
            return null;
        }).when(transaction).executeWithoutResult(any());
        ReflectionTestUtils.setField(settings, "fileAddress", "https://file.example/");
        ReflectionTestUtils.setField(settings, "fileCodeMinutes", 3);
        ReflectionTestUtils.setField(settings, "fileMailMinutes", 1);
        ReflectionTestUtils.setField(settings, "fileUsernameDays", 30);
        ReflectionTestUtils.setField(settings, "fileEmailDays", 45);
        ReflectionTestUtils.setField(settings, "fileLoginTries", 10);
    }

    @Test
    void followsTheFileUntilSomeoneSaves() {
        assertNull(settings.address());
        assertEquals("https://file.example", settings.fileAddress());
        assertEquals(List.of(3, 1, 10, 30, 45), List.of(settings.codeMinutes(), settings.mailMinutes(), settings.loginTries(), settings.usernameDays(), settings.emailDays()));
        ReflectionTestUtils.setField(settings, "fileAddress", "");
        assertEquals("http://localhost:3000", settings.fileAddress());
    }

    @Test
    void keepsWhatWasSaved() {
        settings.save(new SiteSettingDTO(" HTTPS://Forum.Example:8443/some/page?x=1 ", 10, 2, 5, 0, 7), 1L);
        assertEquals("https://forum.example:8443", settings.address());
        assertEquals(new SiteSettings.Open("https://forum.example:8443", 0, 7), settings.open());
        assertEquals(List.of(10, 2, 5), List.of(settings.codeMinutes(), settings.mailMinutes(), settings.loginTries()));
        // 清空网址，就回到不固定
        settings.save(new SiteSettingDTO("  ", 10, 2, 5, 0, 7), 1L);
        assertNull(settings.address());
    }

    @Test
    void refusesWhatIsNotAnAddress() {
        for (String wrong : List.of("forum.example", "javascript:alert(1)", "ftp://forum.example", "https://me@forum.example", "https://", "https://a b"))
            assertThrows(BusinessException.class, () -> settings.save(new SiteSettingDTO(wrong, 3, 1, 10, 30, 30), 1L), wrong);
        assertTrue(table.isEmpty());
    }
}
