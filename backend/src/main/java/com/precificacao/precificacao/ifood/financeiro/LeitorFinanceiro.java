package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Lê as respostas das APIs do módulo Financial do iFood (sem estado, para testar fácil). */
public final class LeitorFinanceiro {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");

    private LeitorFinanceiro() {
    }

    // ------------------------------------------------------------------ vendas

    public record Venda(String saleId, String shortId, OffsetDateTime criadoEm, LocalDate dia, String status,
                        String canal, String tipoEntrega, BigDecimal itens, BigDecimal taxaEntrega,
                        BigDecimal taxaServico, BigDecimal beneficioIfood, BigDecimal beneficioLoja,
                        BigDecimal beneficioOutros, BigDecimal comissao, BigDecimal taxaPagamento, BigDecimal outros,
                        BigDecimal saldo, String pagamento, String responsavel, LocalDate repassePrevisto,
                        String json, SuperVenda.Classificacao superVenda) {
    }

    public static List<Venda> vendas(JsonNode resp) {
        List<Venda> out = new ArrayList<>();
        for (JsonNode s : resp.path("sales")) {
            OffsetDateTime criado = data(s.path("createdAt"));
            JsonNode g = s.path("saleGrossValue");
            // logo depois do pedido a API Sales ainda não tem os valores (sem saleGrossValue): a venda fica com itens
            // e saldo vazios e é buscada de novo nos dias seguintes, até vir completa
            // e sem forma de pagamento e com saldo zero ainda não tem o fechamento (saldo 0 provisório)
            BigDecimal balanco = numOuNulo(s.path("billingSummary").path("saleBalance"));
            boolean fechada = s.path("payments").path("methods").size() > 0
                    || (balanco != null && balanco.signum() != 0);
            boolean cancelada = s.path("currentStatus").asText("").startsWith("CANCEL");
            boolean completa = g.isObject() && g.has("bag") && (fechada || cancelada);
            BigDecimal ifood = BigDecimal.ZERO, loja = BigDecimal.ZERO, outros = BigDecimal.ZERO;
            for (JsonNode b : s.path("benefits").path("benefits")) {
                for (JsonNode sp : b.path("sponsorships")) {
                    BigDecimal v = num(sp.path("value"));
                    switch (sp.path("name").asText("")) {
                        case "IFOOD" -> ifood = ifood.add(v);
                        case "MERCHANT" -> loja = loja.add(v);
                        default -> outros = outros.add(v);
                    }
                }
            }
            BigDecimal comissao = BigDecimal.ZERO, taxaPag = BigDecimal.ZERO, resto = BigDecimal.ZERO;
            for (JsonNode e : s.path("billingSummary").path("billingEntries")) {
                BigDecimal v = num(e.path("value"));
                String n = e.path("name").asText("");
                if (n.contains("COMMISSION")) {
                    comissao = comissao.add(v);
                } else if (n.equals("PAYMENT_TRANSACTION_FEE")) {
                    taxaPag = taxaPag.add(v);
                } else if (!n.equals("ORDER_PAYMENT") && !n.endsWith("_SUBSIDY") && !n.equals("SERVICE_FEE")
                        && !n.equals("DELIVERY_FEE_IFOOD")) {
                    resto = resto.add(v);
                }
            }
            Set<String> metodos = new LinkedHashSet<>();
            Set<String> resp2 = new LinkedHashSet<>();
            for (JsonNode m : s.path("payments").path("methods")) {
                metodos.add(m.path("method").asText("") + (m.path("type").isMissingNode() ? "" : " (" + m.path("type").asText() + ")"));
                if (m.hasNonNull("liability")) {
                    resp2.add(m.path("liability").asText());
                }
            }
            LocalDate previsto = null;
            for (JsonNode ev : s.path("orderEvents")) {
                for (JsonNode en : ev.path("metadata").path("entries")) {
                    LocalDate d = dia(en.path("expectedPaymentDate"));
                    if (d != null && (previsto == null || d.isAfter(previsto))) {
                        previsto = d;
                    }
                }
            }
            JsonNode dp = s.path("delivery").path("deliveryParameters");
            out.add(new Venda(s.path("id").asText(), texto(s.path("shortId")), criado,
                    criado == null ? null : criado.atZoneSameInstant(SP).toLocalDate(),
                    texto(s.path("currentStatus")), texto(s.path("salesChannel")),
                    texto(dp.path("deliveryProduct")),
                    completa ? num(g.path("bag")) : null, completa ? num(g.path("deliveryFee")) : null,
                    completa ? num(g.path("serviceFee")) : null,
                    ifood, loja, outros, comissao, taxaPag, resto,
                    completa ? balanco : null,
                    String.join(", ", metodos), String.join(", ", resp2), previsto, s.toString(),
                    SuperVenda.classificar(s)));
        }
        return out;
    }

