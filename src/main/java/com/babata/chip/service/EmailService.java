
package com.babata.chip.service;

import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {
    @Resource
    private JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String from;

    public void sendVerificationCode(String to, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject("BARBOT - 邮箱验证码");
        message.setText("您好，\n\n您正在注册BARBOT账户，验证码为：" + code + "，验证码有效期为10分钟，请及时使用。\n\n如果这不是您本人的操作，请忽略此邮件。\n\nBARBOT团队");
        mailSender.send(message);
    }
}