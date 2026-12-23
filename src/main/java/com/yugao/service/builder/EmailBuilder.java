package com.yugao.service.builder;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.HtmlUtils;

/**
 * 论坛发出去的邮件。样子和网站一致：米白底、一张四个角不一样的白卡片、黄色按钮。
 * 只用写在标签上的样式和表格，不带图片，各家邮箱都认，也不会因为没点“显示图片”而缺一块。
 * 收信人正在看中文就写中文，看英文就写英文（请求里的 Accept-Language），没带就是中文。
 */
@Component
public class EmailBuilder {

    /** 一封邮件：标题和正文 */
    public record Mail(String subject, String html) {}

    private static final String FONT = "font-family:'PingFang SC','HarmonyOS Sans SC','Microsoft YaHei',-apple-system,'Segoe UI',Roboto,sans-serif;";

    @Value("${frontend.url}")
    private String frontendUrl;

    @Value("${captcha.sixDigVerifyCodeExpireTimeMinutes}")
    private long sixDigVerifyCodeExpireTimeMinutes;

    public String buildActivationLink(String email, String code) {
        return frontendUrl + "/register/" + email + "/" + code;
    }

    public Mail activation(String code, String link) {
        return inChinese()
                ? code("激活账号，验证码 " + code, "欢迎来盖楼", "还差一步，激活后就能发帖、回复和点赞。", code, "激活账号", link, true)
                : code("Your activation code: " + code, "Welcome to Gforo", "One step left. Activate your account to post, reply and like.", code, "Activate account", link, false);
    }

    public Mail resetPassword(String code) {
        return inChinese()
                ? code("找回密码，验证码 " + code, "找回密码", "在刚才的页面填上这个验证码，就能设新密码。", code, null, null, true)
                : code("Your password reset code: " + code, "Reset your password", "Enter this code on the page you came from to set a new password.", code, null, null, false);
    }

    public Mail changeEmail(String code) {
        return inChinese()
                ? code("更换邮箱，验证码 " + code, "更换邮箱", "在刚才的页面填上这个验证码，以后就用这个邮箱。", code, null, null, true)
                : code("Your email change code: " + code, "Change your email", "Enter this code on the page you came from to start using this address.", code, null, null, false);
    }

    public Mail test() {
        return inChinese()
                ? new Mail("Gforo 测试邮件", page("邮箱设置好了", "收到这封信，说明论坛能正常发邮件。注册和找回密码的验证码都会从这个邮箱发出去。", "", "这是管理员在后台发的测试邮件，不用回复。", true))
                : new Mail("Gforo test email", page("Your mail settings work", "This message means the forum can send email. Sign-up and password codes will come from this address.", "", "An admin sent this test from the forum settings. No reply needed.", false));
    }

    private Mail code(String subject, String title, String intro, String code, String action, String link, boolean zh) {
        StringBuilder body = new StringBuilder();
        body.append("<div style=\"margin:26px 0 0;padding:20px 12px 18px;background:#fff1bf;border-radius:30px 22px 34px 20px / 24px 32px 22px 30px;text-align:center;\">")
                .append("<div style=\"font-size:38px;line-height:46px;font-weight:800;letter-spacing:9px;padding-left:9px;color:#191a17;font-variant-numeric:tabular-nums;\">")
                .append(HtmlUtils.htmlEscape(code)).append("</div>")
                .append("<div style=\"margin-top:4px;font-size:14px;line-height:22px;color:#5f6158;\">")
                .append(zh ? sixDigVerifyCodeExpireTimeMinutes + " 分钟内有效" : "Valid for " + sixDigVerifyCodeExpireTimeMinutes + " minutes")
                .append("</div></div>");
        if (link != null) {
            String href = HtmlUtils.htmlEscape(link);
            body.append("<div style=\"margin-top:22px;\"><a href=\"").append(href)
                    .append("\" style=\"display:inline-block;padding:12px 26px;background:#ffd02b;border-radius:20px 16px 22px 15px / 24px 19px 25px 18px;font-size:16px;line-height:24px;font-weight:700;color:#191a17;text-decoration:none;\">")
                    .append(action).append("</a></div>")
                    .append("<p style=\"margin:18px 0 0;font-size:13px;line-height:21px;color:#6c6e65;\">")
                    .append(zh ? "按钮点不开时，把这个链接复制到浏览器里：" : "If the button doesn't work, copy this link into your browser: ")
                    .append("<br><a href=\"").append(href).append("\" style=\"color:#1656cc;word-break:break-all;\">").append(href).append("</a></p>");
        }
        String note = zh ? "不是你本人操作的话，不用管这封邮件。验证码不要告诉别人。" : "If this wasn't you, you can ignore this email. Never share the code with anyone.";
        return new Mail(subject, page(title, intro, body.toString(), note, zh));
    }

    private static String page(String title, String intro, String body, String note, boolean zh) {
        return "<!doctype html><html lang=\"" + (zh ? "zh-CN" : "en") + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                + "<meta name=\"color-scheme\" content=\"light\"><meta name=\"supported-color-schemes\" content=\"light\"><title>" + title + "</title></head>"
                + "<body style=\"margin:0;padding:0;background:#f4f4f1;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f4f4f1;\"><tr><td align=\"center\" style=\"padding:32px 14px 40px;" + FONT + "\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:480px;\">"
                + "<tr><td style=\"padding:0 8px 16px;\"><table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\"><tr>"
                + "<td width=\"42\" height=\"42\" align=\"center\" style=\"width:42px;height:42px;background:#ffd02b;border-radius:66% 34% 46% 54% / 48% 66% 34% 52%;font-size:24px;line-height:42px;font-weight:900;color:#191a17;\">G</td>"
                + "<td style=\"padding-left:11px;font-size:23px;line-height:42px;font-weight:800;letter-spacing:-0.4px;color:#191a17;\">Gforo</td></tr></table></td></tr>"
                + "<tr><td style=\"padding:30px 28px 32px;background:#ffffff;border-radius:46px 32px 54px 30px / 36px 48px 34px 44px;color:#191a17;\">"
                + "<h1 style=\"margin:0;font-size:26px;line-height:34px;font-weight:800;\">" + title + "</h1>"
                + "<p style=\"margin:8px 0 0;font-size:16px;line-height:26px;color:#5f6158;\">" + intro + "</p>"
                + body
                + "</td></tr><tr><td style=\"padding:18px 12px 0;font-size:13px;line-height:21px;color:#6c6e65;\">" + note + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    /** 请求里写了语言，而且第一个不是中文，才用英文 */
    private static boolean inChinese() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes))
            return true;
        String wanted = attributes.getRequest().getHeader("Accept-Language");
        return wanted == null || wanted.isBlank() || wanted.startsWith("*") || wanted.trim().toLowerCase().startsWith("zh");
    }
}
