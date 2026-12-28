package com.yugao.service.business.google;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.GoogleSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.util.security.SecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.regex.Pattern;

/** 站长在后台填的谷歌登录设置。密钥加密保存，不会再返回给页面。 */
@Service
@RequiredArgsConstructor
public class GoogleSettings {

    static final String ENABLED = "google.enabled";
    static final String CLIENT_ID = "google.client-id";
    static final String CLIENT_SECRET = "google.client-secret";
    private static final Pattern CLIENT = Pattern.compile("[\\w.-]+\\.apps\\.googleusercontent\\.com");

    private final SystemSettingMapper mapper;
    private final SecretCipher cipher;
    private final GoogleClient google;
    private final TransactionTemplate transaction;

    public record View(boolean enabled, String clientId, boolean secretSet, Date updateTime) {}

    private String text(String key) {
        SystemSetting row = mapper.selectById(key);
        return row == null || row.getSettingValue() == null ? "" : row.getSettingValue();
    }

    /** 密钥文件丢了就解不开，当成没填过。 */
    private String secret() {
        String saved = text(CLIENT_SECRET);
        String secret = saved.isEmpty() ? null : cipher.decrypt(saved);
        return secret == null ? "" : secret;
    }

    /** 没打开或没填全时是 null。 */
    public GoogleClient.Keys keys() {
        if (!"true".equals(text(ENABLED)))
            return null;
        String secret = secret();
        return secret.isEmpty() ? null : new GoogleClient.Keys(text(CLIENT_ID), secret);
    }

    public View view() {
        SystemSetting last = mapper.selectById(ENABLED);
        return new View(keys() != null, text(CLIENT_ID), !secret().isEmpty(), last == null ? null : last.getUpdateTime());
    }

    /** 打开之前先问一次谷歌，填错了就不保存，免得大家点了才发现不行。 */
    public void save(GoogleSettingDTO dto, Long userId) {
        String clientId = dto.clientId().trim();
        String typed = dto.clientSecret() == null ? "" : dto.clientSecret().trim();
        // 换了客户端 ID，原来的密钥就不是一对了
        String secret = typed.isEmpty() && clientId.equals(text(CLIENT_ID)) ? secret() : typed;
        if (dto.enabled()) {
            if (!CLIENT.matcher(clientId).matches())
                throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
            if (secret.isEmpty())
                throw new BusinessException(ResultCodeEnum.GOOGLE_SECRET_REQUIRED);
            google.check(new GoogleClient.Keys(clientId, secret), dto.redirectUri());
        }
        transaction.executeWithoutResult(status -> {
            mapper.upsert(CLIENT_ID, clientId, userId);
            mapper.upsert(CLIENT_SECRET, secret.isEmpty() ? "" : cipher.encrypt(secret), userId);
            mapper.upsert(ENABLED, dto.enabled().toString(), userId);
        });
    }
}
