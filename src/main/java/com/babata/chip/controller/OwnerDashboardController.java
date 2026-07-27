package com.babata.chip.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class OwnerDashboardController {

    @GetMapping("/dashboard")
    public String dashboard() {
        return "owner_dashboard";
    }
}
