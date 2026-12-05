package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.precificacao.precificacao.ifood.IfoodHttp;
import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.ifood.merchant.IfoodMerchantClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chamadas ao módulo Financial do iFood, com o app próprio (IFOOD_FIN_CLIENT_ID / IFOOD_FIN_CLIENT_SECRET).
 * Enquanto não homologado, IFOOD_FIN_HOMOLOGACAO=true (padrão) manda x-request-homologation: true.
 * Token, 401, 429 e 5xx (com backoff exponencial) ficam com o IfoodHttp.
 */
@Component
public class FinanceiroIfoodClient {

    /** Financial Events aceita no máximo 33 dias por consulta. */
    static final int MAX_DIAS_EVENTOS = 30;
    /** Teto de páginas por consulta, para não ficar preso num laço se a API repetir a página. */
    static final int MAX_PAGINAS = 200;

    private final IfoodHttp http;
    private final IfoodHttp httpSemHomologacao;
    private final boolean configurado;
    private final boolean homologacao;
    private final String clientId;
    private final IfoodMerchantClient appPrincipal;
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** Lojas ativas do painel (tabela ifood_merchant), para incluir as que o app principal não enxerga. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public FinanceiroIfoodClient(IfoodProperties base, ObjectMapper mapper, IfoodMerchantClient appPrincipal,
                                 @Value("${IFOOD_FIN_CLIENT_ID:}") String clientId,
                                 @Value("${IFOOD_FIN_CLIENT_SECRET:}") String clientSecret,
                                 @Value("${IFOOD_FIN_HOMOLOGACAO:true}") boolean homologacao) {
        IfoodProperties p = new IfoodProperties(clientId, clientSecret, base.baseUrl(), base.fuso(),
                Math.max(60, base.timeoutSegundos()), base.maxTentativas());   // páginas de vendas são lentas
        this.configurado = p.configurado();
        this.homologacao = homologacao;
        this.clientId = clientId == null ? "" : clientId.trim();
        this.appPrincipal = appPrincipal;
        this.http = new IfoodHttp(p, mapper);
        this.httpSemHomologacao = new IfoodHttp(p, mapper);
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

    /** client_id do app em uso (não é segredo; o iFood pede que apareça nos vídeos de homologação). */
    public String clientId() {
        return clientId;
    }

    /** Para a rota de teste: escolhe com ou sem o cabeçalho de homologação. */
    public IfoodHttp http(boolean comHomologacao) {
        return comHomologacao || homologacao ? http : httpSemHomologacao;
    }

    public record Loja(String merchantId, String nome) {
    }

    /**
     * Lojas para coletar. O app Financeiro usa só o módulo Financial: em produção a lista vem do app principal do
     * painel (que já tem o módulo Merchant); a loja que não autorizou o Financeiro responde 403 e fica marcada.
     * No ambiente de teste, a loja de teste só aparece para o app de teste, então lista por ele mesmo.
     */
    public List<Loja> lojas() {
        List<Loja> out = new ArrayList<>();
        Iterable<JsonNode> lista = homologacao ? http.get("/merchant/v1.0/merchants") : appPrincipal.listarLojas();
        java.util.Set<String> vistos = new java.util.HashSet<>();
        for (JsonNode m : lista) {
            if (vistos.add(m.path("id").asText())) {
                out.add(new Loja(m.path("id").asText(), m.path("name").asText(m.path("id").asText())));
            }
        }
        if (!homologacao && jdbc != null) {
            // lojas do painel que vêm de outro app (ex.: as Momma) e também autorizaram o Financeiro
            try {
                jdbc.query("SELECT merchant_id, nome FROM ifood_merchant WHERE ativo ORDER BY nome", rs -> {
                    String id = rs.getString(1);
                    if (id != null && vistos.add(id)) {
                        out.add(new Loja(id, rs.getString(2) == null ? id : rs.getString(2)));
                    }
                });
            } catch (RuntimeException e) {
                // sem a tabela, segue só com o app principal
            }
        }
        return out;
    }

    private static String base(String merchantId) {
        return "/financial/v3.0/merchants/" + merchantId;
    }

    /** Sales aceita no máximo 8 dias por consulta. */
    static final int MAX_DIAS_VENDAS = 7;

    /** Vendas do período, em janelas de até 7 dias e todas as páginas. */
    public List<JsonNode> vendas(String merchantId, LocalDate de, LocalDate ate) {
        List<JsonNode> paginas = new ArrayList<>();
        for (LocalDate ini = de; !ini.isAfter(ate); ini = ini.plusDays(MAX_DIAS_VENDAS)) {
            LocalDate fim = ini.plusDays(MAX_DIAS_VENDAS - 1L);
            if (fim.isAfter(ate)) {
                fim = ate;
            }
            for (int pagina = 1; pagina <= MAX_PAGINAS; pagina++) {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("beginSalesDate", ini);
                q.put("endSalesDate", fim);
                q.put("page", pagina);
                JsonNode r = http.get(base(merchantId) + "/sales", q);
                paginas.add(r);
                if (!LeitorFinanceiro.temMaisVendas(r) || r.path("sales").isEmpty()) {
                    break;
                }
            }
        }
        return paginas;
    }

    /** Eventos financeiros do período, em janelas de até 30 dias e todas as páginas. */
    public List<JsonNode> eventos(String merchantId, LocalDate de, LocalDate ate) {
        List<JsonNode> paginas = new ArrayList<>();
        for (LocalDate ini = de; !ini.isAfter(ate); ini = ini.plusDays(MAX_DIAS_EVENTOS)) {
            LocalDate fim = ini.plusDays(MAX_DIAS_EVENTOS - 1L);
            if (fim.isAfter(ate)) {
                fim = ate;
            }
            for (int pagina = 1; pagina <= MAX_PAGINAS; pagina++) {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("beginDate", ini);
                q.put("endDate", fim);
                q.put("page", pagina);
                JsonNode r = http.get(base(merchantId) + "/financial-events", q);
                paginas.add(r);
                if (!r.path("hasNextPage").asBoolean(false) || r.path("financialEvents").isEmpty()) {
                    break;
                }
            }
        }
        return paginas;
    }

    /** Repasses com pagamento no período. */
    public JsonNode repasses(String merchantId, LocalDate de, LocalDate ate) {
        return http.get(base(merchantId) + "/settlements", Map.of("beginPaymentDate", de, "endPaymentDate", ate));
    }

    /** Antecipações com apuração no período. */
    public JsonNode antecipacoes(String merchantId, LocalDate de, LocalDate ate) {
        return http.get(base(merchantId) + "/anticipations",
                Map.of("beginCalculationDate", de, "endCalculationDate", ate));
    }

    /** Pede o arquivo de conciliação do mês (yyyy-MM); devolve o requestId. */
    public String pedirConciliacao(String merchantId, String competencia) {
        JsonNode r = http.post(base(merchantId) + "/reconciliation/on-demand", Map.of("competence", competencia));
        return r.path("requestId").asText(null);
    }

    /** Situação do pedido de conciliação. */
    public JsonNode situacaoConciliacao(String merchantId, String requestId) {
        return http.get(base(merchantId) + "/reconciliation/on-demand/" + requestId);
    }

    /** Link (temporário) do arquivo de conciliação do mês. */
    public String linkConciliacao(String merchantId, String competencia) {
        JsonNode r = http.get(base(merchantId) + "/reconciliation", Map.of("competence", competencia));
        return r.path("downloadPath").asText(null);
    }
}
