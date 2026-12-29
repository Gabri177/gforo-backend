package com.yugao.service.builder;

import com.yugao.domain.email.HtmlEmail;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.business.system.SiteSettings;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * 论坛发出去的邮件。样子和网站一致：米白底、一张四个角不一样的白卡片、黄色按钮，卡片后面有一只我们自己画的小动物探出头来。
 * 样式写在标签上，用表格排，不带图片，各家邮箱都认，也不会因为没点“显示图片”而缺一块。
 * 收信人正在看中文就写中文，看英文就写英文（请求里的 Accept-Language），没带就是中文。
 * <p>
 * 怕被当成垃圾邮件，改的时候留意：标题写明是 Gforo 的什么信，不用感叹号和招揽的话；信里说清楚为什么会收到；
 * 同样的内容要有纯文字的一份；不放图片；链接只写网站自己的正式网址。
 */
@Component
@RequiredArgsConstructor
public class EmailBuilder {

    /** 一封还没写收信人的邮件 */
    public record Mail(String subject, String html, String text) {

        public HtmlEmail to(String address) {
            return HtmlEmail.builder().to(address).subject(subject).content(html).text(text).build();
        }
    }

    private static final String FONT = "font-family:'PingFang SC','HarmonyOS Sans SC','Microsoft YaHei',-apple-system,'Segoe UI',Roboto,sans-serif;";

    private final SiteAddress site;
    private final SiteSettings settings;

    /** 网址的样子由网站的 register/[email]/[code] 决定，改动时两边要一致。 */
    public Mail activation(String email, String code) {
        HttpServletRequest request = request();
        String home = request == null ? site.own() : site.of(request);
        // 指向 localhost 的按钮，收信人在手机上点不开，邮箱也容易当成骗人的信。这时只给验证码
        String link = isPublic(home) ? home + "/register/" + UriUtils.encodePathSegment(email, StandardCharsets.UTF_8) + "/" + code : null;
        return inChinese(request)
                ? code(MailAnimal.BEAR, "你的 Gforo 激活验证码：" + code, "欢迎来盖楼",
                        link == null ? "还差一步。在刚才的页面填上这个验证码，就能发帖、回复和点赞。" : "还差一步。在刚才的页面填上这个验证码，或者直接点下面的按钮。",
                        code, "激活账号", link, "有人用这个邮箱注册 Gforo", true)
                : code(MailAnimal.BEAR, "Your Gforo activation code: " + code, "Welcome to Gforo",
                        link == null ? "One step left. Enter this code on the page you came from to post, reply and like." : "One step left. Enter this code on the page you came from, or just use the button below.",
                        code, "Activate account", link, "someone signed up to Gforo with this address", false);
    }

    public Mail resetPassword(String code) {
        return inChinese(request())
                ? code(MailAnimal.OWL, "你的 Gforo 找回密码验证码：" + code, "找回密码", "在刚才的页面填上这个验证码，就能设新密码。", code, null, null, "有人要找回这个邮箱在 Gforo 的密码", true)
                : code(MailAnimal.OWL, "Your Gforo password reset code: " + code, "Reset your password", "Enter this code on the page you came from to set a new password.", code, null, null, "someone asked to reset the Gforo password for this address", false);
    }

    public Mail changeEmail(String code) {
        return inChinese(request())
                ? code(MailAnimal.PENGUIN, "你的 Gforo 更换邮箱验证码：" + code, "更换邮箱", "在刚才的页面填上这个验证码，以后就用这个邮箱。", code, null, null, "有人想把 Gforo 账号的邮箱换成这个", true)
                : code(MailAnimal.PENGUIN, "Your Gforo email change code: " + code, "Change your email", "Enter this code on the page you came from to start using this address.", code, null, null, "someone wants to use this address for their Gforo account", false);
    }

    public Mail test() {
        return inChinese(request())
                ? mail(MailAnimal.FROG, "Gforo 测试邮件：邮箱设置好了", "邮箱设置好了", "收到这封信，说明论坛能正常发邮件。注册和找回密码的验证码都会从这个邮箱发出去。", "", "", "这是管理员在后台发的测试邮件，不用回复。", true)
                : mail(MailAnimal.FROG, "Gforo test email: your settings work", "Your mail settings work", "This message means the forum can send email. Sign-up and password codes will come from this address.", "", "", "An admin sent this test from the forum settings. No reply needed.", false);
    }

