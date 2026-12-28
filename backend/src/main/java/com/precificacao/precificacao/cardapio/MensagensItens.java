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

    /**
     * Alerta sério quando um dos 5 itens mais vendidos da loja é pausado: bem espaçado e com emojis, para chamar
     * atenção no grupo. Ex.:
     * <pre>
     * 🚨⛔ *ATENÇÃO! CAMPEÕES DE VENDA PAUSADOS!* ⛔🚨
     *
     * 📊 Alerta iFood
     * ☕ *OLIVA CAFÉ*
     * ⏸️ *2 ITENS FORA DO AR!* 😱
     *
     * 🥪 *Sanduíche Parma com Brie e Rúcula*
     * 🥈 2º mais vendido (6% das vendas no iFood)
     *
     * 🥐 *Croissant Francês*
     * 🥉 3º mais vendido (5% das vendas no iFood)
     *
     * 📉 Enquanto estiverem pausados, essas vendas não acontecem!
     *
     * 👉 Confiram agora e bora reativar! 🚀🔥
     * </pre>
     */
    public static String mensagemCampeoes(List<Campeao> campeoes) {
        Map<String, List<Campeao>> porLoja = porLoja(campeoes);
        int total = porLoja.values().stream().mapToInt(List::size).sum();
        if (total == 0) {
            return "";
        }
        boolean um = total == 1;
        List<String> l = new ArrayList<>();
        l.add(um ? "🚨⛔ *ATENÇÃO! CAMPEÃO DE VENDA PAUSADO!* ⛔🚨" : "🚨⛔ *ATENÇÃO! CAMPEÕES DE VENDA PAUSADOS!* ⛔🚨");
        l.add("");
        l.add("📊 Alerta iFood");
        boolean primeira = true;
        for (Map.Entry<String, List<Campeao>> e : porLoja.entrySet()) {
            if (!primeira) {
                l.add("");
            }
            primeira = false;
            int n = e.getValue().size();
            l.add(emojiLoja(e.getKey()) + " *" + maiusculas(e.getKey()) + "*");
            l.add("⏸️ *" + n + (n == 1 ? " ITEM FORA DO AR!*" : " ITENS FORA DO AR!*") + " 😱");
            for (Campeao c : e.getValue()) {
                l.add("");
                blocoCampeao(l, c, null, null);
            }
        }
        l.add("");
        l.add(um ? "📉 Enquanto estiver pausado, essa venda não acontece!"
                : "📉 Enquanto estiverem pausados, essas vendas não acontecem!");
        l.add("");
        l.add("👉 Confiram agora e bora reativar! 🚀🔥");
        return String.join("\n", l);
    }

    /** Campeões agrupados por loja, na ordem em que chegaram, e cada loja do 1º para o 5º mais vendido. */
    private static Map<String, List<Campeao>> porLoja(List<Campeao> campeoes) {
        Map<String, List<Campeao>> porLoja = new java.util.LinkedHashMap<>();
        campeoes.forEach(c -> porLoja.computeIfAbsent(c.loja(), k -> new ArrayList<>()).add(c));
        porLoja.values().forEach(lista -> lista.sort(java.util.Comparator.comparingInt(c -> c.top().posicao())));
        return porLoja;
    }

    /** "🥪 *Nome*", "🥈 2º mais vendido (6% das vendas no iFood)" e, se vier, desde quando. */
    private static void blocoCampeao(List<String> l, Campeao c, java.time.LocalDate hoje, ZoneId zona) {
        ItensTop.Item t = c.top();
        l.add(emojiItem(c.pausa().nome()) + " *" + c.pausa().nome() + "*" + contexto(c.pausa().contexto()));
        Integer pct = porcentagem(t.participacao());
        l.add(medalha(t.posicao()) + " " + t.posicao() + "º mais vendido" + (pct == null ? "" : " (" + pct + "% das vendas no iFood)"));
        if (hoje != null && c.pausa().inicio() != null) {
            java.time.ZonedDateTime z = c.pausa().inicio().atZoneSameInstant(zona);
            l.add("⏰ Pausado desde " + (z.toLocalDate().equals(hoje) ? z.format(HH_MM)
                    : z.format(DateTimeFormatter.ofPattern("dd/MM"))));
        }
    }

    private static Integer porcentagem(java.math.BigDecimal participacao) {
        if (participacao == null || participacao.signum() <= 0) {
            return null;
        }
        int pct = participacao.multiply(java.math.BigDecimal.valueOf(100)).setScale(0, java.math.RoundingMode.HALF_UP).intValue();
        return Math.max(pct, 1);
    }

    static String medalha(int posicao) {
        return switch (posicao) {
            case 1 -> "🥇";
            case 2 -> "🥈";
            case 3 -> "🥉";
            default -> "🏅";
        };
    }

    private static String maiusculas(String s) {
        return s == null ? "" : s.toUpperCase(java.util.Locale.forLanguageTag("pt-BR"));
    }

    /** Palavra (começo de palavra, sem acento) → emoji. A primeira que aparecer no nome vale. */
    private static final String[][] EMOJIS_ITEM = {
            {"🍕", "pizza", "calzone"},
            {"🍔", "burger", "hamburg", "x-", "smash", "cheddar burger"},
            {"🌭", "hot dog", "hotdog", "cachorro", "dog"},
            {"🍟", "batata", "fritas", "fritinha"},
            {"🥪", "sanduiche", "sandu", "misto", "bauru", "lanche", "club"},
            {"🥖", "baguet"},
            {"🥐", "croissant", "folhado"},
            {"🍞", "pao", "paes", "brioche", "torrada"},
            {"🍧", "acai", "cupuacu"},
            {"🍦", "sorvete", "milk", "shake", "picole", "gelato"},
            {"☕", "cafe", "cappuc", "capuc", "espresso", "expresso", "latte", "mocha", "machiato", "macchiato"},
            {"🧃", "suco", "limonada"},
            {"🥤", "refri", "coca", "guarana", "pepsi", "soda", "fanta", "sprite", "lata"},
            {"🍺", "cerveja", "chopp", "chope", "heineken", "brahma", "skol"},
            {"💧", "agua"},
            {"🍣", "sushi", "temaki", "sashimi", "uramaki", "hot roll", "hossomaki", "niguiri", "joe", "combinado", "poke"},
            {"🍜", "yakisoba", "lamen", "ramen", "udon"},
            {"🍝", "macarr", "massa", "espaguete", "spaghetti", "lasanha", "nhoque", "talharim", "penne", "fettuccine", "risoto"},
            {"🍗", "frango", "chicken", "asa", "asinha", "coxa", "sobrecoxa", "coxinha", "nugget"},
            {"🥩", "carne", "picanha", "bife", "costela", "churrasco", "espeto", "file", "maminha", "alcatra", "fraldinha", "parmegiana"},
            {"🐟", "peixe", "tilapia", "salmao", "atum"},
            {"🍤", "camarao"},
            {"🥗", "salada", "bowl"},
            {"🌮", "taco", "nacho", "quesadilla"},
            {"🌯", "wrap", "burrito"},
            {"🍰", "bolo", "torta", "cheesecake", "fatia"},
            {"🍫", "brownie", "chocolate", "brigadeiro", "nutella"},
            {"🍮", "pudim", "doce", "sobremesa", "mousse", "pave"},
            {"🍪", "cookie", "biscoito"},
            {"🍩", "donut", "rosquinha", "sonho"},
            {"🥞", "tapioca", "crepe", "panqueca", "waffle"},
            {"🍳", "ovo", "omelete", "omelet"},
            {"🧀", "queijo", "pao de queijo"},
            {"🥟", "pastel", "empada", "empanada", "gyoza", "guioza"},
            {"🫓", "esfiha", "esfirra", "beirute"},
            {"🍱", "combo", "kit", "box"},
            {"🍛", "strogonoff", "estrogonofe", "prato", "marmita", "executivo", "pf", "feijoada", "arroz", "parmegiana"},
    };

    private static final String[][] EMOJIS_LOJA = {
            {"🥐", "boulangerie", "padaria", "panificadora", "confeitaria"},
            {"☕", "cafe", "coffee", "cafeteria"},
            {"🍕", "pizz"},
            {"🍔", "burger", "hamburg", "lanchonete"},
            {"🍧", "acai"},
            {"🍣", "sushi", "japa", "temak", "oriental"},
            {"🔥", "brasa", "grill", "churras", "espeto"},
            {"🌭", "dog"},
            {"🍦", "sorvet", "gelato"},
    };

    static String emojiItem(String nome) {
        return emoji(nome, EMOJIS_ITEM, "🍽️");
    }

    static String emojiLoja(String nome) {
        String e = emoji(nome, EMOJIS_LOJA, null);
        return e != null ? e : emoji(nome, EMOJIS_ITEM, "🏪");
    }

    private static String emoji(String nome, String[][] tabela, String padrao) {
        if (nome == null) {
            return padrao;
        }
        String n = " " + java.text.Normalizer.normalize(nome, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
        for (String[] linha : tabela) {
            for (int i = 1; i < linha.length; i++) {
                int k = n.indexOf(linha[i]);
                while (k >= 0) {
                    if (!Character.isLetterOrDigit(n.charAt(k - 1))) {
                        return linha[0];
                    }
                    k = n.indexOf(linha[i], k + 1);
                }
            }
        }
        return padrao;
    }

    /** "1º mais vendido · 18% das vendas no iFood". */
    static String resumoTop(ItensTop.Item t) {
        StringBuilder sb = new StringBuilder(t.posicao() + "º mais vendido");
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

    /** Quantos nomes uma lista de itens pausados mostra antes do "… e mais N". */
    static final int LIMITE_LISTA = 15;

    /**
     * Aviso na hora para as lojas no modo "todos os itens": qualquer item pausado, e os que estão no top 5 de vendas
     * aparecem primeiro, com a posição e a % das vendas. Ex.:
     * <pre>
     * 🚨 *ITENS PAUSADOS NO IFOOD* 🚨
     *
     * 🍔 *BURGER MOEMA*
     * ⏸️ *3 itens fora do ar*
     *
     * 🍔 *X-Bacon*
     * 🏆 *TOP 5!* 🥇 1º mais vendido (18% das vendas no iFood)
     *
     * • Coca 350ml (complemento)
     * • Batata Frita
     *
     * 👉 Confiram agora e bora reativar! 🚀🔥
     * </pre>
     * Sem campeão no meio, o título é "⚠️ *ITENS PAUSADOS NO IFOOD*" e o chamado, "reativem o que der".
     */
    public static String mensagemTodos(List<Mudancas> lojas, Map<Long, Campeao> campeoes, ZoneId zona, OffsetDateTime agora) {
        List<Mudancas> comPausa = lojas.stream().filter(m -> !m.pausados().isEmpty()).toList();
        if (comPausa.isEmpty()) {
            return "";
        }
        boolean temCampeao = comPausa.stream().flatMap(m -> m.pausados().stream()).anyMatch(p -> campeoes.containsKey(p.id()));
        List<String> l = new ArrayList<>();
        l.add(temCampeao ? "🚨 *ITENS PAUSADOS NO IFOOD* 🚨" : "⚠️ *ITENS PAUSADOS NO IFOOD*");
        for (Mudancas m : comPausa) {
            Map<Integer, Campeao> tops = new java.util.TreeMap<>();
            Map<String, Pausa> outros = new java.util.LinkedHashMap<>();
            for (Pausa p : m.pausados()) {
                Campeao c = campeoes.get(p.id());
                if (c != null) {
                    tops.putIfAbsent(c.top().posicao(), new Campeao(m.loja(), p, c.top()));
                } else {
                    outros.putIfAbsent(nomeCurto(p) + contexto(p.contexto()), p);
                }
            }
            int total = tops.size() + outros.size();
            boolean soCategorias = tops.isEmpty() && m.pausados().stream().allMatch(p -> "CATEGORIA".equals(p.problema()));
            OffsetDateTime inicio = m.pausados().stream().map(Pausa::inicio).filter(java.util.Objects::nonNull)
                    .min(OffsetDateTime::compareTo).orElse(agora);
            String desde = Duration.between(inicio, agora).toMinutes() > 15
                    ? " desde " + inicio.atZoneSameInstant(zona).format(HH_MM) : "";
            l.add("");
            l.add(emojiLoja(m.loja()) + " *" + maiusculas(m.loja()) + "*");
            if (soCategorias) {
                l.add("⏸️ *" + total + (total == 1 ? " categoria inteira fora do ar*" : " categorias inteiras fora do ar*") + desde);
            } else {
                l.add("⏸️ *" + total + (total == 1 ? " item fora do ar*" : " itens fora do ar*") + desde);
            }
            for (Campeao c : tops.values()) {
                ItensTop.Item t = c.top();
                Integer pct = porcentagem(t.participacao());
                l.add("");
                l.add(emojiItem(c.pausa().nome()) + " *" + c.pausa().nome() + "*" + contexto(c.pausa().contexto()));
                l.add("🏆 *TOP 5!* " + medalha(t.posicao()) + " " + t.posicao() + "º mais vendido"
                        + (pct == null ? "" : " (" + pct + "% das vendas no iFood)"));
            }
            if (!outros.isEmpty()) {
                l.add("");
                outros.keySet().stream().limit(LIMITE_LISTA)
                        .forEach(n -> l.add("• " + (soCategorias ? n.replace(" (categoria inteira)", "") : n)));
                if (outros.size() > LIMITE_LISTA) {
                    l.add("• … e mais " + (outros.size() - LIMITE_LISTA));
                }
            }
        }
        l.add("");
        l.add(temCampeao ? "👉 Confiram agora e bora reativar! 🚀🔥" : "👉 Confiram na loja e reativem o que der! ✅");
        return String.join("\n", l);
    }

    /** Resumo do início do dia sem o ranking de mais vendidos (só a contagem de pausados). */
    public static String resumoDoDia(Map<String, List<Pausa>> porLoja, ZoneId zona, OffsetDateTime agora) {
        return resumoDoDia(porLoja, Map.of(), zona, agora);
    }

    /**
     * Resumo do início do dia: em cada loja do grupo, os campeões de venda (top 5) que estão pausados, quanto eles
     * representam, e quantos outros itens estão pausados. Ex.:
     * <pre>
     * ☀️ *BOM DIA! RESUMO DOS ITENS PAUSADOS* · 18/11
     *
     * 📊 iFood
     *
     * ☕ *OLIVA CAFÉ*
     * ⛔ *2 CAMPEÕES DE VENDA PAUSADOS!* 😱
     *
     * 🥪 *Sanduíche Parma com Brie e Rúcula*
     * 🥈 2º mais vendido (6% das vendas no iFood)
     * ⏰ Pausado desde 15/11
     *
     * 🥐 *Croissant Francês*
     * 🥉 3º mais vendido (5% das vendas no iFood)
     * ⏰ Pausado desde 07:40
     *
     * 📉 Juntos, são 11% das vendas no iFood parados!
     *
     * ⏸️ Além disso, *4 itens* do cardápio estão pausados.
     *
     * 👉 Confiram na loja e bora reativar! 🚀🔥
     * </pre>
     */
    public static String resumoDoDia(Map<String, List<Pausa>> porLoja, Map<Long, Campeao> campeoes, ZoneId zona,
                                     OffsetDateTime agora) {
        return resumoDoDia(porLoja, campeoes, java.util.Set.of(), zona, agora);
    }

    /**
     * Igual ao de cima, mas as lojas em {@code lojasComTodos} (modo "todos os itens") recebem também o nome de cada
     * um dos outros itens pausados, e não só a contagem.
     */
    public static String resumoDoDia(Map<String, List<Pausa>> porLoja, Map<Long, Campeao> campeoes,
                                     java.util.Set<String> lojasComTodos, ZoneId zona, OffsetDateTime agora) {
        java.time.LocalDate hoje = agora.atZoneSameInstant(zona).toLocalDate();
        List<String> l = new ArrayList<>();
        l.add("☀️ *BOM DIA! RESUMO DOS ITENS PAUSADOS* · " + hoje.format(DateTimeFormatter.ofPattern("dd/MM")));
        l.add("");
        l.add("📊 iFood");
        porLoja.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            List<Campeao> tops = new ArrayList<>(new java.util.LinkedHashMap<>(e.getValue().stream()
                    .filter(p -> campeoes.containsKey(p.id()))
                    .collect(java.util.stream.Collectors.toMap(p -> campeoes.get(p.id()).top().posicao(),
                            p -> new Campeao(e.getKey(), p, campeoes.get(p.id()).top()), (x, y) -> x,
                            java.util.LinkedHashMap::new))).values());
            tops.sort(java.util.Comparator.comparingInt(c -> c.top().posicao()));
            Map<String, Pausa> outrosPorNome = new java.util.LinkedHashMap<>();
            e.getValue().stream().filter(p -> !campeoes.containsKey(p.id()))
                    .sorted(java.util.Comparator.comparing(Pausa::inicio, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                    .forEach(p -> outrosPorNome.putIfAbsent(nomeCurto(p) + contexto(p.contexto()), p));
            int outros = outrosPorNome.size();
            boolean listar = lojasComTodos.contains(e.getKey());
            l.add("");
            l.add(emojiLoja(e.getKey()) + " *" + maiusculas(e.getKey()) + "*");
            if (!tops.isEmpty()) {
                l.add(tops.size() == 1 ? "⛔ *1 CAMPEÃO DE VENDA PAUSADO!* 😱" : "⛔ *" + tops.size() + " CAMPEÕES DE VENDA PAUSADOS!* 😱");
                for (Campeao c : tops) {
                    l.add("");
                    blocoCampeao(l, c, hoje, zona);
                }
                l.add("");
                l.add(somaCampeoes(tops));
            }
            if (outros > 0) {
                if (!tops.isEmpty()) {
                    l.add("");
                }
                l.add("⏸️ " + (tops.isEmpty() ? "" : "Além disso, ") + "*" + outros
                        + (outros == 1 ? " item* do cardápio está pausado" : " itens* do cardápio estão pausados")
                        + (listar ? ":" : "."));
                if (listar) {
                    outrosPorNome.entrySet().stream().limit(LIMITE_LISTA).forEach(o ->
                            l.add("• " + o.getKey() + desde(o.getValue().inicio(), hoje, zona)));
                    if (outros > LIMITE_LISTA) {
                        l.add("• … e mais " + (outros - LIMITE_LISTA));
                    }
                }
            }
            l.add("");
            l.add(tops.isEmpty() ? "👉 Confiram na loja e reativem o que já der! ✅" : "👉 Confiram na loja e bora reativar! 🚀🔥");
        });
        return String.join("\n", l);
    }

    /** "📉 Juntos, são 11% das vendas no iFood parados!" ou, com um só, a frase no singular. */
    private static String somaCampeoes(List<Campeao> tops) {
        java.math.BigDecimal part = java.math.BigDecimal.ZERO;
        for (Campeao c : tops) {
            if (c.top().participacao() != null) {
                part = part.add(c.top().participacao());
            }
        }
        Integer pct = porcentagem(part);
        if (tops.size() == 1) {
            return "📉 Enquanto estiver pausado, essa venda não acontece!";
        }
        if (pct == null) {
            return "📉 Enquanto estiverem pausados, essas vendas não acontecem!";
        }
        return "📉 Juntos, são " + pct + "% das vendas no iFood parados!";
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
