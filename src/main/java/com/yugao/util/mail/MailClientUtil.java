package com.yugao.util.mail;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.UUID;
import com.yugao.domain.email.HtmlEmail;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.system.MailSettingService;
import com.yugao.service.business.system.MailSettingService.MailAccount;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;

@Component
@RequiredArgsConstructor
public class MailClientUtil {

    private static final Logger logger = LoggerFactory.getLogger(MailClientUtil.class);

    /** 后台没填发件人名字时用 */
    private static final String DEFAULT_FROM_NAME = "Gforo";

    private final MailSettingService mailSettingService;
    private final ExecutorService postmen = postmen();

    public void sendMail(String to, String subject, String content) {
        try {
            sendOrThrow(HtmlEmail.builder().to(to).subject(subject).text(content).build());
        } catch (Exception e) {
            logger.error("Failed to send mail: " + e.getMessage());
        }
    }

    /**
     * 每次发送都读取当前设置，所以在管理页面修改后立即生效
     */
    public void sendOrThrow(HtmlEmail email) throws MessagingException, UnsupportedEncodingException {
        MailAccount account = mailSettingService.getActiveAccount();
        if (account == null)
            throw new BusinessException(ResultCodeEnum.MAIL_NOT_CONFIGURED);

        JavaMailSenderImpl sender = mailSettingService.createSender(account);
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
        helper.setFrom(account.username(), StringUtils.hasText(account.fromName()) ? account.fromName() : DEFAULT_FROM_NAME);
        helper.setTo(email.getTo());
        helper.setSubject(email.getSubject());
        if (email.getContent() != null && email.getText() != null)
            message.setContent(both(email.getText(), email.getContent()));
        else
            helper.setText(email.getContent() == null ? email.getText() : email.getContent(), email.getContent() != null);
        // 不写的话，编号的后半截是这台机器的名字，容器里就是一串乱码或者 localhost，垃圾邮件才这样
        message.setHeader("Message-ID", "<" + UUID.randomUUID() + account.username().substring(account.username().lastIndexOf('@')) + ">");
        // 告诉对方这是程序发的，不用自动回复“我在休假”
        message.setHeader("Auto-Submitted", "auto-generated");
        message.setHeader("X-Auto-Response-Suppress", "All");
        deliver(() -> sender.send(message));
    }

    /** 同一封信的两种写法，收信的那边挑一种显示。自己拼是因为 Spring 会在外面再套一层放附件的，邮箱看着像带了附件。 */
    private static MimeMultipart both(String text, String html) throws MessagingException {
        MimeBodyPart plain = new MimeBodyPart();
        plain.setText(text, "UTF-8");
        MimeBodyPart rich = new MimeBodyPart();
        rich.setText(html, "UTF-8", "html");
        return new MimeMultipart("alternative", plain, rich);
    }

    private static ExecutorService postmen() {
        ThreadPoolExecutor few = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                Thread.ofPlatform().name("mail-", 0).daemon().factory());
        few.allowCoreThreadTimeOut(true);
        return few;
    }

    /** 发信的库等对方回话时会一直占着线程。让虚拟线程去等，几封慢的就能让整个网站停住，所以单独用几个普通线程。 */
    private void deliver(Runnable send) {
        try {
            postmen.submit(send).get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException failed ? failed : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
