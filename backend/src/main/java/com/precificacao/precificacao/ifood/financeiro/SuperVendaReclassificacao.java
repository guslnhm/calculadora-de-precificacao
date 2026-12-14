package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Na subida, classifica para o Super (SuperVenda) as vendas já gravadas que ainda não têm a versão atual da regra:
 * as anteriores à regra e as de uma versão antiga. Só as recentes (a janela do Super é de até ~3 meses e meio).
 * As vendas novas já são classificadas ao gravar.
 */
@Component
public class SuperVendaReclassificacao {

    private static final Logger log = LoggerFactory.getLogger(SuperVendaReclassificacao.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final int DIAS = 130;
    static final int LOTE = 500;

    private final FinanceiroIfoodRepository repo;
    private final ObjectMapper json;
    private final Clock clock;

    public SuperVendaReclassificacao(FinanceiroIfoodRepository repo, ObjectMapper json, Clock clock) {
        this.repo = repo;
        this.json = json;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        Thread t = new Thread(this::classificar, "super-vendas");
        t.setDaemon(true);
        t.start();
    }

    void classificar() {
        LocalDate desde = LocalDate.now(clock.withZone(FUSO)).minusDays(DIAS);
        int total = 0;
        try {
            while (true) {
                List<FinanceiroIfoodRepository.VendaParaClassificar> lote = repo.vendasParaClassificar(desde, LOTE);
                if (lote.isEmpty()) {
                    break;
                }
                List<SuperVenda.Classificacao> cs = new ArrayList<>(lote.size());
                for (FinanceiroIfoodRepository.VendaParaClassificar v : lote) {
                    cs.add(SuperVenda.classificar(ler(v.json())));
                }
                repo.gravarClassificacoes(lote, cs);
                total += lote.size();
            }
            if (total > 0) {
                log.info("[super] {} vendas classificadas (regra v{})", total, SuperVenda.VERSAO);
            }
        } catch (RuntimeException e) {
            log.warn("[super] classificação das vendas parou em {}: {}", total, e.getMessage(), e);
        }
    }

    private JsonNode ler(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return json.readTree(s);
        } catch (Exception e) {
            return null;
        }
    }
}
