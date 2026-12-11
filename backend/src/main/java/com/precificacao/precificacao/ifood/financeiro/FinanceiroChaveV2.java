package com.precificacao.precificacao.ifood.financeiro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Uma vez, depois do deploy: os lançamentos passaram a ter chave pela identidade (não pelo JSON inteiro, que o iFood
 * muda entre buscas e fazia o mesmo lançamento ser somado duas vezes). Apaga o detalhe e as somas dos dias com
 * detalhe (os últimos ~45) das lojas ativas, logo na subida, e busca esses lançamentos de novo, já com a chave nova.
 * Só marca como feito quando todas as lojas voltam sem erro; se cair no meio, recomeça a busca na próxima subida.
 */
@Component
public class FinanceiroChaveV2 {

    private static final Logger log = LoggerFactory.getLogger(FinanceiroChaveV2.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final String FEITO = "chave_v2_ok";
    /** A API só devolve apurações inteiras dentro da janela: começa bem antes (o que tiver dia antes de d0 é pulado). */
    static final int MARGEM_DIAS = 35;
    static final int TENTATIVAS = 5;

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
        if ("S".equals(repo.estado(FEITO)) || !service.configurado()) {
            return;
        }
        try {
            List<String> lojas = service.merchantIds();
            String marcado = repo.estado(FinanceiroIfoodRepository.CHAVE_V2);
            LocalDate d0 = marcado != null ? LocalDate.parse(marcado)
                    : repo.prepararChaveV2(hoje().minusDays(FinanceiroIfoodRepository.DIAS_DETALHE), lojas);
            log.info("[financeiro] chave nova: somas a partir de {} apagadas; buscando de novo", d0);
            Thread t = new Thread(() -> refazer(d0, lojas), "financeiro-chave-v2");
            t.setDaemon(true);
            t.start();
        } catch (RuntimeException e) {
            log.warn("[financeiro] refeitura da chave não começou: {}", e.getMessage(), e);
        }
    }

    private LocalDate hoje() {
        return LocalDate.now(clock.withZone(FUSO));
    }

    void refazer(LocalDate d0, List<String> lojas) {
        List<String> pendentes = new ArrayList<>(lojas);
        try {
            for (int i = 1; i <= TENTATIVAS && !pendentes.isEmpty(); i++) {
                if (i > 1) {
                    Thread.sleep(10 * 60_000L);
                }
                List<FinanceiroIfoodService.Resultado> rs = service.coletarLojas(pendentes, d0.minusDays(MARGEM_DIAS),
                        hoje().minusDays(1));
                pendentes = new ArrayList<>(rs.stream().filter(r -> r.erro() != null)
                        .map(FinanceiroIfoodService.Resultado::merchantId).toList());
                log.info("[financeiro] chave nova, tentativa {}: {} lojas com erro", i, pendentes.size());
            }
            if (pendentes.isEmpty()) {
                repo.gravarEstado(FEITO, "S");
                log.info("[financeiro] chave nova: lançamentos desde {} refeitos", d0);
            } else {
                log.warn("[financeiro] chave nova: {} lojas ainda com erro; tenta de novo na próxima subida", pendentes.size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.warn("[financeiro] refeitura da chave falhou: {}", e.getMessage(), e);
        }
    }
}
