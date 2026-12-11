package com.precificacao.precificacao.ifood.financeiro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Uma vez, depois do deploy: os lançamentos passaram a ter chave pela identidade (não pelo JSON inteiro, que o iFood
 * muda entre buscas e fazia o mesmo lançamento ser somado duas vezes). Apaga o detalhe e as somas dos dias com
 * detalhe (os últimos ~45) e busca esses lançamentos de novo, já com a chave nova.
 */
@Component
public class FinanceiroChaveV2 {

    private static final Logger log = LoggerFactory.getLogger(FinanceiroChaveV2.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final FinanceiroIfoodRepository repo;
    private final FinanceiroIfoodService service;
    private final Clock clock;

    public FinanceiroChaveV2(FinanceiroIfoodRepository repo, FinanceiroIfoodService service, Clock clock) {
        this.repo = repo;
        this.service = service;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        if (repo.estado(FinanceiroIfoodRepository.CHAVE_V2) != null || !service.configurado()) {
            return;
        }
        Thread t = new Thread(this::refazer, "financeiro-chave-v2");
        t.setDaemon(true);
        t.start();
    }

    void refazer() {
        try {
            LocalDate hoje = LocalDate.now(clock.withZone(FUSO));
            LocalDate d0 = repo.prepararChaveV2(hoje.minusDays(FinanceiroIfoodRepository.DIAS_DETALHE));
            log.info("[financeiro] chave nova: somas a partir de {} apagadas; buscando de novo", d0);
            // começa uma semana antes: a API só devolve as semanas de apuração inteiras dentro da janela
            service.coletar(d0.minusDays(7), hoje.minusDays(1), false);
            log.info("[financeiro] chave nova: lançamentos desde {} refeitos", d0);
        } catch (RuntimeException e) {
            log.warn("[financeiro] refeitura da chave falhou: {}", e.getMessage(), e);
        }
    }
}
