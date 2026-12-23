package com.precificacao.precificacao.cardapio;

import com.precificacao.precificacao.cardapio.CardapioRepository.Pausa;
import com.precificacao.precificacao.monitor.Mensagens;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Mensagens do monitor de itens: um bloco por loja, separados por uma linha em branco. Ex.:
 * <pre>
 * ⚠️ *Burger Moema*
 * ⏸️ *2 itens pausados* desde 17:00:
 * • X-Bacon
 * • Coca 350ml (complemento)
 *
 * ✅ *Pizzaria Central*
 * ▶️ *Item voltou:* Calabresa (ficou 45 min pausado)
 * </pre>
 */
public final class MensagensItens {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    static final Map<String, String> CONTEXTOS = Map.of("DEFAULT", "Delivery", "INDOOR", "Salão",
            "WHITELABEL", "Cardápio digital");

    private MensagensItens() {
    }

    /** Pausa que voltou, com o fim já preenchido. */
    public record Retorno(Pausa pausa, OffsetDateTime fim) {
    }

    /** O que mudou numa loja num ciclo. */
    public record Mudancas(String merchantId, String loja, List<Pausa> pausados, List<Retorno> voltaram,
                           List<Obrigatorio> obrigatorios) {
        public Mudancas(String merchantId, String loja, List<Pausa> pausados, List<Retorno> voltaram) {
            this(merchantId, loja, pausados, voltaram, List.of());
        }

        public boolean vazia() {
            return pausados.isEmpty() && voltaram.isEmpty();
        }
    }

    /** Complemento obrigatório pausado e os itens em que ele é obrigatório. */
    public record Obrigatorio(Pausa pausa, List<CardapioModelos.UsoObrigatorio> usos) {
    }

    /**
     * Aviso na hora quando um complemento obrigatório pausado deixa itens sem poder ser pedidos. Ex.:
     * <pre>
     * 🚨 *Burger Moema*
     * ⛔ *Item indisponível por falta de complemento obrigatório:*
     * • Combo X-Bacon
     * Complemento pausado: Coca 350ml (grupo "Escolha a bebida" ficou sem opção). O cliente não consegue pedir o item
     * até o complemento voltar.
     * </pre>
     */
    public static String mensagemObrigatorios(List<Mudancas> lojas) {
        List<String> blocos = new ArrayList<>();
        for (Mudancas m : lojas) {
            if (m.obrigatorios() == null || m.obrigatorios().isEmpty()) {
                continue;
            }
            List<String> l = new ArrayList<>();
            l.add("🚨 *" + m.loja() + "*");
            for (Obrigatorio o : m.obrigatorios()) {
                List<String> itens = new ArrayList<>(new LinkedHashSet<>(o.usos().stream()
                        .map(CardapioModelos.UsoObrigatorio::item).toList()));
                List<String> gruposNomes = new ArrayList<>(new LinkedHashSet<>(o.usos().stream()
                        .map(u -> "\"" + u.grupo() + "\"").toList()));
                l.add("⛔ *" + (itens.size() == 1 ? "Item indisponível" : itens.size() + " itens indisponíveis")
                        + " por falta de complemento obrigatório:*");
                int max = 15;
                itens.stream().limit(max).forEach(i -> l.add("• " + i));
                if (itens.size() > max) {
                    l.add("• e mais " + (itens.size() - max));
                }
                l.add("Complemento pausado: " + o.pausa().nome() + contexto(o.pausa().contexto()) + " (grupo "
                        + juntar(gruposNomes) + " ficou sem opção). O cliente não consegue pedir "
                        + (itens.size() == 1 ? "o item" : "esses itens") + " até o complemento voltar.");
            }
            blocos.add(String.join("\n", l));
        }
        return String.join(Mensagens.SEPARADOR, blocos);
    }

    /** Item do top 5 de vendas que foi pausado. */
    public record Campeao(String loja, Pausa pausa, ItensTop.Item top) {
    }

