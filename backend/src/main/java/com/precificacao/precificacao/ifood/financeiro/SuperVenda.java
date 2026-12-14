package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Se uma venda conta para o Super do iFood, lida dos eventos da venda (API Sales). Regra calibrada contra a página do
 * Super no Portal do Parceiro em 7 lojas (out-dez/2026): 87 cancelamentos no Portal, 89 pela regra, nenhum faltando.
 *
 * Cancelamento que conta: o iFood não ressarciu a loja (NO_REFUND_MERCHANT) ou debitou dela um reembolso parcial.
 * - Antes da entrega: pedido cancelado inteiro com motivo da loja ou do iFood (5xx, 6xx, 8xx, 9xx e 410), menos
 *   504, 506, 507, 523, 817 e 860.
 * - Depois da entrega, sem disputa: conta (menos pacote violado, 417).
 * - Depois da entrega, com disputa: só itens errados/faltando (412, 419) e só quando o acordo com o cliente não fechou
 *   (depois do acordo veio um cancelamento à parte, um minuto ou mais depois). Se o cliente aceitou o acordo, não conta.
 *
 * Chamado (pós-entrega): disputa depois da entrega que terminou em reembolso pago pela loja sem acordo, qualquer motivo.
 * A API não traz o tipo da reclamação, então isto é um TETO: pega todos os chamados do Portal e mais alguns.
 */
public final class SuperVenda {

    /** Sobe quando a regra muda: vendas classificadas com versão menor são refeitas. */
    public static final int VERSAO = 1;

    private static final Set<String> FORA_ANTES = Set.of("504", "506", "507", "523", "817", "860");
    private static final Set<String> ERRO_DO_PEDIDO = Set.of("412", "419");
    private static final long UM_MINUTO = 60_000L;

    public record Classificacao(boolean cancelamento, boolean chamado, String codigo, boolean entregue,
                                BigDecimal valor) {
        public static final Classificacao NADA = new Classificacao(false, false, null, false, null);

        public boolean conta() {
            return cancelamento || chamado;
        }
    }

    private SuperVenda() {
    }

    public static Classificacao classificar(JsonNode venda) {
        if (venda == null) {
            return Classificacao.NADA;
        }
        boolean cancelada = "CANCELLED".equalsIgnoreCase(venda.path("currentStatus").asText(""));
        boolean naoRessarciu = false, debitou = false, entregue = false;
        String codigo = null;
        BigDecimal valor = null;
        int disputas = 0;
        List<long[]> acordoOuCancel = new ArrayList<>(); // [tipo (0 acordo, 1 cancelamento), instante]
        for (JsonNode e : venda.path("orderEvents")) {
            String fc = e.path("fullCode").asText("");
            switch (fc) {
                case "DELIVERY_DROP_CODE_VALIDATION_SUCCESS", "CONCLUDED" -> entregue = true;
                case "HANDSHAKE_DISPUTE" -> disputas++;
                case "HANDSHAKE_SETTLEMENT" -> acordoOuCancel.add(new long[]{0, instante(e)});
                case "CANCEL" -> acordoOuCancel.add(new long[]{1, instante(e)});
                case "REFUND" -> {
                    JsonNode md = e.path("metadata");
                    String cat = md.path("payout").path("category").asText(md.path("refund").path("category").asText(""));
                    if ("NO_REFUND_MERCHANT".equals(cat)) {
                        naoRessarciu = true;
                    }
                    if ("DEBIT".equals(md.path("payout").path("type").asText(""))) {
                        debitou = true;
                        valor = numero(md.path("payout").path("amount"));
                    }
                    String c = md.path("cancelCode").asText("").strip();
                    if (codigo == null && !c.isEmpty() && !"null".equals(c)) {
                        codigo = c;
                    }
                    if (valor == null && md.path("refund").has("amount")) {
                        BigDecimal v = numero(md.path("refund").path("amount"));
                        if (v != null && v.signum() > 0) {
                            valor = v;
                        }
                    }
                }
                default -> {
                }
            }
        }
        if (!naoRessarciu && !debitou) {
            return Classificacao.NADA;
        }
        String cod = codigo == null ? "" : codigo;
        boolean cancelamento;
        boolean chamado = false;
        if (!entregue) {
            cancelamento = cancelada && contaAntesDaEntrega(cod);
        } else if (disputas == 0) {
            cancelamento = !"417".equals(cod);
        } else {
            boolean semAcordo = semAcordo(acordoOuCancel);
            cancelamento = semAcordo && ERRO_DO_PEDIDO.contains(cod);
            chamado = semAcordo;
        }
        if (!cancelamento && !chamado) {
            return Classificacao.NADA;
        }
        return new Classificacao(cancelamento, chamado, codigo, entregue, valor);
    }

    static boolean contaAntesDaEntrega(String codigo) {
        if (codigo.isEmpty() || FORA_ANTES.contains(codigo)) {
            return false;
        }
        return "410".equals(codigo) || "5689".indexOf(codigo.charAt(0)) >= 0;
    }

    /** O último passo da negociação foi um cancelamento pedido à parte, um minuto ou mais depois do último acordo. */
    static boolean semAcordo(List<long[]> passos) {
        passos.sort((a, b) -> Long.compare(a[1], b[1]));
        if (passos.isEmpty()) {
            return false;
        }
        long[] ultimo = passos.get(passos.size() - 1);
        if (ultimo[0] != 1) {
            return false;
        }
        Long acordo = null;
        for (long[] p : passos) {
            if (p[0] == 0 && p[1] <= ultimo[1]) {
                acordo = p[1];
            }
        }
        return acordo == null || ultimo[1] - acordo >= UM_MINUTO;
    }

    private static long instante(JsonNode e) {
        try {
            return OffsetDateTime.parse(e.path("createdAt").asText()).toInstant().toEpochMilli();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    private static BigDecimal numero(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(n.asText());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
