package com.yugao.service.business.summary;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.AiSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.util.security.SecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;

/** 站长在后台填的 AI 设置。密钥加密保存，不会再返回给页面。 */
@Service
@RequiredArgsConstructor
public class AiSettings {

    static final String ENABLED = "ai.enabled";
    static final String KEY = "ai.key";
    static final String MODEL = "ai.model";
    static final String DAY_MAX = "ai.day-max";
    static final String LAST_ERROR = "ai.last-error";

    /** 能选的模型，第一个是默认的。名字和说明由前端写 */
    static final List<String> MODELS = List.of("claude-opus-5-6", "claude-sonnet-5-6", "claude-haiku-5-5");
    static final int DEFAULT_DAY_MAX = 100;

    private final SystemSettingMapper mapper;
    private final SecretCipher cipher;
    private final Summarizer summarizer;
    private final TransactionTemplate transaction;

    public record Keys(String key, String model) {

        @Override
        public String toString() {
            return "Keys[" + model + "]";
        }
    }

    /** problem 是上一次没成的原因，之后成了就没有。 */
    public record View(boolean enabled, boolean keySet, String model, List<String> models, int dayMax, String problem, Date problemTime, Date updateTime) {}

    private String text(String key) {
        SystemSetting row = mapper.selectById(key);
        return row == null || row.getSettingValue() == null ? "" : row.getSettingValue();
    }

    /** 密钥文件丢了就解不开，当成没填过。 */
    private String key() {
        String saved = text(KEY);
        String key = saved.isEmpty() ? null : cipher.decrypt(saved);
        return key == null ? "" : key;
    }

    private String model() {
        String model = text(MODEL);
        return MODELS.contains(model) ? model : MODELS.get(0);
    }

    public boolean on() {
        return "true".equals(text(ENABLED));
    }

    /** 没打开或没填密钥时是 null。 */
    Keys keys() {
        String key = on() ? key() : "";
        return key.isEmpty() ? null : new Keys(key, model());
    }

    /** 全站一天最多总结几次，免得花太多钱 */
    int dayMax() {
        try {
            return Integer.parseInt(text(DAY_MAX));
        } catch (NumberFormatException e) {
            return DEFAULT_DAY_MAX;
        }
    }

    public View view() {
        SystemSetting last = mapper.selectById(ENABLED), problem = mapper.selectById(LAST_ERROR);
        boolean failed = problem != null && problem.getSettingValue() != null && !problem.getSettingValue().isEmpty();
        return new View(keys() != null, !key().isEmpty(), model(), MODELS, dayMax(),
                failed ? problem.getSettingValue() : null, failed ? problem.getUpdateTime() : null, last == null ? null : last.getUpdateTime());
    }

    void failed(String reason) {
        mapper.upsert(LAST_ERROR, reason, null);
    }

    void worked() {
        if (!text(LAST_ERROR).isEmpty())
            mapper.upsert(LAST_ERROR, "", null);
    }

    /** 打开之前先问一次，填错了就不保存。 */
    public void save(AiSettingDTO dto, Long userId) {
        if (!MODELS.contains(dto.model()))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        String typed = dto.key() == null ? "" : dto.key().trim();
        String key = typed.isEmpty() ? key() : typed;
        if (dto.enabled()) {
            if (key.isEmpty())
                throw new BusinessException(ResultCodeEnum.AI_KEY_REQUIRED);
            summarizer.check(new Keys(key, dto.model()));
        }
        transaction.executeWithoutResult(status -> {
            mapper.upsert(KEY, key.isEmpty() ? "" : cipher.encrypt(key), userId);
            mapper.upsert(MODEL, dto.model(), userId);
            mapper.upsert(DAY_MAX, dto.dayMax().toString(), userId);
            mapper.upsert(LAST_ERROR, "", userId);
            mapper.upsert(ENABLED, dto.enabled().toString(), userId);
        });
    }
}
