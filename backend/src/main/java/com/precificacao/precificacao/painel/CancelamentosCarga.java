package com.precificacao.precificacao.painel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * Na subida: carrega os cancelamentos por motivo dos últimos 120 dias das lojas que ainda não têm (o Super olha 90
 * dias). Depois disso a coleta diária mantém.
 */
@Component
public class CancelamentosCarga {

    private static final Logger log = LoggerFactory.getLogger(CancelamentosCarga.class);
    static final int DIAS = 120;
    static final int BLOCO = 30;

    private final PainelColetaService coleta;
    private final PainelRepository repo;
    private final PainelProperties cfg;
    private final Clock clock;

    public CancelamentosCarga(PainelColetaService coleta, PainelRepository repo, PainelProperties cfg, Clock clock) {
        this.coleta = coleta;
        this.repo = repo;
        this.cfg = cfg;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        if (!cfg.coletaAtiva() || !cfg.analyticsConfigurado()) {
            return;
        }
        Thread t = new Thread(this::carregar, "painel-cancelamentos");
        t.setDaemon(true);
        t.start();
    }

    void carregar() {
        try {
            LocalDate ontem = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo"))).minusDays(1);
            LocalDate ini = ontem.minusDays(DIAS - 1L);
            Set<String> feitas = repo.comCancelamentosDesde(ini.plusDays(7));
            List<String> lojas = repo.lojasAtivas().stream().filter(m -> !feitas.contains(m)).toList();
            if (lojas.isEmpty()) {
                return;
            }
            log.info("[painel] cancelamentos por motivo: carregando {} dias de {} lojas", DIAS, lojas.size());
            for (String m : lojas) {
                for (LocalDate de = ini; !de.isAfter(ontem); de = de.plusDays(BLOCO)) {
                    LocalDate ate = de.plusDays(BLOCO - 1L).isAfter(ontem) ? ontem : de.plusDays(BLOCO - 1L);
                    coleta.coletarCancelamentos(m, de, ate);
                }
            }
            log.info("[painel] cancelamentos por motivo: carga terminada");
        } catch (RuntimeException e) {
            log.warn("[painel] carga de cancelamentos falhou: {}", e.getMessage(), e);
        }
    }
}