    /** Página atual e total de páginas da API Sales (page começa em 1 na resposta). */
    public static boolean temMaisVendas(JsonNode resp) {
        int pagina = resp.path("page").asInt(1);
        int total = resp.path("pageCount").asInt(1);
        return pagina < total;
    }

    // ----------------------------------------------------------------- eventos

    public record Evento(String chave, String nome, String descricao, String gatilho, String competencia,
                         LocalDate periodoInicio, LocalDate periodoFim, String refTipo, String refId,
                         OffsetDateTime refData, boolean impacto, BigDecimal valor, BigDecimal baseCalculo,
                         LocalDate repassePrevisto, String pagamento, String responsavel, String json) {
    }

    public static List<Evento> eventos(JsonNode resp) {
        List<Evento> out = new ArrayList<>();
        java.util.Map<String, Integer> repetidos = new java.util.HashMap<>();
        for (JsonNode e : resp.path("financialEvents")) {
            String json = e.toString();
            JsonNode p = e.path("period");
            JsonNode r = e.path("reference");
            // a chave é a identidade do lançamento (o que guardamos dele), não o JSON inteiro: o iFood muda outros
            // campos do mesmo lançamento entre uma busca e outra, e a chave pelo JSON o contava de novo
            String id = identidade(e);
            int n = repetidos.merge(id, 1, Integer::sum);
            out.add(new Evento(hash(id + "#" + n), texto(e.path("name")), texto(e.path("description")),
                    texto(e.path("trigger")), texto(e.path("competence")), dia(p.path("beginDate")),
                    dia(p.path("endDate")), texto(r.path("type")), texto(r.path("id")), data(r.path("date")),
                    e.path("hasTransferImpact").asBoolean(false), num(e.path("amount").path("value")),
                    numOuNulo(e.path("billing").path("baseValue")), dia(e.path("settlement").path("expectedDate")),
                    texto(e.path("payment").path("method")), texto(e.path("payment").path("liability")), json));
        }
        return out;
    }

    /**
     * Campos que identificam um lançamento; ficam de fora os que o iFood muda depois (data prevista do repasse, que
     * muda com antecipação, e o impacto no repasse). Repetição legítima vira #2, #3 na mesma resposta.
     */
    static String identidade(JsonNode e) {
        JsonNode p = e.path("period");
        JsonNode r = e.path("reference");
        return String.join("|", e.path("name").asText(""), e.path("description").asText(""), e.path("trigger").asText(""),
                e.path("competence").asText(""), p.path("beginDate").asText(""), p.path("endDate").asText(""),
                r.path("type").asText(""), r.path("id").asText(""), r.path("date").asText(""),
                e.path("amount").path("value").asText(""), e.path("billing").path("baseValue").asText(""),
                e.path("payment").path("method").asText(""), e.path("payment").path("liability").asText(""));
    }

    // ---------------------------------------------------------------- repasses

    public record Repasse(String itemId, LocalDate apuracaoInicio, LocalDate apuracaoFim, String tipo,
                          BigDecimal valor, String status, LocalDate dataPagamento, String transacao, String banco,
                          String origens) {
    }

