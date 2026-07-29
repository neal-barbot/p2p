package com.babata.chip.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class LoginController {
    @Value("${rsa.public:}")
    private String rsaPublicKey;

    @RequestMapping("/login")
    public String login(Model model) {
        model.addAttribute("rsaPublicKey", rsaPublicKey);
        return "login";
    }
}
