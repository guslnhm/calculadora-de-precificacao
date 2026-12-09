package com.precificacao.precificacao.ifood.financeiro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Compacta os lançamentos do Financeiro: soma o detalhe guardado em ifood_fin_evento_dia, mês a mês, e depois
 * mantém o detalhe só dos últimos 45 dias. Roda uma vez depois do deploy (numa thread, sem travar a subida) e,
 * todo dia às 06:50, apaga o detalhe que passou dos 45 dias.
 */
@Component
public class FinanceiroCompactacao {

    private static final Logger log = LoggerFactory.getLogger(FinanceiroCompactacao.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final String FEITO = "compactado";

    private final FinanceiroIfoodRepository repo;
    private final Clock clock;
    private volatile boolean rodando;

    public FinanceiroCompactacao(FinanceiroIfoodRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        if ("S".equals(repo.estado(FEITO))) {
            return;
        }
        Thread t = new Thread(this::compactar, "financeiro-compactacao");
        t.setDaemon(true);
        t.start();
    }

    synchronized void compactar() {
        if (rodando || "S".equals(repo.estado(FEITO))) {
            return;
        }
        rodando = true;
        try {
            LocalDate[] faixa = repo.faixaDetalhe();
            if (faixa != null) {
                long total = 0;
                for (LocalDate ini = faixa[0].withDayOfMonth(1); !ini.isAfter(faixa[1]); ini = ini.plusMonths(1)) {
                    LocalDate fim = ini.plusMonths(1).minusDays(1);
                    int n = repo.somarDetalhe(ini, fim);
                    total += n;
                    log.info("[financeiro] compactação {}: {} somas", ini.toString().substring(0, 7), n);
                }
                log.info("[financeiro] compactação: {} somas no total", total);
            }
            repo.gravarEstado(FEITO, "S");
            repo.podarDetalhe(corte(), true);
            log.info("[financeiro] compactação concluída; detalhe só a partir de {}", corte());
        } catch (RuntimeException e) {
            log.warn("[financeiro] compactação falhou: {}", e.getMessage(), e);
        } finally {
            rodando = false;
        }
    }

    LocalDate corte() {
        return LocalDate.now(clock.withZone(FUSO)).minusDays(FinanceiroIfoodRepository.DIAS_DETALHE);
    }

    @Scheduled(cron = "0 50 6 * * *", zone = "America/Sao_Paulo")
    public void podarDiario() {
        if (!"S".equals(repo.estado(FEITO))) {
            return;
        }
        try {
            repo.podarDetalhe(corte(), false);
        } catch (RuntimeException e) {
            log.warn("[financeiro] limpeza do detalhe falhou: {}", e.getMessage());
        }
    }
}
