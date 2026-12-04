package com.precificacao.precificacao.painel;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Números do módulo Financeiro do iFood por loja e período, para o painel (repasse e valor bruto automáticos)
 * e para a seção de custos fixos × variáveis.
 */
public interface FonteFinanceiro {

    /**
     * vendas = itens vendidos (o que o cliente pagou + promoções, sem taxa de entrega e de serviço que ficam com o iFood);
     * liquido = soma dos lançamentos com impacto no repasse; recebidoLoja = pagamentos que a loja recebeu direto.
     */
    record Resumo(BigDecimal vendas, BigDecimal liquido, BigDecimal recebidoLoja) {
        public BigDecimal repasse() {
            return liquido.add(recebidoLoja);
        }
    }

    /** Lançamentos agrupados: nome, descrição, impacto no repasse e soma. */
    record Grupo(String nome, String descricao, boolean impacto, BigDecimal valor) {
    }

    /** Resumo de cada loja (merchant) que tem lançamentos no período; lojas sem lançamento ficam de fora. */
    Map<String, Resumo> resumo(Collection<String> merchants, LocalDate de, LocalDate ate);

    /** Lançamentos agrupados das lojas no período. */
    List<Grupo> grupos(Collection<String> merchants, LocalDate de, LocalDate ate);
}
