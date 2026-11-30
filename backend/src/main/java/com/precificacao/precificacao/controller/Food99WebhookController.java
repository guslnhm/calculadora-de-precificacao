package com.precificacao.precificacao.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Webhook do app da 99Food (exigido no cadastro do app). A integração é só de leitura (financeiro e detalhes da
 * loja), então não tratamos eventos: só respondemos "ok" no formato da 99 e registramos o tipo do evento no log,
 * sem guardar o conteúdo (pode ter dados de cliente). Fica em /externo, fora do login do site.
 */
@RestController
@RequestMapping("/externo/99food/webhook")
public class Food99WebhookController {

    private static final Logger log = LoggerFactory.getLogger(Food99WebhookController.class);
    static final Map<String, Object> OK = Map.of("errno", 0, "errmsg", "ok");

    @GetMapping
    public Map<String, Object> verificar() {
        return OK;
    }

    @PostMapping
    public Map<String, Object> receber(@RequestBody(required = false) Map<String, Object> corpo) {
        Object tipo = corpo == null ? null : corpo.getOrDefault("type", corpo.get("event"));
        log.info("99Food webhook recebido (tipo: {}) — ignorado, integração só de leitura", tipo);
        return OK;
    }
}
