package com.precificacao.precificacao.ifood.financeiro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Busca automática do módulo Financeiro do iFood (só em produção, com o app configurado).
 *  - todo dia 07:15: últimos 15 dias (vendas, lançamentos, repasses e antecipações);
 *  - segunda 07:15: últimos 45 dias, para pegar cancelamentos e reembolsos lançados depois.
 * Roda numa thread própria; se já houver uma coleta rodando, pula.
 */
@Component
public class FinanceiroScheduler {

    private static final Logger log = LoggerFactory.getLogger(FinanceiroScheduler.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final FinanceiroIfoodService service;
    private final FinanceiroIfoodClient cli;
    private final Clock clock;

    public FinanceiroScheduler(FinanceiroIfoodService service, FinanceiroIfoodClient cli, Clock clock) {
        this.service = service;
        this.cli = cli;
        this.clock = clock;
    }

    /** Janela da busca do dia: 15 dias, ou 45 na segunda. */
    static LocalDate[] janela(LocalDate hoje) {
        int dias = hoje.getDayOfWeek() == DayOfWeek.MONDAY ? 45 : 15;
        return new LocalDate[]{hoje.minusDays(dias), hoje.minusDays(1)};
    }

    @Scheduled(cron = "0 15 7 * * *", zone = "America/Sao_Paulo")
    public void diaria() {
        if (!cli.configurado() || cli.homologacao()) {
            return;
        }
        LocalDate[] j = janela(LocalDate.now(clock.withZone(FUSO)));
        Thread t = new Thread(() -> {
            try {
                var r = service.coletar(j[0], j[1]);
                long erros = r.stream().filter(x -> x.erro() != null).count();
                log.info("[financeiro] busca automática {} a {}: {} loja(s), {} com erro", j[0], j[1], r.size(), erros);
            } catch (IllegalStateException e) {
                log.info("[financeiro] busca automática pulada: {}", e.getMessage());
            } catch (RuntimeException e) {
                log.warn("[financeiro] busca automática falhou: {}", e.getMessage());
            }
        }, "financeiro-diaria");
        t.setDaemon(true);
        t.start();
    }
}
