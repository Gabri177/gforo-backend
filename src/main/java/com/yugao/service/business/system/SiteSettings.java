package com.yugao.service.business.system;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.SiteSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.moderation.AdminNote;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.util.Date;

/** 站长在后台“网站”里改的：网站网址、验证码和改名的时间。没改过的照 application.yml 里的算。 */
@Component
@RequiredArgsConstructor
public class SiteSettings {

    static final String ADDRESS = "site.address", CODE_MINUTES = "account.code-minutes", MAIL_MINUTES = "account.mail-minutes",
            USERNAME_DAYS = "account.username-days", EMAIL_DAYS = "account.email-days", LOGIN_TRIES = "account.login-tries";

    private final SystemSettingMapper mapper;
    private final TransactionTemplate transaction;

    @Value("${frontend.url:}")
    private String fileAddress;
    @Value("${captcha.sixDigVerifyCodeExpireTimeMinutes:3}")
    private int fileCodeMinutes;
    @Value("${email.active-account.request-interval-time-minutes:1}")
    private int fileMailMinutes;
    @Value("${change.username-change-interval-limit-days:30}")
    private int fileUsernameDays;
    @Value("${change.email-change-interval-limit-days:30}")
    private int fileEmailDays;
    @Value("${login.wrong-password-tries:10}")
    private int fileLoginTries;

    public record View(String address, int codeMinutes, int mailMinutes, int loginTries, int usernameDays, int emailDays, Date updateTime) {}

    /** 谁都能看的：页面要写“几天内不能再改”，网站的服务器要知道自己的网址。 */
    public record Open(String address, int usernameDays, int emailDays) {}

    private String text(String key) {
        SystemSetting row = mapper.selectById(key);
        return row == null || row.getSettingValue() == null ? "" : row.getSettingValue();
    }

    private int number(String key, int otherwise) {
        try {
            return Integer.parseInt(text(key));
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** 后台填的网址，后面不带斜杠。没填是 null。 */
    public String address() {
        return origin(text(ADDRESS));
    }

    /** 文件或环境变量里写的网址，没有就是本机。 */
    public String fileAddress() {
        String origin = origin(fileAddress);
        return origin == null ? "http://localhost:3000" : origin;
    }

    /** 邮件里的六位数几分钟内有效。 */
    public int codeMinutes() {
        return Math.max(1, number(CODE_MINUTES, fileCodeMinutes));
    }

    /** 同一个邮箱，隔几分钟才能再发一封。 */
    public int mailMinutes() {
        return Math.max(1, number(MAIL_MINUTES, fileMailMinutes));
    }

    /** 同一个账号连着输错几次密码，就要等一会儿。 */
    public int loginTries() {
        return Math.max(3, number(LOGIN_TRIES, fileLoginTries));
    }

    /** 几天能改一次用户名，0 是随时能改。 */
    public int usernameDays() {
        return number(USERNAME_DAYS, fileUsernameDays);
    }

    public int emailDays() {
        return number(EMAIL_DAYS, fileEmailDays);
    }

    public Open open() {
        return new Open(address(), usernameDays(), emailDays());
    }

    public View view() {
        SystemSetting last = mapper.selectById(ADDRESS);
        return new View(address(), codeMinutes(), mailMinutes(), loginTries(), usernameDays(), emailDays(), last == null ? null : last.getUpdateTime());
    }

    public void save(SiteSettingDTO dto, Long userId) {
        String address = dto.address().isBlank() ? "" : origin(dto.address());
        if (address == null)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        AdminNote.add("before", view());
        transaction.executeWithoutResult(status -> {
            mapper.upsert(ADDRESS, address, userId);
            mapper.upsert(CODE_MINUTES, dto.codeMinutes().toString(), userId);
            mapper.upsert(MAIL_MINUTES, dto.mailMinutes().toString(), userId);
            mapper.upsert(LOGIN_TRIES, dto.loginTries().toString(), userId);
            mapper.upsert(USERNAME_DAYS, dto.usernameDays().toString(), userId);
            mapper.upsert(EMAIL_DAYS, dto.emailDays().toString(), userId);
        });
        AdminNote.add("after", view());
    }

    /** 只留下协议、域名和端口。不是网址的，或者里面带了账号的，是 null。 */
    public static String origin(String url) {
        try {
            URI uri = URI.create(url.strip());
            if (uri.getHost() == null || uri.getRawUserInfo() != null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())))
                return null;
            return uri.getScheme().toLowerCase() + "://" + uri.getHost().toLowerCase() + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
