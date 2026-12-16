package com.precificacao.precificacao.ifood.financeiro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Depois do deploy, preenche em segundo plano a coluna "pronto" das vendas já gravadas (a partir do json guardado),
 * em lotes, sem travar a subida. As vendas novas já chegam com o campo preenchido.
 */
@Component
public class ProntoPreenchimento {

    private static final Logger log = LoggerFactory.getLogger(ProntoPreenchimento.class);
    static final int LOTE = 2000;

    private final FinanceiroIfoodRepository repo;

    public ProntoPreenchimento(FinanceiroIfoodRepository repo) {
        this.repo = repo;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        Thread t = new Thread(this::preencher, "vendas-pronto");
        t.setDaemon(true);
        t.start();
    }

    void preencher() {
        long total = 0;
        try {
            int n;
            while ((n = repo.preencherProntos(LOTE)) > 0) {
                total += n;
            }
            if (total > 0) {
                log.info("[pronto] {} vendas antigas preenchidas", total);
            }
        } catch (RuntimeException e) {
            log.warn("[pronto] preenchimento parou em {}: {}", total, e.getMessage());
        }
    }
}
