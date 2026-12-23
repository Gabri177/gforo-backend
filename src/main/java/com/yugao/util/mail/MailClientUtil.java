package com.yugao.util.mail;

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
        sender.send(message);
    }
}
