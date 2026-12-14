package com.precificacao.precificacao.painel.selosuper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Regras do Super do iFood (programa de reconhecimento; o selo é o nível 5).
 *
 * Como a página do Super no Portal do Parceiro mostra (dez/2026): para entrar no programa, 180 pedidos e 40 avaliações
 * nos últimos 3 meses; depois, 3 indicadores com 5 níveis cada, e o nível da loja é o pior dos 3:
 *
 *   nível   avaliações   cancelamentos   chamados
 *   5 Super  ≥ 4,7        até 1%          até 2,5%
 *   4        4,6          até 3%          até 3%
 *   3        4,3 a 4,5    até 6%          até 4,5%
 *   2        3,9 a 4,2    até 9%          até 10%
 *   1        < 3,9        acima de 9%     acima de 10%
 *
 * A avaliação oficial é todo dia 10, com os 3 meses fechados; entre uma e outra o Portal mostra a previsão com os 3
 * meses que incluem o atual (do dia 1 do mês retrasado até a última atualização), sobre todos os pedidos.
 *
 * Faróis: VERDE cumpre com folga, AMARELO cumpre por pouco (ou está logo abaixo do mínimo de volume),
 * VERMELHO não cumpre, SEM_DADO quando não há fonte.
 */
public final class SeloSuperRegras {

    public static final int DIA_ATUALIZACAO = 10;
    public static final int DIAS_JANELA = 90;

    public static final int MIN_PEDIDOS = 180;
    public static final int MIN_AVALIACOES = 40;
    public static final BigDecimal MIN_NOTA = new BigDecimal("4.7");
    public static final BigDecimal MAX_CANCELAMENTO = new BigDecimal("0.01");
    public static final BigDecimal MAX_ERROS = new BigDecimal("0.025");

    public enum Farol { VERDE, AMARELO, VERMELHO, SEM_DADO }

    private SeloSuperRegras() {
    }

    /** Próxima atualização do iFood: dia 10 deste mês (se ainda não passou; no próprio dia 10, é hoje) ou do próximo. */
    public static LocalDate proximaAtualizacao(LocalDate hoje) {
        LocalDate deste = hoje.withDayOfMonth(DIA_ATUALIZACAO);
        return hoje.isAfter(deste) ? deste.plusMonths(1) : deste;
    }

    /** Atualização que vale hoje: o último dia 10 até hoje. */
    public static LocalDate competenciaVigente(LocalDate hoje) {
        LocalDate deste = hoje.withDayOfMonth(DIA_ATUALIZACAO);
        return hoje.isBefore(deste) ? deste.minusMonths(1) : deste;
    }

    /** Início da janela que o Portal mostra: dia 1 do mês retrasado (em 14/12, 01/10). */
    public static LocalDate inicioJanela(LocalDate hoje) {
        return hoje.withDayOfMonth(1).minusMonths(2);
    }

    /** Requisito de volume para entrar no programa: mesmo farol do mínimo. */
    public static Farol requisito(Integer valor, int minimo) {
        return minimo(valor, minimo);
    }

    /** Nível (1 a 5) pela nota, arredondada como o Portal mostra (uma casa). */
    public static Integer nivelNota(BigDecimal nota) {
        if (nota == null) {
            return null;
        }
        BigDecimal n = nota.setScale(1, RoundingMode.HALF_UP);
        if (n.compareTo(MIN_NOTA) >= 0) {
            return 5;
        }
        if (n.compareTo(new BigDecimal("4.6")) >= 0) {
            return 4;
        }
        if (n.compareTo(new BigDecimal("4.3")) >= 0) {
            return 3;
        }
        return n.compareTo(new BigDecimal("3.9")) >= 0 ? 2 : 1;
    }

    public static Integer nivelCancelamento(BigDecimal taxa) {
        return nivelPorFaixas(taxa, "0.01", "0.03", "0.06", "0.09");
    }

    public static Integer nivelChamados(BigDecimal taxa) {
        return nivelPorFaixas(taxa, "0.025", "0.03", "0.045", "0.10");
    }

    private static Integer nivelPorFaixas(BigDecimal taxa, String... limites) {
        if (taxa == null) {
            return null;
        }
        for (int i = 0; i < limites.length; i++) {
            if (taxa.compareTo(new BigDecimal(limites[i])) <= 0) {
                return 5 - i;
            }
        }
        return 1;
    }

