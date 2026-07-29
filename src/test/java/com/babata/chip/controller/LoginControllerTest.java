package com.babata.chip.controller;

import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LoginControllerTest {

    @Test
    void exposesConfiguredRsaPublicKeyToLoginPage() {
        LoginController controller = new LoginController();
        ReflectionTestUtils.setField(controller, "rsaPublicKey", "test-public-key");
        ExtendedModelMap model = new ExtendedModelMap();

        Method login = assertDoesNotThrow(
                () -> LoginController.class.getDeclaredMethod("login", Model.class)
        );
        String view = assertDoesNotThrow(() -> (String) login.invoke(controller, model));

        assertEquals("login", view);
        assertEquals("test-public-key", model.get("rsaPublicKey"));
    }
}
