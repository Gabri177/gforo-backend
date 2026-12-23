package com.yugao.service.business.system;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.UpdateMailSettingDTO;
import com.yugao.enums.MailEncryptionEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.util.security.SecretCipher;
import com.yugao.vo.system.MailSettingVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * 发件邮箱设置
 * 优先使用管理页面保存在数据库里的设置，没有时才读取配置文件里的 spring.mail
 */
@Service
@RequiredArgsConstructor
public class MailSettingService {

    private static final String PREFIX = "mail.";
    private static final String HOST = "mail.host";
    private static final String PORT = "mail.port";
    private static final String ENCRYPTION = "mail.encryption";
    private static final String USERNAME = "mail.username";
    private static final String PASSWORD = "mail.password";
    private static final String FROM_NAME = "mail.from-name";

    private final SystemSettingMapper settingMapper;
    private final SecretCipher secretCipher;

    @Value("${spring.mail.host:}")
    private String fileHost;
    @Value("${spring.mail.port:587}")
    private Integer filePort;
    @Value("${spring.mail.username:}")
    private String fileUsername;
    @Value("${spring.mail.password:}")
    private String filePassword;

    public record MailAccount(String host, int port, MailEncryptionEnum encryption,
                              String username, String password, String fromName) {
        @Override
        public String toString() {
            return "MailAccount[" + username + " via " + host + ":" + port + "]";
        }
    }

    private Map<String, SystemSetting> load() {
        List<SystemSetting> rows = settingMapper.selectList(
                new LambdaQueryWrapper<SystemSetting>().likeRight(SystemSetting::getSettingKey, PREFIX));
        Map<String, SystemSetting> res = new HashMap<>();
        rows.forEach(row -> res.put(row.getSettingKey(), row));
        return res;
    }

    private static String value(Map<String, SystemSetting> settings, String key) {
        SystemSetting setting = settings.get(key);
        return setting == null ? null : setting.getSettingValue();
    }

    /**
     * @return 当前生效的发件邮箱，没有设置完整时返回 null
     */
    public MailAccount getActiveAccount() {
        Map<String, SystemSetting> saved = load();
        if (saved.containsKey(HOST)) {
            String encrypted = value(saved, PASSWORD);
            String password = encrypted == null ? null : secretCipher.decrypt(encrypted);
            if (password == null)
                return null;
            return new MailAccount(value(saved, HOST), Integer.parseInt(value(saved, PORT)),
                    MailEncryptionEnum.valueOf(value(saved, ENCRYPTION)),
                    value(saved, USERNAME), password, value(saved, FROM_NAME));
        }
        if (StringUtils.hasText(fileHost) && StringUtils.hasText(fileUsername) && StringUtils.hasText(filePassword))
            return new MailAccount(fileHost, filePort, defaultEncryption(filePort), fileUsername, filePassword, null);
        return null;
    }

    private static MailEncryptionEnum defaultEncryption(int port) {
        return port == 465 ? MailEncryptionEnum.SSL : MailEncryptionEnum.STARTTLS;
    }

    public MailSettingVO getSetting() {
        MailSettingVO vo = new MailSettingVO();
        Map<String, SystemSetting> saved = load();
        if (saved.containsKey(HOST)) {
            vo.setSource("database");
            vo.setHost(value(saved, HOST));
            vo.setPort(Integer.parseInt(value(saved, PORT)));
            vo.setEncryption(MailEncryptionEnum.valueOf(value(saved, ENCRYPTION)));
            vo.setUsername(value(saved, USERNAME));
            vo.setFromName(value(saved, FROM_NAME));
            String encrypted = value(saved, PASSWORD);
            vo.setPasswordSet(encrypted != null && secretCipher.decrypt(encrypted) != null);
            vo.setUpdateTime(saved.values().stream().map(SystemSetting::getUpdateTime)
                    .filter(Objects::nonNull).max(Date::compareTo).orElse(null));
            return vo;
        }
        MailAccount file = getActiveAccount();
        vo.setSource(file == null ? "none" : "file");
        vo.setHost(file == null ? "" : file.host());
        vo.setPort(file == null ? 587 : file.port());
        vo.setEncryption(file == null ? MailEncryptionEnum.STARTTLS : file.encryption());
        vo.setUsername(file == null ? "" : file.username());
        vo.setPasswordSet(file != null);
        return vo;
    }

    @Transactional
    public void update(UpdateMailSettingDTO dto, Long userId) {
        String host = dto.getHost().trim();
        String username = dto.getUsername().trim();
        // Google 显示的应用专用密码带空格，粘贴时去掉
        String password = dto.getPassword() == null ? "" : dto.getPassword().replaceAll("\\s+", "");

        if (password.isEmpty()) {
            // 换了服务器或账号却沿用旧密码，会把旧密码发给新的服务器，所以必须重新填写
            MailAccount current = getActiveAccount();
            boolean sameAccount = current != null
                    && current.host().equalsIgnoreCase(host)
                    && current.port() == dto.getPort()
                    && current.encryption() == dto.getEncryption()
                    && current.username().equalsIgnoreCase(username);
            if (!sameAccount)
                throw new BusinessException(ResultCodeEnum.MAIL_PASSWORD_REQUIRED);
            password = current.password();
        }

        settingMapper.upsert(HOST, host, userId);
        settingMapper.upsert(PORT, dto.getPort().toString(), userId);
        settingMapper.upsert(ENCRYPTION, dto.getEncryption().name(), userId);
        settingMapper.upsert(USERNAME, username, userId);
        settingMapper.upsert(PASSWORD, secretCipher.encrypt(password), userId);
        settingMapper.upsert(FROM_NAME, dto.getFromName() == null ? "" : dto.getFromName().trim(), userId);
    }

    public JavaMailSenderImpl createSender(MailAccount account) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(account.host());
        sender.setPort(account.port());
        sender.setUsername(account.username());
        sender.setPassword(account.password());
        sender.setDefaultEncoding("UTF-8");
        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.connectiontimeout", "8000");
        props.put("mail.smtp.timeout", "8000");
        props.put("mail.smtp.writetimeout", "8000");
        if (account.encryption() == MailEncryptionEnum.STARTTLS) {
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.starttls.required", "true");
        } else if (account.encryption() == MailEncryptionEnum.SSL) {
            props.put("mail.smtp.ssl.enable", "true");
        }
        return sender;
    }
}