    /** Só os itens de fechamento de cada período (os de origem vêm dentro de originDetails). */
    public static List<Repasse> repasses(JsonNode resp) {
        List<Repasse> out = new ArrayList<>();
        for (JsonNode st : resp.path("settlements")) {
            LocalDate ini = dia(st.path("startDateCalculation"));
            LocalDate fim = dia(st.path("endDateCalculation"));
            Set<String> origens = new LinkedHashSet<>();
            for (JsonNode c : st.path("closingItems")) {
                for (JsonNode o : c.path("originDetails")) {
                    origens.add(o.path("id").asText());
                }
            }
            for (JsonNode c : st.path("closingItems")) {
                String id = c.path("id").asText();
                if (origens.contains(id)) {
                    continue; // já aparece dentro do item principal
                }
                out.add(new Repasse(id, ini, fim, texto(c.path("type")), num(c.path("amount")), texto(c.path("status")),
                        dia(c.path("paymentDate")), texto(c.path("transactionId")),
                        c.path("accountDetails").isMissingNode() ? null : c.path("accountDetails").toString(),
                        c.path("originDetails").isMissingNode() ? null : c.path("originDetails").toString()));
            }
        }
        return out;
    }

    // ------------------------------------------------------------- antecipação

    public record Antecipacao(String chave, LocalDate apuracaoInicio, LocalDate apuracaoFim, String tipo,
                              String status, BigDecimal valorOriginal, BigDecimal valorAntecipado,
                              BigDecimal taxaValor, BigDecimal taxaPercentual, LocalDate dataOriginal,
                              LocalDate dataAntecipada, String json) {
    }

    public static List<Antecipacao> antecipacoes(JsonNode resp) {
        List<Antecipacao> out = new ArrayList<>();
        for (JsonNode st : resp.path("settlements")) {
            LocalDate ini = dia(primeiro(st, "beginCalculationDate", "startDateCalculation"));
            LocalDate fim = dia(primeiro(st, "endCalculationDate", "endDateCalculation"));
            JsonNode itens = st.has("closingItems") ? st.path("closingItems") : st.path("anticipations");
            if (!itens.isArray() || itens.isEmpty()) {
                itens = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(st);
            }
            for (JsonNode a : itens) {
                BigDecimal original = numOuNulo(primeiro(a, "originalPaymentAmount", "originalAmount"));
                BigDecimal antecipado = numOuNulo(primeiro(a, "anticipatedPaymentAmount", "anticipatedAmount", "amount"));
                BigDecimal taxa = numOuNulo(primeiro(a, "feeAmount", "fee"));
                if (taxa == null && original != null && antecipado != null) {
                    taxa = original.subtract(antecipado);
                }
                BigDecimal pct = numOuNulo(primeiro(a, "feePercentage"));
                if (pct == null && taxa != null && original != null && original.signum() != 0) {
                    pct = taxa.multiply(BigDecimal.valueOf(100)).divide(original, 4, RoundingMode.HALF_UP);
                }
                String json = a.toString();
                out.add(new Antecipacao(hash(json), ini, fim, texto(primeiro(a, "type")), texto(primeiro(a, "status")),
                        original, antecipado, taxa, pct, dia(primeiro(a, "originalPaymentDate")),
                        dia(primeiro(a, "anticipatedPaymentDate", "paymentDate")), json));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------- apoio

    private static JsonNode primeiro(JsonNode n, String... campos) {
        for (String c : campos) {
            if (n.hasNonNull(c)) {
                return n.get(c);
            }
        }
        return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
    }

    static BigDecimal num(JsonNode n) {
        BigDecimal v = numOuNulo(n);
        return v == null ? BigDecimal.ZERO : v;
    }

    static BigDecimal numOuNulo(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(n.asText().trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String texto(JsonNode n) {
        return n == null || n.isMissingNode() || n.isNull() || n.asText().isBlank() ? null : n.asText();
    }

    static LocalDate dia(JsonNode n) {
        String t = texto(n);
        if (t == null) {
            return null;
        }
        try {
            return LocalDate.parse(t.length() > 10 ? t.substring(0, 10) : t);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static OffsetDateTime data(JsonNode n) {
        String t = texto(n);
        if (t == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(t);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 64);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
