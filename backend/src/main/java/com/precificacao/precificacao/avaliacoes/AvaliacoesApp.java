package com.precificacao.precificacao.avaliacoes;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.precificacao.precificacao.ifood.IfoodHttp;
import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.ifood.merchant.IfoodMerchantClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Módulo Review (avaliações) do iFood, com o app próprio (IFOOD_REV_CLIENT_ID / IFOOD_REV_CLIENT_SECRET).
 * Enquanto não homologado, IFOOD_REV_HOMOLOGACAO=true (padrão) manda x-request-homologation: true.
 *
 * Endpoints (v2): listagem paginada (pageSize ≤ 100, datas ISO 8601 em UTC), detalhe, resposta (10 a 300 caracteres,
 * só com status NOT_REPLIED) e sumário (score, totalReviewsCount, validReviewsCount = últimos 3 meses).
 */
@Component
public class AvaliacoesApp {

    public static final String BASE = "/review/v2.0/merchants/";
    public static final int MAX_PAGINA = 100;

    private final IfoodHttp http;
    private final boolean configurado;
    private final boolean homologacao;
    private final String clientId;
    private final IfoodMerchantClient appPrincipal;

    public AvaliacoesApp(IfoodProperties base, ObjectMapper mapper, IfoodMerchantClient appPrincipal,
                         @Value("${IFOOD_REV_CLIENT_ID:}") String clientId,
                         @Value("${IFOOD_REV_CLIENT_SECRET:}") String clientSecret,
                         @Value("${IFOOD_REV_HOMOLOGACAO:true}") boolean homologacao) {
        IfoodProperties p = new IfoodProperties(clientId, clientSecret, base.baseUrl(), base.fuso(),
                base.timeoutSegundos(), base.maxTentativas());
        this.configurado = p.configurado();
        this.homologacao = homologacao;
        this.clientId = clientId == null ? "" : clientId.trim();
        this.appPrincipal = appPrincipal;
        this.http = new IfoodHttp(p, mapper);
        if (homologacao) {
            this.http.setCabecalhosExtras(Map.of("x-request-homologation", "true"));
        }
    }

    public boolean configurado() {
        return configurado;
    }

    public boolean homologacao() {
        return homologacao;
    }

    /** client_id do app (não é segredo; o iFood pede que apareça nos vídeos de homologação). */
    public String clientId() {
        return clientId;
    }

    public IfoodHttp http() {
        return http;
    }

    public record Loja(String merchantId, String nome) {
    }

    /**
     * Lojas para escolher na tela. Em produção vêm do app principal (que tem o módulo Merchant); no teste, a loja de
     * teste só aparece para o app de teste, então lista por ele mesmo.
     */
    public List<Loja> lojas() {
        List<Loja> out = new ArrayList<>();
        Iterable<JsonNode> lista = homologacao ? http.get("/merchant/v1.0/merchants") : appPrincipal.listarLojas();
        for (JsonNode m : lista) {
            out.add(new Loja(m.path("id").asText(), m.path("name").asText(m.path("id").asText())));
        }
        out.sort((a, b) -> a.nome().compareToIgnoreCase(b.nome()));
        return out;
    }

    public JsonNode listar(String merchantId, int pagina, int tamanho, String de, String ate) {
        return listar(merchantId, pagina, tamanho, de, ate, false);
    }

    /** livre: manda o pageSize como veio (teste de limite na homologação). */
    public JsonNode listar(String merchantId, int pagina, int tamanho, String de, String ate, boolean livre) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("page", Math.max(1, pagina));
        q.put("pageSize", livre ? tamanho : Math.min(MAX_PAGINA, Math.max(1, tamanho)));
        q.put("addCount", true);
        if (de != null && !de.isBlank()) {
            q.put("dateFrom", de);
        }
        if (ate != null && !ate.isBlank()) {
            q.put("dateTo", ate);
        }
        return http.get(BASE + merchantId + "/reviews", q);
    }

    public JsonNode detalhe(String merchantId, String reviewId) {
        return http.get(BASE + merchantId + "/reviews/" + reviewId);
    }

    public JsonNode responder(String merchantId, String reviewId, String texto) {
        return http.post(BASE + merchantId + "/reviews/" + reviewId + "/answers", Map.of("text", texto));
    }

    public JsonNode sumario(String merchantId) {
        return http.get(BASE + merchantId + "/summary");
    }
}
