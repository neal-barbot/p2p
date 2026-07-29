$(document).ready(function () {
    function getRsaPublicKey() {
        return window.BARBOT_CONFIG && window.BARBOT_CONFIG.rsaPublicKey;
    }

    function toRsaPublicPem(publicKey) {
        if (!publicKey) {
            return '';
        }
        if (publicKey.includes('BEGIN PUBLIC KEY')) {
            return publicKey;
        }
        return '-----BEGIN PUBLIC KEY-----\n'
            + publicKey.match(/.{1,64}/g).join('\n')
            + '\n-----END PUBLIC KEY-----';
    }

    // 移动端菜单切换
    const mobileMenuBtn = document.getElementById('mobileMenuBtn');
    const mobileMenu = document.getElementById('mobileMenu');
    const mobileMenuOverlay = document.getElementById('mobileMenuOverlay');

    function toggleMobileMenu() {
        mobileMenu.classList.toggle('active');
        mobileMenuOverlay.classList.toggle('active');
        document.body.style.overflow = mobileMenu.classList.contains('active') ? 'hidden' : '';
    }

    mobileMenuBtn.addEventListener('click', toggleMobileMenu);
    mobileMenuOverlay.addEventListener('click', toggleMobileMenu);

    // 点击菜单项关闭菜单
    document.querySelectorAll('.mobile-nav-links a').forEach(link => {
        link.addEventListener('click', toggleMobileMenu);
    });

    // 回到顶部按钮
    $(window).scroll(function () {
        if ($(this).scrollTop() > 300) {
            $('.back-to-top').addClass('show');
        } else {
            $('.back-to-top').removeClass('show');
        }
    });

    $('.back-to-top').click(function () {
        $('html, body').animate({scrollTop: 0}, 800);
        return false;
    });

    // 导航栏滚动效果
    $(window).scroll(function () {
        if ($(this).scrollTop() > 100) {
            $('.navbar').css('padding', '0.8rem 5%');
        } else {
            $('.navbar').css('padding', '1rem 5%');
        }
    });

    // 页面加载时检查是否有记住的账号信息
    $(document).ready(function () {
        const rememberUsername = localStorage.getItem('rememberUsername');
        if (rememberUsername) {
            $('#username').val(rememberUsername);
            $('#remember').prop('checked', true);
        }
    });

    // 登录表单提交
    $('#loginForm').submit(function (e) {
        e.preventDefault();

        let username = $('#username').val().trim();
        let password = $('#password').val();
        const remember = $('#remember').is(':checked');

        if (!username || !password) {
            showMessage('请输入邮箱和密码', 'error');
            return;
        }
        // if (!validateUsername(username)) {
        //     showMessage('请输入有效的用户名/电子邮箱地址', 'error');
        //     return;
        // }
        $("#username").focus();

        // 保存或清除记住的账号
        if (remember) {
            localStorage.setItem('rememberUsername', username);
        } else {
            localStorage.removeItem('rememberUsername');
        }

        const publicKey = getRsaPublicKey();
        if (!publicKey) {
            showMessage('登录服务尚未配置，请联系管理员。', 'error');
            return;
        }
        const encrypt = new JSEncrypt();
        // RSA_PUBLIC may be raw base64 SPKI (no PEM headers); JSEncrypt prefers PEM.
        const pem = publicKey.includes('BEGIN PUBLIC KEY')
            ? publicKey
            : ('-----BEGIN PUBLIC KEY-----\n' + publicKey.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----');
        encrypt.setPublicKey(pem);
        username = encrypt.encrypt(username);
        password = encrypt.encrypt(password);
        if (!username || !password) {
            showMessage('登录加密失败，请强制刷新页面后重试（Ctrl+Shift+R）。', 'error');
            return;
        }

        // 显示加载状态
        showMessage('正在登录...', 'loading');

        const form = new FormData();
        form.append("username", username);
        form.append("password", password);

        $.ajax({
            url: "/api/admin/authentication",
            type: "post",
            data: form,
            dataType: "json",
            processData: false,
            contentType: false,
            async: true,
            timeout: 5000,
            success: function (data) {
                if (data.status === 0) {
                    showMessage('登录成功! 正在跳转...', 'success');
                    const param = new URLSearchParams(window.location.search);
                    const redirect = param.get("redirect_url") || "/chip/compare-v2";
                    window.location.href = redirect;
                } else {
                    // 登录失败
                    showMessage(data.message, 'error');
                }
            },
            error: function (xhr, status, error) {
                if (status === 'timeout') {
                    showMessage('请求超时，请检查网络或稍后再试。', "error");
                } else {
                    showMessage('登录失败: ' + error, "error");
                }
            }
        })
    });

    // 显示消息
    function showMessage(message, type) {
        // 移除现有消息
        $('.form-message').remove();

        const color = type === 'error' ? '#b42318' :
            type === 'success' ? '#788c5d' :
                type === 'loading' ? '#d97757' : '#787773';

        const messageEl = $(`
                <div class="form-message" style="
                    text-align: center;
                    padding: 0.8rem;
                    margin-top: 1rem;
                    border-radius: 6px;
                    background: ${color}20;
                    color: ${color};
                    border: 1px solid ${color}30;
                    animation: fadeIn 0.3s ease-in-out;
                ">
                    ${type === 'loading' ? '<i class="fas fa-spinner fa-spin" style="margin-right: 10px;"></i>' : ''}
                    ${message}
                </div>
            `);

        $('#loginForm').append(messageEl);

        // 如果是错误消息，5秒后消失
        if (type === 'error') {
            setTimeout(() => {
                messageEl.fadeOut(500, () => messageEl.remove());
            }, 5000);
        }
    }

    // // 验证用户名格式
    // function validateUsername(username) {
    //     const re = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    //     return re.test(username);
    // }

    // 注册相关变量
    let currentStep = 1;
    let verifiedEmail = '';
    let countdownInterval;

    // 打开注册浮窗
    function openRegisterModal() {
        $('#registerOverlay').addClass('active');
        resetRegisterForm();
    }

    // 关闭注册浮窗
    function closeRegisterModal() {
        $('#registerOverlay').removeClass('active');
        resetRegisterForm();
    }

    // 重置注册表单
    function resetRegisterForm() {
        currentStep = 1;
        verifiedEmail = '';
        clearInterval(countdownInterval);

        // 重置步骤指示器
        $('.step').removeClass('active');
        $('#step1').addClass('active');

        // 重置步骤内容
        $('.register-step-content').removeClass('active');
        $('#step1Content').addClass('active');

        // 重置表单
        $('#registerForm')[0].reset();
        $('#sendCodeBtn').text('发送验证码').prop('disabled', false);
        $('#resendCodeText').text('没有收到验证码？');
        $('#resendCodeBtn').show();

        // 清除消息
        $('.form-message').remove();
    }

    // 切换到指定步骤
    function goToStep(step) {
        // 更新步骤指示器
        $('.step').removeClass('active');
        $('#step' + step).addClass('active');

        // 更新步骤内容
        $('.register-step-content').removeClass('active');
        $('#step' + step + 'Content').addClass('active');

        currentStep = step;
    }

    // 显示消息
    function showRegisterMessage(message, type) {
        // 移除现有消息
        $('.form-message').remove();

        const color = type === 'error' ? '#b42318' :
            type === 'success' ? '#788c5d' :
                type === 'loading' ? '#d97757' : '#787773';

        const messageEl = $(`
            <div class="form-message" style="
                text-align: center;
                padding: 0.8rem;
                margin-top: 1rem;
                border-radius: 6px;
                background: ${color}20;
                color: ${color};
                border: 1px solid ${color}30;
                animation: fadeIn 0.3s ease-in-out;
            ">
                ${type === 'loading' ? '<i class="fas fa-spinner fa-spin" style="margin-right: 10px;"></i>' : ''}
                ${message}
            </div>
        `);

        $('#registerForm').append(messageEl);

        // 如果是错误消息，5秒后消失
        if (type === 'error') {
            setTimeout(() => {
                messageEl.fadeOut(500, () => messageEl.remove());
            }, 5000);
        }
    }

    // 验证邮箱格式
    function validateEmail(email) {
        const re = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
        return re.test(email);
    }

    // 验证密码强度
    function validatePassword(password) {
        // 至少8位，包含大小写字母和数字
        // const re = /^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z]).{8,}$/;
        const re = /^.{8,}$/;
        return re.test(password);
    }

    // 倒计时函数
    function startCountdown(seconds) {
        let remaining = seconds;
        $('#sendCodeBtn').prop('disabled', true).text(`${remaining}秒后重试`);
        $('#resendCodeBtn').hide();
        $('#resendCodeText').text(`请在${remaining}秒后重试`);

        countdownInterval = setInterval(() => {
            remaining--;
            if (remaining <= 0) {
                clearInterval(countdownInterval);
                $('#sendCodeBtn').prop('disabled', false).text('发送验证码');
                $('#resendCodeBtn').show();
                $('#resendCodeText').text('没有收到验证码？');
            } else {
                $('#sendCodeBtn').text(`${remaining}秒后重试`);
                $('#resendCodeText').text(`请在${remaining}秒后重试`);
            }
        }, 1000);
    }

    // 事件处理
    // 关闭注册浮窗
    $('#closeRegisterBtn').click(closeRegisterModal);
    $('#backToLoginBtn').click(closeRegisterModal);

    // 点击遮罩关闭浮窗
    $('#registerOverlay').click(function (e) {
        if (e.target === this) {
            closeRegisterModal();
        }
    });

    // 发送验证码
    $('#sendCodeBtn').click(function () {
        const email = $('#regEmail').val().trim();

        if (!email) {
            showRegisterMessage('请输入邮箱地址', 'error');
            return;
        }

        if (!validateEmail(email)) {
            showRegisterMessage('请输入有效的邮箱地址', 'error');
            return;
        }

        showRegisterMessage('正在发送验证码...', 'loading');

        // 加密邮箱
        const publicKey = getRsaPublicKey();
        const encrypt = new JSEncrypt();
        encrypt.setPublicKey(toRsaPublicPem(publicKey));
        const encryptedEmail = encrypt.encrypt(email);

        // 发送请求
        $.ajax({
            url: '/api/register/send-verification-code',
            type: 'post',
            data: {email: encryptedEmail},
            dataType: 'json',
            success: function (data) {
                if (data.status === 0) {
                    showRegisterMessage('验证码已发送，请查收邮件', 'success');
                    verifiedEmail = email;
                    startCountdown(60);

                    // 3秒后自动跳转到验证码输入步骤
                    setTimeout(() => {
                        goToStep(2);
                    }, 3000);
                } else {
                    showRegisterMessage(data.message, 'error');
                }
            },
            error: function () {
                showRegisterMessage('发送验证码失败，请稍后再试', 'error');
            }
        });
    });

    // 重新发送验证码
    $('#resendCodeBtn').click(function () {
        $('#sendCodeBtn').click();
    });

    // 验证验证码
    $('#verifyCodeBtn').click(function () {
        const code = $('#verificationCode').val().trim();

        if (!code) {
            showRegisterMessage('请输入验证码', 'error');
            return;
        }

        if (code.length !== 6) {
            showRegisterMessage('验证码应为6位数字', 'error');
            return;
        }

        showRegisterMessage('正在验证...', 'loading');

        // 加密邮箱
        const publicKey = getRsaPublicKey();
        const encrypt = new JSEncrypt();
        encrypt.setPublicKey(toRsaPublicPem(publicKey));
        const encryptedEmail = encrypt.encrypt(verifiedEmail);

        // 发送请求
        $.ajax({
            url: '/api/register/verify-code',
            type: 'post',
            data: {
                email: encryptedEmail,
                code: code
            },
            dataType: 'json',
            success: function (data) {
                if (data.status === 0) {
                    showRegisterMessage('验证成功', 'success');

                    // 2秒后自动跳转到设置密码步骤
                    setTimeout(() => {
                        goToStep(3);
                    }, 2000);
                } else {
                    showRegisterMessage(data.message, 'error');
                }
            },
            error: function () {
                showRegisterMessage('验证失败，请稍后再试', 'error');
            }
        });
    });

    // 注册表单提交
    $('#registerForm').submit(function (e) {
        e.preventDefault();

        const nickname = $('#regNickname').val().trim();
        const password = $('#regPassword').val();
        const confirmPassword = $('#regConfirmPassword').val();
        const code = $('#verificationCode').val().trim();

        if (!nickname) {
            showRegisterMessage('请输入昵称', 'error');
            return;
        }

        if (!password) {
            showRegisterMessage('请输入密码', 'error');
            return;
        }

        if (!validatePassword(password)) {
            showRegisterMessage('密码长度至少8位', 'error');
            return;
        }

        if (password !== confirmPassword) {
            showRegisterMessage('两次输入的密码不一致', 'error');
            return;
        }

        if (!code) {
            showRegisterMessage('请输入验证码', 'error');
            return;
        }

        showRegisterMessage('正在注册...', 'loading');

        // 加密数据
        const publicKey = getRsaPublicKey();
        const encrypt = new JSEncrypt();
        encrypt.setPublicKey(toRsaPublicPem(publicKey));

        const encryptedEmail = encrypt.encrypt(verifiedEmail);
        const encryptedPassword = encrypt.encrypt(password);

        // 发送请求
        $.ajax({
            url: '/api/register',
            type: 'post',
            data: {
                email: encryptedEmail,
                password: encryptedPassword,
                nickname: nickname,
                verificationCode: code
            },
            dataType: 'json',
            success: function (data) {
                if (data.status === 0) {
                    showRegisterMessage('注册成功！正在跳转到登录页面...', 'success');

                    // 3秒后关闭注册浮窗
                    setTimeout(() => {
                        closeRegisterModal();
                        showMessage('注册成功，请使用新账户登录', 'success');
                    }, 3000);
                } else {
                    // 注册失败时，只显示错误消息，不执行跳转逻辑
                    showRegisterMessage(data.message, 'error');
                }
            },
            error: function () {
                showRegisterMessage('注册失败，请稍后再试', 'error');
            }
        });
    });

    // 在登录页面底部添加注册按钮
    $('.login-footer').html('还没有账户? <a href="#" id="showRegisterBtn">立即注册</a>');

    // 点击注册按钮打开注册浮窗
    $('#showRegisterBtn').click(function (e) {
        e.preventDefault();
        openRegisterModal();
    });

    // 添加回车键事件监听
    // 1. 邮箱验证页面回车自动发送验证码
    $('#regEmail').keypress(function(e) {
        if (e.which === 13) { // 回车键
            e.preventDefault(); // 阻止默认行为
            if (currentStep === 1) {
                $('#sendCodeBtn').click();
            }
        }
    });

    // 2. 验证码页面回车自动提交验证码
    $('#verificationCode').keypress(function(e) {
        if (e.which === 13) { // 回车键
            e.preventDefault(); // 阻止默认行为
            if (currentStep === 2) {
                $('#verifyCodeBtn').click();
            }
        }
    });

    // 3. 设置密码页面回车自动提交注册
    $('#regConfirmPassword').keypress(function(e) {
        if (e.which === 13) { // 回车键
            e.preventDefault(); // 阻止默认行为
            if (currentStep === 3) {
                $('#registerForm').submit();
            }
        }
    });

    // 4. 昵称输入框回车自动跳转到密码输入框
    $('#regNickname').keypress(function(e) {
        if (e.which === 13) { // 回车键
            e.preventDefault(); // 阻止默认行为
            if (currentStep === 3) {
                $('#regPassword').focus();
            }
        }
    });
});