    private static final java.text.NumberFormat REAIS = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("pt-BR"));

    /**
     * Alerta sério quando um dos 5 itens mais vendidos da loja é pausado. Ex.:
     * <pre>
     * 🚨 *Burger Moema*
     * ⛔ *ITEM CAMPEÃO PAUSADO:* X-Bacon Duplo
     * (1º mais vendido, cerca de R$ 1.302 por dia · 18% das vendas no iFood)
     * Enquanto estiver pausado, essa venda não acontece. Confira com a loja agora.
     * </pre>
     */
    public static String mensagemCampeoes(List<Campeao> campeoes) {
        Map<String, List<Campeao>> porLoja = new java.util.LinkedHashMap<>();
        campeoes.forEach(c -> porLoja.computeIfAbsent(c.loja(), k -> new ArrayList<>()).add(c));
        List<String> blocos = new ArrayList<>();
        porLoja.forEach((loja, lista) -> {
            List<String> l = new ArrayList<>();
            l.add("🚨 *" + loja + "*");
            lista.sort(java.util.Comparator.comparingInt(c -> c.top().posicao()));
            if (lista.size() == 1) {
                Campeao c = lista.get(0);
                l.add("⛔ *ITEM CAMPEÃO PAUSADO:* " + c.pausa().nome() + contexto(c.pausa().contexto()));
                l.add("(" + resumoTop(c.top()) + ")");
            } else {
                l.add("⛔ *" + lista.size() + " ITENS CAMPEÕES PAUSADOS:*");
                lista.forEach(c -> l.add("• " + c.pausa().nome() + contexto(c.pausa().contexto()) + " (" + resumoTop(c.top()) + ")"));
            }
            l.add(lista.size() == 1 ? "Enquanto estiver pausado, essa venda não acontece. Confira com a loja agora."
                    : "Enquanto estiverem pausados, essas vendas não acontecem. Confira com a loja agora.");
            blocos.add(String.join("\n", l));
        });
        return String.join(Mensagens.SEPARADOR, blocos);
    }

    /** "1º mais vendido, cerca de R$ 1.302 por dia · 18% das vendas no iFood". */
    static String resumoTop(ItensTop.Item t) {
        StringBuilder sb = new StringBuilder(t.posicao() + "º mais vendido");
        if (t.valorDia() != null && t.valorDia().signum() > 0) {
            sb.append(", cerca de R$ ").append(REAIS.format(t.valorDia().setScale(0, java.math.RoundingMode.HALF_UP))).append(" por dia");
        }
        if (t.participacao() != null && t.participacao().signum() > 0) {
            int pct = t.participacao().multiply(java.math.BigDecimal.valueOf(100)).setScale(0, java.math.RoundingMode.HALF_UP).intValue();
            sb.append(" · ").append(Math.max(pct, 1)).append("% das vendas no iFood");
        }
        return sb.toString();
    }

    private static String juntar(List<String> nomes) {
        int max = 8;
        String s = String.join(", ", nomes.subList(0, Math.min(max, nomes.size())));
        return nomes.size() > max ? s + " e mais " + (nomes.size() - max) : s;
    }

    public static String mensagem(List<Mudancas> lojas, boolean incluirRetornos, ZoneId zona, OffsetDateTime agora) {
        List<String> blocos = new ArrayList<>();
        for (Mudancas m : lojas) {
            boolean temPausa = !m.pausados().isEmpty();
            boolean temVolta = incluirRetornos && !m.voltaram().isEmpty();
            if (!temPausa && !temVolta) {
                continue;
            }
            List<String> l = new ArrayList<>();
            l.add((temPausa ? "⚠️ *" : "✅ *") + m.loja() + "*");
            if (temPausa) {
                boolean soCategorias = m.pausados().stream().allMatch(p -> "CATEGORIA".equals(p.problema()));
                List<String> nomes = m.pausados().stream()
                        .map(p -> (soCategorias ? p.categoria() : nomeCurto(p)) + contexto(p.contexto())).toList();
                OffsetDateTime inicio = m.pausados().stream().map(Pausa::inicio).min(OffsetDateTime::compareTo).orElse(agora);
                String desde = Duration.between(inicio, agora).toMinutes() > 15
                        ? " desde " + inicio.atZoneSameInstant(zona).format(HH_MM) : "";
                lista(l, "⏸️ ", nomes, soCategorias ? "Categoria pausada" : "Item pausado",
                        soCategorias ? "categorias pausadas" : "itens pausados", desde);
            }
            if (temVolta) {
                boolean soCategorias = m.voltaram().stream().allMatch(r -> "CATEGORIA".equals(r.pausa().problema()));
                List<String> nomes = m.voltaram().stream()
                        .map(r -> (soCategorias ? r.pausa().categoria() : nomeCurto(r.pausa())) + contexto(r.pausa().contexto())
                                + " (ficou " + Mensagens.duracao(Duration.between(r.pausa().inicio(), r.fim()))
                                + (soCategorias ? " pausada)" : " pausado)"))
                        .toList();
                lista(l, "▶️ ", nomes, soCategorias ? "Categoria voltou" : "Item voltou",
                        soCategorias ? "categorias voltaram" : "itens voltaram", "");
            }
            blocos.add(String.join("\n", l));
        }
        return String.join(Mensagens.SEPARADOR, blocos);
    }

    /**
     * Resumo do início do dia: o que está pausado agora em cada loja do grupo.
     * <pre>
     * ☀️ *Itens pausados agora* · 18/11
     *
     * ⚠️ *Burger Moema* · 2 pausados
     * • X-Bacon (desde 15/11)
     * • Bebidas (categoria inteira)
     * </pre>
     */
    public static String resumoDoDia(Map<String, List<Pausa>> porLoja, ZoneId zona, OffsetDateTime agora) {
        java.time.LocalDate hoje = agora.atZoneSameInstant(zona).toLocalDate();
        List<String> blocos = new ArrayList<>();
        blocos.add("☀️ *Itens pausados agora* · " + hoje.format(DateTimeFormatter.ofPattern("dd/MM")));
        porLoja.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            List<String> l = new ArrayList<>();
            List<String> nomes = new ArrayList<>(new LinkedHashSet<>(e.getValue().stream()
                    .map(p -> nomeCurto(p) + contexto(p.contexto()) + desde(p.inicio(), hoje, zona)).toList()));
            l.add("⚠️ *" + e.getKey() + "* · " + nomes.size() + (nomes.size() == 1 ? " pausado" : " pausados"));
            nomes.forEach(n -> l.add("• " + n));
            blocos.add(String.join("\n", l));
        });
        return String.join(Mensagens.SEPARADOR, blocos);
    }

    private static String desde(OffsetDateTime inicio, java.time.LocalDate hoje, ZoneId zona) {
        if (inicio == null) {
            return "";
        }
        java.time.ZonedDateTime z = inicio.atZoneSameInstant(zona);
        return z.toLocalDate().equals(hoje) ? " (desde " + z.format(HH_MM) + ")"
                : " (desde " + z.format(DateTimeFormatter.ofPattern("dd/MM")) + ")";
    }

    /** Um nome: "⏸️ *Item pausado:* X-Bacon". Vários: título com a quantidade e uma lista com "•". */
    private static void lista(List<String> l, String emoji, List<String> nomes, String umTitulo, String variosTitulo,
                              String desde) {
        List<String> unicos = new ArrayList<>(new LinkedHashSet<>(nomes.stream().filter(s -> s != null && !s.isBlank()).toList()));
        if (unicos.size() == 1) {
            l.add(emoji + "*" + umTitulo + ":* " + unicos.get(0) + desde);
            return;
        }
        l.add(emoji + "*" + unicos.size() + " " + variosTitulo + "*" + desde + ":");
        unicos.forEach(n -> l.add("• " + n));
    }

    static String nomeCurto(Pausa p) {
        if ("CATEGORIA".equals(p.problema())) {
            return p.categoria() + " (categoria inteira)";
        }
        String nome = p.nome() == null ? "?" : p.nome();
        if (CardapioModelos.COMPLEMENTO.equals(p.tipo())) {
            nome += " (complemento)";
        }
        if ("NAO_VENDAVEL".equals(p.problema())) {
            nome += " (não vendável)";
        }
        return nome;
    }

    /** " [Salão]" quando a pausa não é no Delivery. */
    static String contexto(String c) {
        if (c == null || "DEFAULT".equalsIgnoreCase(c)) {
            return "";
        }
        return " [" + CONTEXTOS.getOrDefault(c.toUpperCase(), c) + "]";
    }
}