    private Mail code(MailAnimal animal, String subject, String title, String intro, String code, String action, String link, String why, boolean zh) {
        int minutes = settings.codeMinutes();
        String valid = zh ? minutes + " 分钟内有效" : "Valid for " + minutes + (minutes == 1 ? " minute" : " minutes");
        StringBuilder html = new StringBuilder();
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:24px 0 0;\"><tr>")
                .append("<td class=\"sun\" align=\"center\" style=\"padding:20px 12px 18px;background:#fff1bf;border-radius:30px 22px 34px 20px / 24px 32px 22px 30px;\">")
                .append("<div class=\"ink\" style=\"font-size:38px;line-height:46px;font-weight:800;letter-spacing:9px;padding-left:9px;color:#191a17;\">")
                .append(HtmlUtils.htmlEscape(code)).append("</div>")
                .append("<div class=\"soft\" style=\"margin-top:4px;font-size:14px;line-height:22px;color:#5f6158;\">").append(valid).append("</div></td></tr></table>");
        StringBuilder text = new StringBuilder(zh ? "验证码：" : "Code: ").append(code).append('\n').append(valid);
        if (link != null) {
            String href = HtmlUtils.htmlEscape(link);
            // 底色画在格子上，不认 padding 的邮箱里按钮也有原来那么大
            html.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:22px 0 0;\"><tr><td style=\"background:#ffd02b;border-radius:20px 16px 22px 15px / 24px 19px 25px 18px;\">")
                    .append("<a href=\"").append(href).append("\" style=\"display:inline-block;padding:12px 26px;font-size:16px;line-height:24px;font-weight:700;color:#191a17;text-decoration:none;\">")
                    .append(action).append("</a></td></tr></table>")
                    .append("<p class=\"soft\" style=\"margin:18px 0 0;font-size:13px;line-height:21px;color:#666860;\">")
                    .append(zh ? "按钮点不开时，把这个链接复制到浏览器里：" : "If the button doesn't work, copy this link into your browser:")
                    .append("<br><a class=\"link\" href=\"").append(href).append("\" style=\"color:#1656cc;word-break:break-all;\">").append(href).append("</a></p>");
            text.append("\n\n").append(action).append(zh ? "：" : ": ").append(link);
        }
        String note = zh
                ? "收到这封信，是因为" + why + "。不是你的话，不用管它。验证码不要告诉别人。"
                : "You got this because " + why + ". If it wasn't you, just ignore it. Never share the code with anyone.";
        return mail(animal, subject, title, intro, html.toString(), text.toString(), note, zh);
    }

    private static Mail mail(MailAnimal animal, String subject, String title, String intro, String html, String text, String note, boolean zh) {
        String plain = title + "\n\n" + intro + "\n\n" + (text.isEmpty() ? "" : text + "\n\n") + note + "\n\nGforo\n";
        return new Mail(subject, page(animal, title, intro, html, note, zh), plain);
    }

    private static String page(MailAnimal animal, String title, String intro, String body, String note, boolean zh) {
        return "<!doctype html><html lang=\"" + (zh ? "zh-CN" : "en") + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                // 验证码是一串数字，别让手机当成电话号码
                + "<meta name=\"format-detection\" content=\"telephone=no\">"
                + "<meta name=\"color-scheme\" content=\"light dark\"><meta name=\"supported-color-schemes\" content=\"light dark\"><title>" + title + "</title>"
                + "<style>@media (prefers-color-scheme:dark){.paper{background:#0f100e!important}.card{background:#1a1b18!important}.sun{background:#4d4216!important}"
                + ".ink{color:#eeeee9!important}.soft{color:#a9aca2!important}.link{color:#8fb6ff!important}}</style></head>"
                + "<body class=\"paper\" style=\"margin:0;padding:0;background:#f4f4f1;\">"
                + "<table role=\"presentation\" class=\"paper\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f4f4f1;\"><tr><td align=\"center\" style=\"padding:28px 14px 40px;" + FONT + "\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:480px;\">"
                // 左边是标志，右边的小动物坐在卡片的上边
                + "<tr><td style=\"padding:0 8px 0;\"><table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr>"
                + "<td width=\"42\" style=\"width:42px;padding-bottom:4px;\"><div style=\"width:42px;height:42px;background:#ffd02b;border-radius:66% 34% 46% 54% / 48% 66% 34% 52%;font-size:24px;line-height:42px;font-weight:900;text-align:center;color:#191a17;\">G</div></td>"
                + "<td class=\"ink\" style=\"padding:0 0 4px 11px;font-size:23px;line-height:42px;font-weight:800;letter-spacing:-0.4px;color:#191a17;\">Gforo</td>"
                + "<td align=\"right\" valign=\"bottom\" style=\"padding-right:44px;font-size:0;line-height:0;\"><table role=\"presentation\" align=\"right\" cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\">" + animal.html() + "</td></tr></table></td></tr></table></td></tr>"
                + "<tr><td class=\"card\" style=\"padding:30px 28px 32px;background:#ffffff;border-radius:46px 32px 54px 30px / 36px 48px 34px 44px;\">"
                + "<h1 class=\"ink\" style=\"margin:0;font-size:26px;line-height:34px;font-weight:800;color:#191a17;\">" + title + "</h1>"
                + "<p class=\"soft\" style=\"margin:8px 0 0;font-size:16px;line-height:26px;color:#5f6158;\">" + intro + "</p>"
                + body
                + "</td></tr><tr><td class=\"soft\" style=\"padding:18px 12px 0;font-size:13px;line-height:21px;color:#666860;\">" + note + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    /** 别人也打得开的网址：有正式的域名，不是 localhost、内网名字或者一串 IP。 */
    static boolean isPublic(String origin) {
        String host = URI.create(origin).getHost();
        return host != null && host.contains(".") && host.matches(".*\\.[a-z][a-z0-9-]*[a-z0-9]") && !host.matches(".*\\.(localhost|local|lan|internal|test|home|arpa)");
    }

    private static HttpServletRequest request() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes ? attributes.getRequest() : null;
    }

    /** 请求里写了语言，而且第一个不是中文，才用英文 */
    private static boolean inChinese(HttpServletRequest request) {
        String wanted = request == null ? null : request.getHeader("Accept-Language");
        return wanted == null || wanted.isBlank() || wanted.startsWith("*") || wanted.trim().toLowerCase().startsWith("zh");
    }
}
