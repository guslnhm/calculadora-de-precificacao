package com.precificacao.precificacao.painel.rqs;

import java.math.BigDecimal;
import java.util.List;

/**
 * Regras do RQS da 99Food (99 Admin › Pontuação de qualidade, dezembro/2026). Nota de 0 a 10 = soma de 5 métricas
 * de 0 a 2 pontos. Vale a nota do último dia do mês; as vantagens saem no dia 1º.
 *
 * Faixas: 7 ou mais = cupom de anúncio (R$ 200 na 1ª vez, depois R$ 100) e participação nos dias de promoção da 99
 * ("Burger Day" etc.; informação do time da 99: abaixo de 7 a loja fica de fora). 9 ou mais = cupom de R$ 300 e o
 * selo Joia/Diamante, com o benefício de 5 a 10 para o cliente que avalia, pago pela 99 (informação do time da 99);
 * a Joia ainda exige todas as métricas com 1,5 ou mais e 60 pedidos finalizados em 30 dias.
 */
public final class RqsRegras {

    private RqsRegras() {
    }

    public static final BigDecimal PROMOCOES = new BigDecimal("7");
    public static final BigDecimal JOIA = new BigDecimal("9");
    public static final BigDecimal JOIA_METRICA = new BigDecimal("1.5");
    public static final int JOIA_PEDIDOS = 60;

    /** Uma faixa: a partir de `min` (inclusive) vale `pontos`. Para métricas "menor é melhor", `min` é o teto. */
    public record Faixa(BigDecimal pontos, BigDecimal limite) {
    }

    /**
     * Uma métrica: id, nome, unidade, janela, se maior é melhor e as faixas (da pior para a melhor).
     * Maior é melhor: faixa vale se valor >= limite. Menor é melhor: faixa vale se valor < limite.
     */
    public record Metrica(String id, String nome, String unidade, String janela, boolean maiorMelhor, List<Faixa> faixas) {

        public BigDecimal pontos(BigDecimal valor) {
            if (valor == null) {
                return null;
            }
            BigDecimal p = BigDecimal.ZERO;
            for (Faixa f : faixas) {
                boolean passa = maiorMelhor ? valor.compareTo(f.limite()) >= 0 : valor.compareTo(f.limite()) < 0;
                if (passa) {
                    p = f.pontos();
                }
            }
            return p;
        }

        /** A próxima faixa acima dos pontos atuais (null se já está no máximo). */
        public Faixa proxima(BigDecimal pontosAtuais) {
            for (Faixa f : faixas) {
                if (pontosAtuais == null || f.pontos().compareTo(pontosAtuais) > 0) {
                    return f;
                }
            }
            return null;
        }
    }

    static Faixa f(String pontos, String limite) {
        return new Faixa(new BigDecimal(pontos), new BigDecimal(limite));
    }

    public static final Metrica ONLINE = new Metrica("online", "Disponibilidade online", "%", "30 dias", true,
            List.of(f("0.5", "70"), f("1", "80"), f("1.5", "90"), f("2", "97")));
    public static final Metrica FOTOS = new Metrica("fotos", "Fotos no cardápio", "%", "ontem", true,
            List.of(f("0.5", "70"), f("1", "90"), f("1.5", "95"), f("2", "99")));
    public static final Metrica CANCELAMENTOS = new Metrica("cancelamentos", "Cancelamentos da loja", "%", "30 dias", false,
            List.of(f("0.5", "10"), f("1", "5"), f("1.5", "2"), f("2", "1")));
    public static final Metrica ITENS = new Metrica("itens", "Itens ausentes ou incorretos", "%", "30 dias", false,
            List.of(f("0.5", "10"), f("1", "5"), f("1.5", "2"), f("2", "1")));
    public static final Metrica AVALIACAO = new Metrica("avaliacao", "Avaliação da loja", "", "ontem", true,
            List.of(f("0.5", "3.0"), f("1", "4.0"), f("1.5", "4.5"), f("2", "4.7")));

    public static final List<Metrica> METRICAS = List.of(ONLINE, FOTOS, CANCELAMENTOS, ITENS, AVALIACAO);

    /** Faixa da nota: JOIA (9+), BOA (7 a 8,9) ou ABAIXO (menos de 7). */
    public static String faixa(BigDecimal nota) {
        if (nota == null) {
            return null;
        }
        return nota.compareTo(JOIA) >= 0 ? "JOIA" : nota.compareTo(PROMOCOES) >= 0 ? "BOA" : "ABAIXO";
    }

    public static int ordemFaixa(String faixa) {
        return faixa == null ? -1 : switch (faixa) {
            case "JOIA" -> 2;
            case "BOA" -> 1;
            default -> 0;
        };
    }
}
