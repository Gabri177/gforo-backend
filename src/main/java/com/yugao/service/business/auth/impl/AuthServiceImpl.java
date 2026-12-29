package com.yugao.service.business.auth.impl;

import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.business.push.PushService;
import com.yugao.service.business.session.SessionService;
import com.yugao.service.limiter.Limits;
import com.yugao.constants.EventTypes;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.user.User;
import com.yugao.dto.auth.RefreshTokenDTO;
import com.yugao.dto.auth.UserForgetPasswordDTO;
import com.yugao.dto.auth.UserForgetPasswordResetDTO;
import com.yugao.dto.auth.UserRegisterDTO;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.auth.AuthService;
import com.yugao.service.business.captcha.CaptchaService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.builder.EmailBuilder;
import com.yugao.service.handler.EventHandler;
import com.yugao.util.security.PasswordUtil;
import com.yugao.service.handler.TokenHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.service.validator.CaptchaValidator;
import com.yugao.service.validator.UserValidator;
import com.yugao.vo.auth.NewAccessTokenVO;
import com.yugao.vo.auth.TokenInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserService userService;
    private final TokenHandler tokenHandler;
    private final CaptchaValidator captchaValidator;
    private final UserValidator userValidator;
    private final EmailBuilder emailBuilder;
    private final CaptchaService captchaService;
    private final EventHandler eventHandler;
    private final Limits limits;
    private final SessionService sessionService;
    private final PushService pushService;
    private final AccessTokens accessTokens;
    private final UserHandler userHandler;


    @Override
    public ResponseEntity<ResultFormat> login(UserRegisterDTO userRegisterDTO) {

        // symbol 这里让前端运行的时候生成固定的uuid 然后存到localstorage中 用来做设备标识符
        captchaValidator.validateAndClearGraphCaptchaVerifiedFlag(RedisKeyConstants.LOGIN, userRegisterDTO.getSymbol());
        User loginUser = userValidator.validateLoginCredentials(userRegisterDTO);
        // userValidator.validateIfIsBlocked(loginUser); // 目前status标志位已经不能用来验证是否验证过邮箱 这里的值要重新考虑
//        tokenHandler.invalidateExistingToken(loginUser.getId());
        TokenInfoVO tokenInfoVO = tokenHandler.generateAndStoreToken(loginUser, userRegisterDTO.getSymbol());
        return ResultResponse.success(tokenInfoVO);
    }

    @Override
    public ResponseEntity<ResultFormat> refreshAccessToken(RefreshTokenDTO refreshTokenDTO) {

        NewAccessTokenVO newAccessTokenVO = tokenHandler.refreshAccessToken(refreshTokenDTO);
        return ResultResponse.success(newAccessTokenVO);
    }

    @Override
    public ResponseEntity<ResultFormat> sendForgetPasswordCode(UserForgetPasswordDTO userForgetPasswordDTO) {

        captchaValidator.validateAndClearGraphCaptchaVerifiedFlag(
                RedisKeyConstants.FORGET_PASSWORD,
                userForgetPasswordDTO.getSymbol());

        // 构造邮件内容
        User user = userService.getUserByEmail(userForgetPasswordDTO.getEmail());
        if (user == null)
            throw new BusinessException(ResultCodeEnum.USER_NOT_FOUND);
        limits.mail(user.getEmail());
        limits.forgetMail(user.getId());
        String code = captchaService.generateSixDigitCaptcha(
                RedisKeyConstants.FORGET_PASSWORD,
                owner(userForgetPasswordDTO.getEmail(), userForgetPasswordDTO.getSymbol()));

        // 放到后台去发，不用等
        eventHandler.sendHtmlEmail(emailBuilder.resetPassword(code).to(user.getEmail()), EventTypes.FORGET_PASSWORD);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> verifyForgetPasswordCode(UserForgetPasswordDTO userForgetPasswordDTO, String code) {

        captchaValidator.validateSixDigitCaptcha(
                RedisKeyConstants.FORGET_PASSWORD,
                owner(userForgetPasswordDTO.getEmail(), userForgetPasswordDTO.getSymbol()),
                code);
        captchaValidator.markSixDigitCaptchaAsVerified(
                RedisKeyConstants.FORGET_PASSWORD,
                owner(userForgetPasswordDTO.getEmail(), userForgetPasswordDTO.getSymbol()));
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> resetPassword(UserForgetPasswordResetDTO userForgetPasswordResetDTO) {

        captchaValidator.validateAndClearSixDigitCaptchaVerifiedFlag(
                RedisKeyConstants.FORGET_PASSWORD,
                owner(userForgetPasswordResetDTO.getEmail(), userForgetPasswordResetDTO.getSymbol()));
        User existUser = userValidator.validateEmailExists(userForgetPasswordResetDTO.getEmail());
        String newPassword = PasswordUtil.encode(userForgetPasswordResetDTO.getPassword());
        boolean res = userService.updatePassword(existUser.getId(), newPassword);
        if (!res) {
            return ResultResponse.error(ResultCodeEnum.SQL_UPDATING_ERROR);
        }

        limits.passwordReset(existUser.getId(), userForgetPasswordResetDTO.getSymbol());
        userHandler.deleteUserCache(existUser.getId());
        // 改密码多半是怕别人在用，所有设备都退出
        sessionService.removeAllSessions(existUser.getId());
        pushService.forget(existUser.getId());
        accessTokens.revokeAll(existUser.getId());

        return ResultResponse.success(null);
    }

    /** 验证码只对要它的那台设备有效，别人在别处猜不到，也抢不走“已通过”的那几分钟。 */
    private static String owner(String email, String device) {
        return email.trim().toLowerCase() + "|" + device;
    }
}
