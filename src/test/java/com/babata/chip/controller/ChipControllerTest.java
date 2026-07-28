package com.babata.chip.controller;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;

class ChipControllerTest {
    @Test
    void disabledV2RouteReturnsToLegacyExperience() {
        ChipController controller = new ChipController();
        ReflectionTestUtils.setField(controller, "pin2PinV2Enabled", false);

        String view = controller.chipCompareV2("ws_nssine", new ExtendedModelMap());

        assertThat(view).isEqualTo("redirect:/chip/compare");
    }

    @Test
    void enabledV2RouteMountsRequestedWorkspace() {
        ChipController controller = new ChipController();
        ReflectionTestUtils.setField(controller, "pin2PinV2Enabled", true);
        UserContext context = new UserContext();
        context.setUsername("neal");
        context.setNickname("Neal");
        UserCache.setUserContext(context);
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.chipCompareV2("ws_nssine", model);

        assertThat(view).isEqualTo("pin2pin_v2");
        assertThat(model.get("workspaceId")).isEqualTo("ws_nssine");
    }
}
