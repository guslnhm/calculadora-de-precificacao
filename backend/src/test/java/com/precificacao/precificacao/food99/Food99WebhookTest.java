package com.precificacao.precificacao.food99;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** O webhook da 99 responde ok sem login, com ou sem corpo. */
@SpringBootTest
@AutoConfigureMockMvc
public class Food99WebhookTest {

    @Autowired MockMvc mvc;

    @Test
    void respondeOkSemLogin() throws Exception {
        mvc.perform(get("/externo/99food/webhook")).andExpect(status().isOk()).andExpect(jsonPath("$.errno").value(0));
        mvc.perform(post("/externo/99food/webhook").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"orderNew\",\"data\":{\"order_id\":\"1\"}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.errmsg").value("ok"));
        mvc.perform(post("/externo/99food/webhook")).andExpect(status().isOk());
    }
}
