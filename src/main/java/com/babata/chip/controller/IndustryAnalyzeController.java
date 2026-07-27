package com.babata.chip.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class IndustryAnalyzeController {

    @RequestMapping("/industry_analyze")
    public String industryAnalyze() {
        return "industry_analyze";
    }
}
