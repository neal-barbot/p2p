package com.babata.chip.controller;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.service.Pin2PinWorkspaceService;
import com.babata.chip.service.UserBalanceService;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class ChipController {
    @Resource
    private UserBalanceService userBalanceService;

    @Resource
    private Pin2PinWorkspaceService pin2PinWorkspaceService;

    @Value("${chip.compare.v2.enabled:false}")
    private boolean pin2PinV2Enabled;

    // 芯片对比
    @RequestMapping("/chip/compare")
    public String chipCompare(Model model) {
        if (pin2PinV2Enabled) {
            return "redirect:/chip/compare-v2";
        }
        UserContext uc = UserCache.getUserContext();
        model.addAttribute("username", uc.getUsername());
        model.addAttribute("nickname", uc.getNickname());
        model.addAttribute("totalBalance", userBalanceService.getUserBalance(uc.getUserid()).getTotalBalance());
        return "pin2pin";
    }

    @GetMapping("/chip/compare-v2")
    public String chipCompareV2(
            @RequestParam(name = "workspaceId", required = false) String workspaceId,
            Model model
    ) {
        if (!pin2PinV2Enabled) {
            return "redirect:/chip/compare";
        }
        UserContext uc = UserCache.getUserContext();
        if (!StringUtils.hasText(workspaceId)) {
            String id = pin2PinWorkspaceService.openDefaultWorkspace(uc.getUserid());
            return "redirect:/chip/compare-v2?workspaceId=" + id;
        }
        model.addAttribute("username", uc.getUsername());
        model.addAttribute("nickname", uc.getNickname());
        model.addAttribute("workspaceId", workspaceId);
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
