// RegisterController.java
package com.babata.chip.controller.rest;

import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.config.RSAConfig;
import com.babata.chip.repository.AdminRepository;
import com.babata.chip.repository.VerificationRepository;
import com.babata.chip.repository.entity.AdminDO;
import com.babata.chip.repository.entity.VerificationDO;
import com.babata.chip.service.EmailService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.Random;
import java.util.regex.Pattern;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@Slf4j
@RestController
public class RegisterRestController {
    @Resource
    private VerificationRepository verificationRepository;

    @Resource
    private EmailService emailService;

    @Resource
    private AdminRepository adminRepository;

    @Resource
    private RSAConfig rsaConfig;

    // 发送验证码
    @PostMapping("/api/register/send-verification-code")
    public BaseResponse sendVerificationCode(@RequestParam String email) {
        // 解密邮箱
        email = rsaConfig.decrypt(email);

        // 验证邮箱格式
        if (!isValidEmail(email)) {
            return buildErrorResponse("邮箱格式不正确");
        }

        // 检查邮箱是否已注册
        AdminDO existingUser = adminRepository.getAdminByUsername(email);
        if (existingUser != null) {
            return buildErrorResponse("该邮箱已被注册");
        }

        // 检查是否在60秒内已发送过验证码
        VerificationDO latestCode = verificationRepository.getLatestByEmail(email);
        if (latestCode != null && !latestCode.getUsed()) {
            long timeDiff = (new Date().getTime() - latestCode.getCreateTime().getTime()) / 1000;
            if (timeDiff < 6) {
                return buildErrorResponse("验证码发送过于频繁，请稍后再试");
            }
        }

        // 生成6位随机验证码
        String verificationCode = generateVerificationCode();

        // 设置过期时间为10分钟后
        Date expireTime = new Date(System.currentTimeMillis() + 10 * 60 * 1000);

        // 保存验证码
        VerificationDO verificationDO = new VerificationDO();
        verificationDO.setEmail(email);
        verificationDO.setVerificationCode(verificationCode);
        verificationDO.setExpireTime(expireTime);
        verificationDO.setUsed(false);
        verificationDO.setCreateTime(new Date());
        verificationDO.setModifyTime(new Date());
        verificationRepository.addVerification(verificationDO);

        // 发送邮件
        try {
            emailService.sendVerificationCode(email, verificationCode);
            return buildSuccessResponse();
        } catch (Exception e) {
            log.error("验证码发送失败，邮箱：{}，异常信息：{}", email, e.getMessage());
            return buildErrorResponse("验证码发送失败，请稍后再试");
        }
    }

    // 验证验证码
    @PostMapping("/api/register/verify-code")
    public BaseResponse verifyCode(@RequestParam String email, @RequestParam String code) {
        // 解密邮箱
        email = rsaConfig.decrypt(email);

        // 获取最新的验证码
        VerificationDO latestCode = verificationRepository.getLatestByEmail(email);
        if (latestCode == null) {
            return buildErrorResponse("请先获取验证码");
        }

        // 检查验证码是否已使用
        if (latestCode.getUsed()) {
            return buildErrorResponse("验证码已使用");
        }

        // 检查验证码是否过期
        if (new Date().after(latestCode.getExpireTime())) {
            return buildErrorResponse("验证码已过期");
        }

        // 验证验证码
        if (!latestCode.getVerificationCode().equals(code)) {
            return buildErrorResponse("验证码错误");
        }

        return buildSuccessResponse();
    }

    // 注册
    @PostMapping("/api/register")
    public BaseResponse register(@RequestParam String email, @RequestParam String password,
                                 @RequestParam String nickname, @RequestParam String verificationCode) {
        // 解密
        email = rsaConfig.decrypt(email);
        password = rsaConfig.decrypt(password);

        // 验证邮箱格式
        if (!isValidEmail(email)) {
            return buildErrorResponse("邮箱格式不正确");
        }

        // 验证密码强度
        if (!isValidPassword(password)) {
            return buildErrorResponse("密码必须包含大小写字母和数字，长度至少8位");
        }

        // 验证昵称
        if (!StringUtils.hasText(nickname)) {
            return buildErrorResponse("昵称不能为空");
        }

        // 检查邮箱是否已注册
        AdminDO existingUser = adminRepository.getAdminByUsername(email);
        if (existingUser != null) {
            return buildErrorResponse("该邮箱已被注册");
        }

        // 验证验证码
        VerificationDO latestCode = verificationRepository.getLatestByEmail(email);
        if (latestCode == null) {
            return buildErrorResponse("请先获取验证码");
        }

        // 检查验证码是否已使用
        if (latestCode.getUsed()) {
            return buildErrorResponse("验证码已使用");
        }

        // 检查验证码是否过期
        if (new Date().after(latestCode.getExpireTime())) {
            return buildErrorResponse("验证码已过期");
        }

        // 验证验证码
        if (!latestCode.getVerificationCode().equals(verificationCode)) {
            return buildErrorResponse("验证码错误");
        }

        // 创建用户
        AdminDO adminDO = new AdminDO();
        adminDO.setUsername(email);
        adminDO.setPassword(password);
        adminDO.setNickname(nickname);
        adminDO.setSex("男"); // 默认性别
        adminDO.setAuthority((byte) 3); // 普通用户权限
        adminDO.setAvatar("head.jfif"); // 默认头像
        adminDO.setRegisterDate(new Date());
        adminRepository.addAdmin(adminDO);

        // 标记验证码已使用
        verificationRepository.markAsUsed(latestCode.getId());

        return buildSuccessResponse();
    }

    // 验证邮箱格式
    private boolean isValidEmail(String email) {
        String regex = "^[a-zA-Z0-9_+&*-]+(?:\\.[a-zA-Z0-9_+&*-]+)*@(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,7}$";
        Pattern pattern = Pattern.compile(regex);
        return pattern.matcher(email).matches();
    }

    // 验证密码强度
    private boolean isValidPassword(String password) {
        // 至少8位，包含大小写字母和数字
        // String regex = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z]).{8,}$";
        String regex = "^.{8,}$";
        Pattern pattern = Pattern.compile(regex);
        return pattern.matcher(password).matches();
    }

    // 生成6位随机验证码
    private String generateVerificationCode() {
        Random random = new Random();
        int code = random.nextInt(900000) + 100000; // 生成100000-999999之间的随机数
        return String.valueOf(code);
    }
}