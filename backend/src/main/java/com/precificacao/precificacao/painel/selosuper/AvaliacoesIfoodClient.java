package com.precificacao.precificacao.painel.selosuper;

import com.fasterxml.jackson.databind.JsonNode;
import com.precificacao.precificacao.ifood.IfoodException;
import com.precificacao.precificacao.avaliacoes.AvaliacoesApp;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Nota e quantidade de avaliações de uma loja pela API de avaliações do iFood (módulo Review), com o app de
 * avaliações (AvaliacoesApp).
 *
 * Tenta o sumário da loja (v2 e v1). Se o sumário não existir para a conta, soma a listagem dos últimos 90 dias
 * (as avaliações valem 3 meses). 403 = o app não tem o módulo de avaliações ou a loja não autorizou.
 */
@Component
public class AvaliacoesIfoodClient {

    public record Resumo(BigDecimal nota, Integer total, String fonte) {
    }

    static final List<String> CAMPOS_NOTA = List.of("score", "averageScore", "average", "rating", "averageRating", "nota");
    /** validReviewsCount = avaliações válidas dos últimos 3 meses (as que contam para a nota); totalReviewsCount é a vida toda. */
    static final List<String> CAMPOS_TOTAL = List.of("validReviewsCount", "reviewsCount", "total", "totalCount",
            "totalElements", "count", "totalReviewsCount");
    private static final int TAMANHO_PAGINA = 50;
    private static final int MAX_PAGINAS = 60;

    private final AvaliacoesApp app;

    public AvaliacoesIfoodClient(AvaliacoesApp app) {
        this.app = app;
    }

    public boolean configurado() {
        return app.configurado();
    }

    /**
     * Nota e quantidade como a página do Super: média simples de todas as avaliações desde o início da janela do Super
     * (dia 1 do mês retrasado), pela listagem. Conferido na Ceilândia em 14/12: Portal 4,5 (73 avaliações), listagem
     * 4,45 (75), enquanto o resumo da API dava 4,6 (85 "válidas", em outro período). Se a listagem falhar, usa o resumo.
     */
    public Resumo resumo(String merchantId) {
        try {
            return pelaListagem(merchantId);
        } catch (IfoodException e) {
            if (e.getStatus() == 403 || e.getStatus() == 401) {
                throw e;
            }
            IfoodException ultimo = e;
            for (String versao : List.of("v2.0", "v1.0")) {
                try {
                    JsonNode r = app.http().get("/review/" + versao + "/merchants/" + merchantId + "/summary");
                    Resumo s = lerSumario(r, "summary " + versao);
                    if (s.nota() != null) {
                        return s;
                    }
                } catch (IfoodException x) {
                    ultimo = x;
                }
            }
            throw ultimo;
        }
    }

    static Resumo lerSumario(JsonNode r, String fonte) {
        BigDecimal nota = numero(r, CAMPOS_NOTA);
        BigDecimal total = numero(r, CAMPOS_TOTAL);
        return new Resumo(nota == null ? null : nota.setScale(2, RoundingMode.HALF_UP), total == null ? null : total.intValue(), fonte);
    }

    private Resumo pelaListagem(String merchantId) {
        java.time.ZoneId sp = java.time.ZoneId.of("America/Sao_Paulo");
        String de = SeloSuperRegras.inicioJanela(java.time.LocalDate.now(sp)).atStartOfDay(sp).toInstant().toString();
        BigDecimal soma = BigDecimal.ZERO;
        int n = 0;
        for (int pagina = 1; pagina <= MAX_PAGINAS; pagina++) {
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("page", pagina);
            q.put("pageSize", TAMANHO_PAGINA);
            q.put("addCount", true);
            q.put("dateFrom", de);
            JsonNode r = app.http().get("/review/v2.0/merchants/" + merchantId + "/reviews", q);
            JsonNode itens = itens(r);
            for (JsonNode a : itens) {
                BigDecimal s = numero(a, CAMPOS_NOTA);
                if (s != null) {
                    soma = soma.add(s);
                    n++;
                }
            }
            if (itens.size() < TAMANHO_PAGINA) {
                break;
            }
        }
        BigDecimal nota = n == 0 ? null : soma.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        return new Resumo(nota, n, "listagem v2.0 desde " + de.substring(0, 10));
    }

    static JsonNode itens(JsonNode r) {
        if (r == null) {
            return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
        }
        if (r.isArray()) {
            return r;
        }
        for (String c : List.of("reviews", "content", "items", "data")) {
            if (r.path(c).isArray()) {
                return r.path(c);
            }
        }
        return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
    }

    /** Primeiro campo numérico com um dos nomes, no objeto ou num nível abaixo ("summary": {...}). */
    static BigDecimal numero(JsonNode r, List<String> nomes) {
        if (r == null || !r.isObject()) {
            return null;
        }
        for (String c : nomes) {
            JsonNode v = r.get(c);
            if (v != null && v.isNumber()) {
                return v.decimalValue();
            }
            if (v != null && v.isTextual() && v.asText().matches("-?\\d+(\\.\\d+)?")) {
                return new BigDecimal(v.asText());
            }
        }
        var campos = r.fields();
        while (campos.hasNext()) {
            JsonNode filho = campos.next().getValue();
            if (filho.isObject()) {
                for (String c : nomes) {
                    JsonNode v = filho.get(c);
                    if (v != null && v.isNumber()) {
                        return v.decimalValue();
                    }
                }
            }
        }
        return null;
    }
}
