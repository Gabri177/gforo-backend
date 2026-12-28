package com.yugao.util.mail;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.system.MailSettingService;
import com.yugao.service.business.system.MailSettingService.MailAccount;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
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

    private final MailSettingService mailSettingService;
    private final ExecutorService postmen = postmen();

    public void sendMail(String to, String subject, String content) {
        try {
            sendOrThrow(to, subject, content, false);
        } catch (Exception e) {
            logger.error("Failed to send mail: " + e.getMessage());
        }
    }

    public void sendHtmlMail(String to, String subject, String htmlContent) {
        try {
            sendOrThrow(to, subject, htmlContent, true);
        } catch (Exception e) {
            logger.error("Failed to send HTML mail: " + e.getMessage());
        }
    }

    /**
     * 每次发送都读取当前设置，所以在管理页面修改后立即生效
     */
    public void sendOrThrow(String to, String subject, String content, boolean html)
            throws MessagingException, UnsupportedEncodingException {
        MailAccount account = mailSettingService.getActiveAccount();
        if (account == null)
            throw new BusinessException(ResultCodeEnum.MAIL_NOT_CONFIGURED);

        JavaMailSenderImpl sender = mailSettingService.createSender(account);
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        if (StringUtils.hasText(account.fromName()))
            helper.setFrom(account.username(), account.fromName());
        else
            helper.setFrom(account.username());
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(content, html);
        deliver(() -> sender.send(message));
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
