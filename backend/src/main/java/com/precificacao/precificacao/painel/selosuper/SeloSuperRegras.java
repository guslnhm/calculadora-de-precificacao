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
 * Critérios publicados pelo iFood para o nível 5, olhando os últimos 3 meses:
 * pelo menos 180 pedidos concluídos e 40 avaliações, nota média ≥ 4,7, cancelamentos evitáveis pela loja ≤ 1%
 * e chamados por erro no pedido ≤ 2,5%. O status muda todo dia 10. Os números podem mudar: a página do Super
 * no Portal do Parceiro é a referência.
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

    static String normal(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).strip();
    }
}
