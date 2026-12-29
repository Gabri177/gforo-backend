package com.yugao.service.system;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.email.HtmlEmail;
import com.yugao.enums.MailEncryptionEnum;
import com.yugao.service.builder.EmailBuilder;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.business.system.SiteSettings;
import com.yugao.service.business.system.MailSettingService;
import com.yugao.service.business.system.MailSettingService.MailAccount;
import com.yugao.util.mail.MailClientUtil;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 发出去的信长什么样。不依赖数据库、Redis 和邮箱，可以单独运行 */
class EmailTest {

    private final SiteSettings settings = mock(SiteSettings.class);
    private final EmailBuilder builder = new EmailBuilder(new SiteAddress(new VisitorAddress(List.of()), settings), settings);

    @BeforeEach
    void setUp() {
        when(settings.address()).thenReturn("https://forum.example.com");
        when(settings.codeMinutes()).thenReturn(3);
        reading("zh-CN");
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void reading(String language) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", language);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private List<EmailBuilder.Mail> all() {
        return List.of(builder.activation("a@b.example", "482913"), builder.resetPassword("482913"), builder.changeEmail("482913"), builder.test());
    }

    @Test
    void subjectsSayWhoAndWhat() {
        for (String language : List.of("zh-CN", "en")) {
            reading(language);
            List<EmailBuilder.Mail> mails = all();
            assertEquals(4, mails.stream().map(EmailBuilder.Mail::subject).distinct().count());
            for (EmailBuilder.Mail mail : mails) {
                assertTrue(mail.subject().contains("Gforo"), mail.subject());
                assertFalse(mail.subject().matches(".*[!！【】].*"), mail.subject());
                assertTrue(mail.subject().length() <= 50, mail.subject());
            }
            mails.subList(0, 3).forEach(mail -> assertTrue(mail.subject().endsWith("482913"), mail.subject()));
        }
    }

    /** 图片会让垃圾邮件的分数涨一大截 */
    @Test
    void hasNoPicturesAndNoScripts() {
        for (EmailBuilder.Mail mail : all())
            assertFalse(Pattern.compile("<img|<script|url\\(|cid:|display:\\s*none").matcher(mail.html()).find(), mail.subject());
    }

    /** 两份说的要是同一件事 */
    @Test
    void textSaysTheSameAsTheHtml() {
        for (String language : List.of("zh-CN", "en")) {
            reading(language);
            for (EmailBuilder.Mail mail : all()) {
                assertFalse(mail.text().contains("<"), mail.text());
                for (String line : mail.text().split("\n+"))
                    for (String part : line.replaceFirst("^(验证码：|Code: )", "").split("[：:] ?(?=https)"))
                        assertTrue(mail.html().contains(part), part);
            }
        }
    }

    @Test
    void everyTagIsClosed() {
        for (EmailBuilder.Mail mail : all())
            for (String tag : List.of("table", "tr", "td", "div", "p", "a", "h1")) {
                assertEquals(count(mail.html(), "<" + tag + "[ >]"), count(mail.html(), "</" + tag + ">"), tag);
            }
    }

    private static long count(String text, String pattern) {
        return Pattern.compile(pattern).matcher(text).results().count();
    }

    @Test
    void linksOnlyToAnAddressEveryoneCanOpen() {
        assertTrue(builder.activation("a+b@x.example", "482913").text().contains("https://forum.example.com/register/a+b@x.example/482913"));
        assertTrue(builder.activation("a/b?c@x.example", "482913").text().contains("/register/a%2Fb%3Fc@x.example/482913"));
        for (String home : List.of("http://localhost:3000", "http://192.168.1.4:3000", "http://[::1]:3000", "http://gforo", "http://nas.local")) {
            when(settings.address()).thenReturn(home);
            EmailBuilder.Mail mail = builder.activation("a@b.example", "482913");
            assertFalse(mail.html().contains("href"), home);
            assertFalse(mail.text().contains("http"), home);
            assertTrue(mail.html().contains("482913") && !mail.html().contains("按钮"), home);
        }
    }

    /** 在队列里要变成一段文字再变回来。升级前排着队的信没有纯文字那一份，也要寄得出去 */
    @Test
    void survivesTheQueue() throws Exception {
        ObjectMapper json = new ObjectMapper();
        HtmlEmail email = builder.resetPassword("482913").to("a@b.example");
        assertEquals(email, json.readValue(json.writeValueAsString(email), HtmlEmail.class));
        HtmlEmail old = json.readValue("{\"to\":\"a@b.example\",\"subject\":\"s\",\"content\":\"<p>hi</p>\"}", HtmlEmail.class);
        MimeMessage sent = send(old, "Gforo");
        assertTrue(sent.getContentType().startsWith("text/html"), sent.getContentType());
    }

    @Test
    void sendsBothVersionsWithProperHeaders() throws Exception {
        MimeMessage sent = send(builder.resetPassword("482913").to("a@b.example"), "");
        assertEquals("你的 Gforo 找回密码验证码：482913", sent.getSubject());
        assertEquals("Gforo <forum@example.com>", sent.getFrom()[0].toString());
        assertTrue(sent.getMessageID().matches("<[0-9a-f-]{36}@example\\.com>"), sent.getMessageID());
        assertEquals("auto-generated", sent.getHeader("Auto-Submitted", null));
        // 最外面就是两种写法，没有放附件的那一层
        assertTrue(sent.getContentType().startsWith("multipart/alternative"), sent.getContentType());
        MimeMultipart both = (MimeMultipart) sent.getContent();
        assertEquals(2, both.getCount());
        // 邮箱挑最后一种认识的，所以网页格式在后面
        assertTrue(both.getBodyPart(0).isMimeType("text/plain") && both.getBodyPart(1).isMimeType("text/html"));
        Matcher code = Pattern.compile("482913").matcher((String) both.getBodyPart(0).getContent());
        assertTrue(code.find());
    }

    /** 真的寄一次，只是把最后交给邮箱那一步换掉。返回对方会收到的样子 */
    private static MimeMessage send(HtmlEmail email, String fromName) throws Exception {
        MailSettingService settings = mock(MailSettingService.class);
        when(settings.getActiveAccount()).thenReturn(new MailAccount("mail.example.com", 587, MailEncryptionEnum.STARTTLS, "forum@example.com", "x", fromName));
        JavaMailSenderImpl sender = spy(new JavaMailSenderImpl());
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        doAnswer(call -> {
            MimeMessage message = call.getArgument(0);
            String id = message.getMessageID();
            message.saveChanges();
            message.setHeader("Message-ID", id);
            message.writeTo(wire);
            return null;
        }).when(sender).send(any(MimeMessage.class));
        when(settings.createSender(any())).thenReturn(sender);
        new MailClientUtil(settings).sendOrThrow(email);
        return new MimeMessage((Session) null, new ByteArrayInputStream(wire.toByteArray()));
    }
}
