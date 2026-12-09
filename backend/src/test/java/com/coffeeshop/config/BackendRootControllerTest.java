package com.coffeeshop.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BackendRootControllerTest {
    @Test
    void rootReturnsBackendStatusJson() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BackendRootController()).build();

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.service").value("coffee-shop-backend"))
                .andExpect(jsonPath("$.status").value("running"));
    }
}
