package com.babata.chip.controller;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.service.UserBalanceService;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class ChipController {
    @Resource
    private UserBalanceService userBalanceService;

    @Value("${chip.compare.v2.enabled:false}")
    private boolean pin2PinV2Enabled;

    // 芯片对比
    @RequestMapping("/chip/compare")
    public String chipCompare(Model model) {
        UserContext uc = UserCache.getUserContext();
        model.addAttribute("username", uc.getUsername());
        model.addAttribute("nickname", uc.getNickname());
        model.addAttribute("totalBalance", userBalanceService.getUserBalance(uc.getUserid()).getTotalBalance());
        return "pin2pin";
    }

    @GetMapping("/chip/compare-v2")
    public String chipCompareV2(
            @RequestParam(required = false) String workspaceId,
            Model model
    ) {
        if (!pin2PinV2Enabled) {
            return "redirect:/chip/compare";
        }
        UserContext uc = UserCache.getUserContext();
        model.addAttribute("username", uc.getUsername());
        model.addAttribute("nickname", uc.getNickname());
        model.addAttribute("workspaceId", workspaceId == null ? "" : workspaceId);
        return "pin2pin_v2";
    }

    // 芯片对比 landing 页
    @RequestMapping("/chip/compare/landing")
    public String chipCompareLanding(Model model) {
        UserContext uc = UserCache.getUserContext();
        model.addAttribute("username", uc.getUsername());
        model.addAttribute("nickname", uc.getNickname());
        return "pin2pin_landing";
    }
}
