package com.precificacao.precificacao.painel;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Números da 99 (API) já ligados às lojas do painel. Implementada no módulo da 99. */
public interface Fonte99 {

    /** Um dia de uma loja do painel na 99 (soma das lojas da 99 ligadas a ela). Valores em reais. */
    record Dia99(String chave, LocalDate dia, int pedidos, int cancelados, BigDecimal itens, BigDecimal liquido,
                 BigDecimal recebido) {
    }

    List<Dia99> dias(LocalDate de, LocalDate ate);

    /** chave -> primeiro dia coberto pela API (antes disso, vale o BI). */
    Map<String, LocalDate> coberturaDesde();

    /** chave -> nome, para lojas que só existem na 99 (chave "99:<shop_id>"). */
    Map<String, String> lojasSo99();
}
