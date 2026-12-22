package com.precificacao.precificacao.painel.rqs;

import java.math.BigDecimal;
import java.util.List;

/**
 * Regras do RQS da 99Food (99 Admin › Pontuação de qualidade, dezembro/2026). Nota de 0 a 10 = soma de 5 métricas
 * de 0 a 2 pontos. Vale a nota do último dia do mês; as vantagens saem no dia 1º.
 *
 * Faixas: 7 ou mais = cupom de anúncio (R$ 200 na 1ª vez, depois R$ 100) e participação nos dias de promoção da 99
 * ("Burger Day" etc.; informação do time da 99: abaixo de 7 a loja fica de fora). 9 ou mais = cupom de R$ 300.
 * O selo Joia/Diamante (o cliente que avalia ganha de 5 a 10, pago pela 99; informação do time da 99) exige os três
 * requisitos de "99 Joias" no 99 Admin: nota 9 ou mais, cada métrica com 1,5 ou mais e 60 pedidos finalizados em
 * 30 dias. Nota 9+ sem os outros dois requisitos ganha o cupom de R$ 300, mas não o selo.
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

    /** A faixa que vale 1,5 ponto na métrica (o mínimo de cada métrica para a Joia). */
    public static Faixa faixaJoia(Metrica m) {
        return m.faixas().stream().filter(f -> f.pontos().compareTo(JOIA_METRICA) == 0).findFirst().orElseThrow();
    }

    /** Faixa só pela nota (fechamento do mês, que a 99 mostra sem as métricas): NOVE (9+), BOA (7 a 8,9) ou ABAIXO. */
    public static String faixa(BigDecimal nota) {
        if (nota == null) {
            return null;
        }
        return nota.compareTo(JOIA) >= 0 ? "NOVE" : nota.compareTo(PROMOCOES) >= 0 ? "BOA" : "ABAIXO";
    }

    /**
     * Faixa da leitura, como o 99 Admin mostra em "99 Joias": JOIA só com os três requisitos (nota 9 ou mais, cada
     * métrica com 1,5 ou mais e 60 pedidos finalizados em 30 dias); com nota 9+ e algum requisito faltando, NOVE
     * (cupom de R$ 300, sem o selo); BOA (7 a 8,9); ABAIXO (menos de 7). Métrica ou pedidos não lançados: sem Joia.
     */
    public static String faixa(BigDecimal nota, List<BigDecimal> pontos, Integer pedidos30d) {
        String f = faixa(nota);
        if (!"NOVE".equals(f)) {
            return f;
        }
        return todasNaJoia(pontos) && pedidos30d != null && pedidos30d >= JOIA_PEDIDOS ? "JOIA" : "NOVE";
    }

    public static boolean todasNaJoia(List<BigDecimal> pontos) {
        return pontos != null && pontos.size() == METRICAS.size()
                && pontos.stream().allMatch(p -> p != null && p.compareTo(JOIA_METRICA) >= 0);
    }

    public static int ordemFaixa(String faixa) {
        return faixa == null ? -1 : switch (faixa) {
            case "JOIA" -> 3;
            case "NOVE" -> 2;
            case "BOA" -> 1;
            default -> 0;
        };
    }
}
