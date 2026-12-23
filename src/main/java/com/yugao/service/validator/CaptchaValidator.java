package com.yugao.service.validator;

import com.yugao.service.limiter.Limits;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.service.base.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CaptchaValidator {

    @Value("${captcha.verifiedSixDigVerifyCodeExpireTimeMinutes}")
    private long verifiedSixDigVerifyCodeExpireTimeMinutes;

    @Value("${captcha.sixDigVerifyCodeExpireTimeMinutes}")
    private long sixDigVerifyCodeExpireTimeMinutes;

    private final RedisService redisService;
    private final Limits limits;

    // 判断是否已经通过数字验证码验证
    private boolean isSixDigitCaptchaVerified(String scene, String symbol) {
        return redisService.hasKey(RedisKeyConstants.buildSixDigitCaptchaVerifiedKey(scene, symbol)) &&
                "true".equals(redisService.get(RedisKeyConstants.buildSixDigitCaptchaVerifiedKey(scene, symbol)));
    }

    public void validateAndClearGraphCaptchaVerifiedFlag(String scene, String symbol) {
        boolean opr = redisService.hasKey(RedisKeyConstants.buildGraphCaptchaVerifiedKey(scene, symbol)) &&
                "true".equals(redisService.get(RedisKeyConstants.buildGraphCaptchaVerifiedKey(scene, symbol)));
        if (!opr) {
            throw new BusinessException(ResultCodeEnum.CAPTCHA_VERIFIED_ERROR);
        }
        redisService.delete(RedisKeyConstants.buildGraphCaptchaVerifiedKey(scene, symbol));
    }

    public void validateSixDigitCaptcha(String scene, String symbol, String code) {
        String key = RedisKeyConstants.buildSixDigitCaptchaKey(scene, symbol);
        String expected = redisService.get(key);
        if (expected == null)
            throw new BusinessException(ResultCodeEnum.SIX_DIGIT_CAPTCHA_EXPIRED);
        // 猜错几次就作废，不然几个小时就能试出来。先记次数再比对，同时发很多个请求也只有前几个有效
        if (!limits.codeTry(key, sixDigVerifyCodeExpireTimeMinutes)) {
            redisService.delete(key);
            throw new BusinessException(ResultCodeEnum.SIX_DIGIT_CAPTCHA_EXPIRED);
        }
        if (!expected.equals(code))
            throw new BusinessException(ResultCodeEnum.SIX_DIGIT_CAPTCHA_NOT_MATCH);
        // 用过就作废
        redisService.delete(key);
    }

    public void markSixDigitCaptchaAsVerified(String scene, String symbol){
        redisService.setTemporarilyByMinutes(
                RedisKeyConstants.buildSixDigitCaptchaVerifiedKey(scene, symbol),
                "true",
                verifiedSixDigVerifyCodeExpireTimeMinutes
        );
    }

    public void validateAndClearSixDigitCaptchaVerifiedFlag(String scene, String symbol){
        boolean res = isSixDigitCaptchaVerified(
                scene,
                symbol
        );
        if (!res)
            throw new BusinessException(ResultCodeEnum.SIX_DIGIT_CAPTCHA_NOT_MATCH);

        // 删除redis中存储的验证码
        redisService.delete(RedisKeyConstants.buildSixDigitCaptchaVerifiedKey(scene, symbol));
    }
}