    /** Nome de um código de cancelamento que o Analytics ainda não trouxe. */
    public static String motivoCodigo(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            return "sem código";
        }
        return switch (codigo) {
            case "419" -> "Item errado ou faltando (reembolso parcial)";
            case "412" -> "O pedido veio com itens errados";
            case "414" -> "Pedido impróprio para consumo";
            case "417" -> "O pedido veio revirado/violado";
            case "902" -> "O pedido não foi confirmado pela loja";
            case "605" -> "A loja está fechada";
            default -> "código " + codigo;
        };
    }

    /** Mínimo de volume (pedidos, avaliações): amarelo até 10% acima do mínimo, vermelho abaixo dele. */
    public static Farol minimo(Integer valor, int minimo) {
        if (valor == null) {
            return Farol.SEM_DADO;
        }
        if (valor < minimo) {
            return Farol.VERMELHO;
        }
        return valor < minimo + (minimo + 9) / 10 ? Farol.AMARELO : Farol.VERDE;
    }

    /** Nota média: vermelho abaixo de 4,7; amarelo de 4,7 a 4,79. */
    public static Farol nota(BigDecimal nota) {
        if (nota == null) {
            return Farol.SEM_DADO;
        }
        if (nota.compareTo(MIN_NOTA) < 0) {
            return Farol.VERMELHO;
        }
        return nota.compareTo(MIN_NOTA.add(new BigDecimal("0.1"))) < 0 ? Farol.AMARELO : Farol.VERDE;
    }

    /** Taxa máxima (cancelamento, erros): vermelho acima do limite, amarelo nos últimos 20% antes dele. */
    public static Farol maximo(BigDecimal taxa, BigDecimal limite) {
        if (taxa == null) {
            return Farol.SEM_DADO;
        }
        if (taxa.compareTo(limite) > 0) {
            return Farol.VERMELHO;
        }
        return taxa.compareTo(limite.multiply(new BigDecimal("0.8"))) > 0 ? Farol.AMARELO : Farol.VERDE;
    }

    /** O pior farol entre os critérios com dado (SEM_DADO não conta). */
    public static Farol pior(List<Farol> farois) {
        Farol out = Farol.SEM_DADO;
        for (Farol f : farois) {
            if (f == Farol.VERMELHO) {
                return f;
            }
            if (f == Farol.AMARELO || (f == Farol.VERDE && out == Farol.SEM_DADO)) {
                out = f;
            }
        }
        return out;
    }

    public static BigDecimal taxa(int parte, int total) {
        return total <= 0 ? null : BigDecimal.valueOf(parte).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }

    /**
     * Cancelamento que conta para o Super: os evitáveis pela loja, sem suspeita de fraude. O iFood não publica a
     * lista exata; pelo relatório de pedidos, conta:
     * - origem LOJA/MERCHANT (a loja cancelou), menos golpe/trote e "cliente cancelou pelo restaurante";
     * - iFood cancelou porque a loja não confirmou o pedido;
     * - logística cancelou porque a loja estava fechada;
     * - cliente cancelou por erro ou qualidade do pedido (itens errados, impróprio, atraso com alerta para a loja).
     */
    public static boolean canceladoPelaLoja(String origem, String motivo) {
        String o = normal(origem);
        String m = normal(motivo);
        if (m.contains("golpe") || m.contains("trote") || m.contains("fraude")) {
            return false;
        }
        if (o.equals("loja") || o.equals("merchant")) {
            return !m.contains("cliente cancelou o pedido pelo restaurante");
        }
        if (o.equals("ifood")) {
            return m.contains("nao foi confirmado pela loja");
        }
        if (o.equals("logistics")) {
            return m.contains("loja esta fechada");
        }
        if (o.equals("cliente")) {
            return m.contains("itens errados") || m.contains("errado ou incompleto") || m.contains("improprio para consumo")
                    || m.contains("alerta para loja") || m.contains("caracteristica de qualidade");
        }
        return false;
    }

    /**
     * A mesma regra, com os dados do Analytics do iFood (origem CUSTOMER/MERCHANT/LOGISTICS/SYSTEM e código do
     * motivo). Conferida contra o relatório de pedidos de 11/09 a 03/12/2026: mesma contagem na maioria das lojas.
     */
    public static boolean canceladoPelaLojaApi(String origem, String codigo, String motivo) {
        String o = origem == null ? "" : origem.toUpperCase(java.util.Locale.ROOT);
        String c = codigo == null ? "" : codigo.strip();
        String m = normal(motivo);
        if (m.contains("golpe") || m.contains("trote") || m.contains("fraude")) {
            return false;
        }
        return switch (o) {
            // a loja cancelou; menos golpe/trote (507) e os pedidos a pedido do cliente (817, 860)
            case "MERCHANT" -> !java.util.Set.of("507", "817", "860").contains(c)
                    && !m.contains("cliente cancelou o pedido pelo");
            // o iFood cancelou porque a loja não confirmou
            case "SYSTEM" -> "902".equals(c) || m.contains("nao foi confirmado pela loja");
            // a logística cancelou porque a loja estava fechada
            case "LOGISTICS" -> "605".equals(c) || m.contains("loja esta fechada");
            // o cliente cancelou por erro ou qualidade do pedido
            case "CUSTOMER" -> java.util.Set.of("402", "412", "414", "416", "435").contains(c)
                    || canceladoPelaLoja("cliente", motivo);
            default -> false;
        };
    }

    /** Nome da origem do Analytics para a tela. */
    public static String origemLegivel(String origem) {
        return switch (origem == null ? "" : origem.toUpperCase(java.util.Locale.ROOT)) {
            case "MERCHANT" -> "Loja";
            case "CUSTOMER" -> "Cliente";
            case "LOGISTICS" -> "Entrega";
            case "SYSTEM" -> "iFood";
            default -> origem;
        };
    }

    static String normal(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).strip();
    }
}
