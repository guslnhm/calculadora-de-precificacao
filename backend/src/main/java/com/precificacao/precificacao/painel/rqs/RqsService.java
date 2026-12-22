package com.precificacao.precificacao.painel.rqs;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.monitor.EnvioWhatsapp;
import com.precificacao.precificacao.monitor.GrupoWhatsappRepository;
import com.precificacao.precificacao.monitor.MonitorModelos.Grupo;
import com.precificacao.precificacao.painel.rqs.RqsRegras.Faixa;
import com.precificacao.precificacao.painel.rqs.RqsRegras.Metrica;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * RQS da 99Food por loja: leituras (do 99 Admin pela tela, ou lançadas), fechamento de cada mês, a leitura do que
 * falta para cada faixa, campanhas de coparticipação para o simulador e os alertas no grupo Admin do WhatsApp.
 */
@Service
public class RqsService {

    private static final Logger log = LoggerFactory.getLogger(RqsService.class);
    static final int DIAS_SEM_LEITURA = 7;

    private final JdbcTemplate jdbc;
    private final GrupoWhatsappRepository grupos;
    private final EnvioWhatsapp envio;
    private final Clock clock;
    private final ZoneId zona;

    public RqsService(JdbcTemplate jdbc, GrupoWhatsappRepository grupos, EnvioWhatsapp envio, Clock clock, IfoodProperties ifood) {
        this.jdbc = jdbc;
        this.grupos = grupos;
        this.envio = envio;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    LocalDate hoje() {
        return LocalDate.now(clock.withZone(zona));
    }

    // ------------------------------------------------------------------ modelos

    public record Leitura(String shopId, LocalDate dia, BigDecimal nota, BigDecimal online, BigDecimal onlinePts,
                          BigDecimal fotos, BigDecimal fotosPts, BigDecimal cancelamentos, BigDecimal cancelamentosPts,
                          BigDecimal itens, BigDecimal itensPts, BigDecimal avaliacao, BigDecimal avaliacaoPts,
                          Integer pedidos30d, String fonte, String observacao, String lidoPor, OffsetDateTime lidoEm) {

        BigDecimal valor(String id) {
            return switch (id) {
                case "online" -> online;
                case "fotos" -> fotos;
                case "cancelamentos" -> cancelamentos;
                case "itens" -> itens;
                default -> avaliacao;
            };
        }

        BigDecimal pontos(String id) {
            return switch (id) {
                case "online" -> onlinePts;
                case "fotos" -> fotosPts;
                case "cancelamentos" -> cancelamentosPts;
                case "itens" -> itensPts;
                default -> avaliacaoPts;
            };
        }

        /** Pontos das 5 métricas, na ordem de {@link RqsRegras#METRICAS} (null onde não foi lançada). */
        List<BigDecimal> pontosTodos() {
            return RqsRegras.METRICAS.stream().map(m -> pontos(m.id())).toList();
        }

        /** Faixa com os requisitos da Joia (nota, todas as métricas com 1,5 e 60 pedidos). */
        String faixa() {
            return RqsRegras.faixa(nota, pontosTodos(), pedidos30d);
        }
    }

    /** Um requisito de "99 Joias", como o 99 Admin lista: texto, o valor da loja e se atende. */
    public record Requisito(String texto, String atual, boolean ok) {
    }

    public record Mes(LocalDate mes, BigDecimal nota, String vantagens) {
    }

    public record MetricaLoja(String id, String nome, String unidade, String janela, BigDecimal valor, BigDecimal pontos,
                              String proxima, BigDecimal ganho) {
    }

    public record Analise(String tipo, String titulo, String texto) {
    }

    public record LojaRqs(String shopId, String nome, Leitura atual, String faixa, Mes mesAnterior, List<MetricaLoja> metricas,
                          String falta, List<Requisito> joia, boolean semLeitura, long diasDesdeLeitura) {
    }

    public record Carteira(LocalDate corte, long diasParaCorte, Map<String, Integer> contagem, List<LojaRqs> lojas) {
    }

    public record Detalhe(LojaRqs loja, List<Leitura> historico, List<Mes> meses, List<Analise> analise) {
    }

    public record Campanha(long id, String nome, String descontos, BigDecimal subsidio, LocalDate inicio, LocalDate fim,
                           OffsetDateTime lidaEm) {
    }

    private static final RowMapper<Leitura> LEITURA = (rs, i) -> new Leitura(rs.getString("shop_id"),
            rs.getDate("dia").toLocalDate(), rs.getBigDecimal("nota"), rs.getBigDecimal("online"),
            rs.getBigDecimal("online_pts"), rs.getBigDecimal("fotos"), rs.getBigDecimal("fotos_pts"),
            rs.getBigDecimal("cancelamentos"), rs.getBigDecimal("cancelamentos_pts"), rs.getBigDecimal("itens"),
            rs.getBigDecimal("itens_pts"), rs.getBigDecimal("avaliacao"), rs.getBigDecimal("avaliacao_pts"),
            (Integer) rs.getObject("pedidos_30d"), rs.getString("fonte"), rs.getString("observacao"),
            rs.getString("lido_por"), rs.getObject("lido_em", OffsetDateTime.class));

    // ------------------------------------------------------------------ leitura

    /** Lojas da 99 acompanhadas: as vinculadas à nossa integração, mais qualquer uma que já tenha leitura. */
    Map<String, String> lojas() {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("""
                SELECT shop_id, COALESCE(nome, shop_id) FROM food99_loja WHERE vinculada
                UNION SELECT l.shop_id, COALESCE(f.nome, l.shop_id) FROM rqs_leitura l LEFT JOIN food99_loja f ON f.shop_id = l.shop_id
                ORDER BY 2""", rs -> {
            out.putIfAbsent(rs.getString(1), rs.getString(2));
        });
        return out;
    }

    public Carteira carteira() {
        LocalDate hoje = hoje();
        LocalDate corte = hoje.with(TemporalAdjusters.lastDayOfMonth());
        Map<String, Leitura> ultimas = new LinkedHashMap<>();
        jdbc.query("SELECT DISTINCT ON (shop_id) * FROM rqs_leitura ORDER BY shop_id, dia DESC", rs -> {
            Leitura l = LEITURA.mapRow(rs, 0);
            ultimas.put(l.shopId(), l);
        });
        LocalDate mesAnterior = hoje.withDayOfMonth(1).minusMonths(1);
        List<LojaRqs> lojas = new ArrayList<>();
        lojas().forEach((id, nome) -> lojas.add(montar(id, nome, ultimas.get(id), mesFechado(id, mesAnterior), hoje)));
        Map<String, Integer> cont = new LinkedHashMap<>();
        for (String k : List.of("JOIA", "NOVE", "BOA", "ABAIXO", "SEM_LEITURA")) {
            cont.put(k, 0);
        }
        for (LojaRqs l : lojas) {
            if (l.semLeitura()) {
                cont.merge("SEM_LEITURA", 1, Integer::sum);
            }
            if (l.faixa() != null) {
                cont.merge(l.faixa(), 1, Integer::sum);
            }
        }
        lojas.sort(Comparator.comparingInt((LojaRqs l) -> prioridade(l)).thenComparing(LojaRqs::nome));
        return new Carteira(corte, ChronoUnit.DAYS.between(hoje, corte), cont, lojas);
    }

    /**
     * Abaixo de 7 primeiro, depois perto de 9 (até 1 ponto), o resto entre 7 e 8,9, os 9+ sem o selo Joia e, por
     * último, as Joias; sem leitura no fim.
     */
    static int prioridade(LojaRqs l) {
        if (l.atual() == null) {
            return 9;
        }
        BigDecimal n = l.atual().nota();
        return switch (l.faixa()) {
            case "ABAIXO" -> 0;
            case "BOA" -> RqsRegras.JOIA.subtract(n).compareTo(BigDecimal.ONE) <= 0 ? 1 : 2;
            case "NOVE" -> 3;
            default -> 4;
        };
    }

    public Detalhe detalhe(String shopId) {
        LocalDate hoje = hoje();
        String nome = lojas().getOrDefault(shopId, shopId);
        List<Leitura> hist = jdbc.query("SELECT * FROM rqs_leitura WHERE shop_id = ? AND dia >= ? ORDER BY dia", LEITURA,
                shopId, Date.valueOf(hoje.minusDays(180)));
        List<Mes> meses = jdbc.query("SELECT mes, nota, vantagens FROM rqs_mes WHERE shop_id = ? ORDER BY mes",
                (rs, i) -> new Mes(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getString(3)), shopId);
        Leitura atual = hist.isEmpty() ? null : hist.get(hist.size() - 1);
        LojaRqs loja = montar(shopId, nome, atual, mesFechado(shopId, hoje.withDayOfMonth(1).minusMonths(1)), hoje);
        return new Detalhe(loja, hist, meses, analisar(loja, hoje));
    }

    private Mes mesFechado(String shopId, LocalDate mes) {
        List<Mes> m = jdbc.query("SELECT mes, nota, vantagens FROM rqs_mes WHERE shop_id = ? AND mes = ?",
                (rs, i) -> new Mes(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getString(3)), shopId, Date.valueOf(mes));
        if (!m.isEmpty()) {
            return m.get(0);
        }
        // sem o resultado oficial: a leitura do último dia do mês, se houver
        List<BigDecimal> n = jdbc.queryForList("SELECT nota FROM rqs_leitura WHERE shop_id = ? AND dia = ?", BigDecimal.class,
                shopId, Date.valueOf(mes.with(TemporalAdjusters.lastDayOfMonth())));
        return n.isEmpty() ? null : new Mes(mes, n.get(0), null);
    }

    LojaRqs montar(String shopId, String nome, Leitura atual, Mes mesAnterior, LocalDate hoje) {
        List<MetricaLoja> ms = new ArrayList<>();
        if (atual != null) {
            for (Metrica m : RqsRegras.METRICAS) {
                BigDecimal pts = atual.pontos(m.id());
                Faixa prox = pts == null ? null : m.proxima(pts);
                ms.add(new MetricaLoja(m.id(), m.nome(), m.unidade(), m.janela(), atual.valor(m.id()), pts,
                        prox == null ? null : textoFaixa(m, prox), prox == null ? null : prox.pontos().subtract(pts)));
            }
        }
        long dias = atual == null ? -1 : ChronoUnit.DAYS.between(atual.dia(), hoje);
        String faixa = atual == null ? null : atual.faixa();
        return new LojaRqs(shopId, nome, atual, faixa, mesAnterior, ms, atual == null ? null : falta(atual, ms),
                atual == null ? List.of() : requisitosJoia(atual), atual == null || dias >= DIAS_SEM_LEITURA, dias);
    }

    static String textoFaixa(Metrica m, Faixa f) {
        String lim = num(f.limite(), m.unidade().isEmpty() ? 1 : 0) + m.unidade();
        return (m.maiorMelhor() ? lim + " ou mais" : "abaixo de " + lim) + " → " + num(f.pontos(), 1);
    }

    /** Frase curta do que falta para a próxima faixa (para a tabela da carteira). */
    static String falta(Leitura l, List<MetricaLoja> ms) {
        String faixa = l.faixa();
        if ("JOIA".equals(faixa)) {
            return "Joia garantida se mantiver até o corte";
        }
        if ("NOVE".equals(faixa)) {
            return "Cupom de R$ 300 garantido; para o selo Joia falta " + String.join(" e ", faltaJoia(l));
        }
        BigDecimal alvo = "BOA".equals(faixa) ? RqsRegras.JOIA : RqsRegras.PROMOCOES;
        List<MetricaLoja> melhorias = ms.stream().filter(m -> m.ganho() != null && m.ganho().signum() > 0)
                .sorted(Comparator.comparing(MetricaLoja::ganho).reversed()).toList();
        BigDecimal precisa = alvo.subtract(l.nota());
        StringBuilder sb = new StringBuilder("Para " + num(alvo, 0) + ": +" + num(precisa, 1) + " (");
        List<String> partes = new ArrayList<>();
        BigDecimal soma = BigDecimal.ZERO;
        for (MetricaLoja m : melhorias) {
            if (soma.compareTo(precisa) >= 0) {
                break;
            }
            partes.add(m.nome().toLowerCase(Locale.ROOT) + " " + m.proxima());
            soma = soma.add(m.ganho());
        }
        if (soma.compareTo(precisa) < 0) {
            return "Para " + num(alvo, 0) + ": +" + num(precisa, 1) + "; subir uma faixa em cada métrica não basta";
        }
        return sb.append(String.join("; ", partes)).append(")").toString();
    }

    /** O que falta para a Joia, em frases curtas (vazio se a loja atende os três requisitos). */
    static List<String> faltaJoia(Leitura l) {
        List<String> out = new ArrayList<>();
        if (l.nota().compareTo(RqsRegras.JOIA) < 0) {
            out.add("nota 9");
        }
        for (Metrica m : RqsRegras.METRICAS) {
            BigDecimal p = l.pontos(m.id());
            if (p == null) {
                out.add(m.nome().toLowerCase(Locale.ROOT) + " (não lançada)");
            } else if (p.compareTo(RqsRegras.JOIA_METRICA) < 0) {
                Faixa f = RqsRegras.faixaJoia(m);
                out.add(m.nome().toLowerCase(Locale.ROOT) + " " + (m.maiorMelhor() ? "em " + limite(m, f) + " ou mais" : "abaixo de " + limite(m, f))
                        + " (hoje " + valor(m, l.valor(m.id())) + ")");
            }
        }
        if (l.pedidos30d() == null) {
            out.add(RqsRegras.JOIA_PEDIDOS + " pedidos em 30 dias (não lançados)");
        } else if (l.pedidos30d() < RqsRegras.JOIA_PEDIDOS) {
            out.add(RqsRegras.JOIA_PEDIDOS + " pedidos em 30 dias (tem " + l.pedidos30d() + ")");
        }
        return out;
    }

    /** Os três requisitos de "99 Joias", com o texto e o valor como o 99 Admin mostra. */
    static List<Requisito> requisitosJoia(Leitura l) {
        BigDecimal menor = l.pontosTodos().stream().filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
        boolean todas = RqsRegras.todasNaJoia(l.pontosTodos());
        Integer ped = l.pedidos30d();
        return List.of(
                new Requisito("Pontuação total de pelo menos 9 pontos", num(l.nota(), 1) + " ponto(s)",
                        l.nota().compareTo(RqsRegras.JOIA) >= 0),
                new Requisito("A pontuação de cada métrica atinge pelo menos 1,5 ponto",
                        menor == null ? "métricas não lançadas" : "menor: " + num(menor, 1) + " ponto(s)", todas),
                new Requisito("Pelo menos 60 pedidos finalizados nos últimos 30 dias",
                        ped == null ? "não lançado" : ped + " pedido(s)", ped != null && ped >= RqsRegras.JOIA_PEDIDOS));
    }

    private static String limite(Metrica m, Faixa f) {
        return num(f.limite(), m.unidade().isEmpty() ? 1 : 0) + m.unidade();
    }

    private static String valor(Metrica m, BigDecimal v) {
        return num(v, 1) + m.unidade();
    }

    /** Leitura em texto para o detalhe da loja. */
    List<Analise> analisar(LojaRqs l, LocalDate hoje) {
        List<Analise> out = new ArrayList<>();
        Leitura a = l.atual();
        if (a == null) {
            out.add(new Analise("INFO", "Sem leitura.", "Lance o RQS desta loja (99 Admin › Pontuação de qualidade)."));
            return out;
        }
        LocalDate corte = hoje.with(TemporalAdjusters.lastDayOfMonth());
        String nota = num(a.nota(), 1);
        List<String> joia = faltaJoia(a);
        switch (l.faixa()) {
            case "JOIA" -> out.add(new Analise("BOM", "Selo Joia.", "Com " + nota + " e os três requisitos de \"99 Joias\" atendidos, a loja "
                    + "garante o cupom de R$ 300 e o selo Joia (o cliente que avalia ganha de 5 a 10, pago pela 99) se mantiver até "
                    + dia(corte) + "."));
            case "NOVE" -> {
                out.add(new Analise("BOM", "9 ou mais, sem o selo Joia.", "Com " + nota + " a loja garante o cupom de R$ 300 se mantiver até "
                        + dia(corte) + ", mas não recebe o selo Joia."));
                out.add(new Analise("INFO", "Para o selo Joia até " + dia(corte) + ".", "Falta " + String.join("; ", joia) + "."));
            }
            case "BOA" -> out.add(new Analise("BOM", "Entra nas promoções.", "Com " + nota
                    + " a loja participa dos dias de promoção da 99 e ganha o cupom de anúncio do mês."));
            default -> out.add(new Analise("RUIM", "Fora das promoções.", "Com " + nota
                    + " a loja fica fora dos dias de promoção da 99 (\"Burger Day\" etc.) e sem cupom de anúncio."));
        }
        if ("BOA".equals(l.faixa()) || "ABAIXO".equals(l.faixa())) {
            out.add(new Analise("INFO", "Para " + ("BOA".equals(l.faixa()) ? "9" : "7") + " até " + dia(corte) + ".", l.falta() + "."));
            out.add(new Analise("INFO", "Selo Joia: falta " + String.join("; ", joia) + ".",
                    "A Joia exige nota 9, todas as métricas com 1,5 ou mais e 60 pedidos finalizados em 30 dias."));
        }
        if (!"ABAIXO".equals(l.faixa())) {
            BigDecimal folga = a.nota().subtract(RqsRegras.PROMOCOES);
            // a nota anda de 0,5 em 0,5: perder a folga + 0,5 ponto tira a loja das promoções (7,5 − 1 = 6,5)
            BigDecimal queda = folga.add(new BigDecimal("0.5"));
            out.add(folga.compareTo(new BigDecimal("0.5")) <= 0
                    ? new Analise("ATENCAO", "Risco alto de cair abaixo de 7.",
                    (folga.signum() == 0 ? "Sem folga até o corte" : "Folga de só " + pontos(folga) + " até o corte") + ": se a loja perder " + pontos(queda) + " (uma métrica caindo "
                    + (queda.compareTo(new BigDecimal("0.5")) == 0 ? "uma faixa" : "duas faixas, ou duas métricas caindo uma faixa cada")
                    + "), sai das promoções.")
                    : new Analise("INFO", "Risco baixo de cair abaixo de 7.", "Folga de " + pontos(folga) + " até o corte."));
        }
        if (a.observacao() != null && !a.observacao().isBlank()) {
            out.add(new Analise("INFO", "Observação da leitura.", a.observacao()));
        }
        if (l.semLeitura()) {
            out.add(new Analise("ATENCAO", "Leitura antiga.", "A última leitura é de " + dia(a.dia()) + " (" + l.diasDesdeLeitura()
                    + " dias)."));
        }
        return out;
    }

    // ------------------------------------------------------------------ gravação

    public record LeituraRequest(LocalDate dia, BigDecimal nota, BigDecimal online, BigDecimal fotos, BigDecimal cancelamentos,
                                 BigDecimal itens, BigDecimal avaliacao, Integer pedidos30d, String observacao, String fonte) {
    }

    /** Grava a leitura; pontos calculados pelas regras; nota = soma (ou a informada, se faltar métrica). Avisa o Admin. */
    @Transactional
    public Leitura salvarLeitura(String shopId, LeituraRequest r, String usuario) {
        if (shopId == null || shopId.isBlank()) {
            throw new IllegalArgumentException("Escolha a loja");
        }
        LocalDate dia = r.dia() == null ? hoje() : r.dia();
        if (dia.isAfter(hoje())) {
            throw new IllegalArgumentException("O dia da leitura não pode ser no futuro");
        }
        validar(r.online(), "100", "Disponibilidade online");
        validar(r.fotos(), "100", "Fotos");
        validar(r.cancelamentos(), "100", "Cancelamentos");
        validar(r.itens(), "100", "Itens ausentes");
        validar(r.avaliacao(), "5", "Avaliação");
        BigDecimal[] pts = {RqsRegras.ONLINE.pontos(r.online()), RqsRegras.FOTOS.pontos(r.fotos()),
                RqsRegras.CANCELAMENTOS.pontos(r.cancelamentos()), RqsRegras.ITENS.pontos(r.itens()),
                RqsRegras.AVALIACAO.pontos(r.avaliacao())};
        boolean completa = java.util.Arrays.stream(pts).allMatch(Objects::nonNull);
        BigDecimal nota = completa ? java.util.Arrays.stream(pts).reduce(BigDecimal.ZERO, BigDecimal::add) : r.nota();
        if (nota == null) {
            throw new IllegalArgumentException("Informe a nota ou as 5 métricas");
        }
        if (nota.signum() < 0 || nota.compareTo(BigDecimal.TEN) > 0) {
            throw new IllegalArgumentException("Nota entre 0 e 10");
        }
        String fonte = "ROTINA".equals(r.fonte()) ? "ROTINA" : "MANUAL";
        String obs = r.observacao() == null || r.observacao().isBlank() ? null
                : r.observacao().strip().substring(0, Math.min(500, r.observacao().strip().length()));
        Leitura anterior = jdbc.query("SELECT * FROM rqs_leitura WHERE shop_id = ? AND dia < ? ORDER BY dia DESC LIMIT 1",
                LEITURA, shopId, Date.valueOf(dia)).stream().findFirst().orElse(null);
        jdbc.update("""
                INSERT INTO rqs_leitura (shop_id, dia, nota, online, online_pts, fotos, fotos_pts, cancelamentos, cancelamentos_pts,
                    itens, itens_pts, avaliacao, avaliacao_pts, pedidos_30d, fonte, observacao, lido_por, lido_em)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (shop_id, dia) DO UPDATE SET nota = EXCLUDED.nota, online = EXCLUDED.online,
                    online_pts = EXCLUDED.online_pts, fotos = EXCLUDED.fotos, fotos_pts = EXCLUDED.fotos_pts,
                    cancelamentos = EXCLUDED.cancelamentos, cancelamentos_pts = EXCLUDED.cancelamentos_pts, itens = EXCLUDED.itens,
                    itens_pts = EXCLUDED.itens_pts, avaliacao = EXCLUDED.avaliacao, avaliacao_pts = EXCLUDED.avaliacao_pts,
                    pedidos_30d = EXCLUDED.pedidos_30d, fonte = EXCLUDED.fonte, observacao = EXCLUDED.observacao,
                    lido_por = EXCLUDED.lido_por, lido_em = now()""",
                shopId, Date.valueOf(dia), nota, r.online(), pts[0], r.fotos(), pts[1], r.cancelamentos(), pts[2], r.itens(),
                pts[3], r.avaliacao(), pts[4], r.pedidos30d(), fonte, obs, usuario);
        Leitura nova = jdbc.query("SELECT * FROM rqs_leitura WHERE shop_id = ? AND dia = ?", LEITURA, shopId, Date.valueOf(dia)).get(0);
        avisarMudanca(shopId, anterior, nova);
        return nova;
    }

    private static void validar(BigDecimal v, String max, String nome) {
        if (v != null && (v.signum() < 0 || v.compareTo(new BigDecimal(max)) > 0)) {
            throw new IllegalArgumentException(nome + " entre 0 e " + max);
        }
    }

    public void salvarMes(String shopId, LocalDate mes, BigDecimal nota, String vantagens) {
        if (mes == null || nota == null || nota.signum() < 0 || nota.compareTo(BigDecimal.TEN) > 0) {
            throw new IllegalArgumentException("Informe o mês e a nota (0 a 10)");
        }
        jdbc.update("""
                INSERT INTO rqs_mes (shop_id, mes, nota, vantagens, lido_em) VALUES (?, ?, ?, ?, now())
                ON CONFLICT (shop_id, mes) DO UPDATE SET nota = EXCLUDED.nota, vantagens = EXCLUDED.vantagens, lido_em = now()""",
                shopId, Date.valueOf(mes.withDayOfMonth(1)), nota,
                vantagens == null || vantagens.isBlank() ? null : vantagens.strip().substring(0, Math.min(300, vantagens.strip().length())));
    }

    // ------------------------------------------------------------------ campanhas

    public record CampanhaRequest(String nome, String descontos, BigDecimal subsidio, LocalDate inicio, LocalDate fim) {
    }

    public List<Campanha> campanhas() {
        return jdbc.query("""
                SELECT * FROM rqs_campanha WHERE lida_em = (SELECT max(lida_em) FROM rqs_campanha)
                    AND (fim IS NULL OR fim >= ?) ORDER BY subsidio DESC, nome""",
                (rs, i) -> new Campanha(rs.getLong("id"), rs.getString("nome"), rs.getString("descontos"), rs.getBigDecimal("subsidio"),
                        rs.getDate("inicio") == null ? null : rs.getDate("inicio").toLocalDate(),
                        rs.getDate("fim") == null ? null : rs.getDate("fim").toLocalDate(),
                        rs.getObject("lida_em", OffsetDateTime.class)), Date.valueOf(hoje()));
    }

    /** Troca a lista de campanhas pela lida agora na Central de ofertas. */
    @Transactional
    public List<Campanha> salvarCampanhas(List<CampanhaRequest> cs) {
        OffsetDateTime agora = OffsetDateTime.now(clock);
        jdbc.update("DELETE FROM rqs_campanha");
        for (CampanhaRequest c : cs) {
            if (c.nome() == null || c.nome().isBlank() || c.subsidio() == null || c.subsidio().signum() < 0
                    || c.subsidio().compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Campanha precisa de nome e subsídio (0 a 100%)");
            }
            jdbc.update("INSERT INTO rqs_campanha (nome, descontos, subsidio, inicio, fim, lida_em) VALUES (?, ?, ?, ?, ?, ?)",
                    c.nome().strip(), c.descontos(), c.subsidio(), c.inicio() == null ? null : Date.valueOf(c.inicio()),
                    c.fim() == null ? null : Date.valueOf(c.fim()), agora);
        }
        return campanhas();
    }

    // ------------------------------------------------------------------ alertas

    /** Grupo Admin: loja que caiu de faixa ou que aparece pela primeira vez abaixo de 7. */
    void avisarMudanca(String shopId, Leitura anterior, Leitura nova) {
        String fAnt = anterior == null ? null : anterior.faixa();
        String fNova = nova.faixa();
        boolean caiu = fAnt != null && RqsRegras.ordemFaixa(fNova) < RqsRegras.ordemFaixa(fAnt);
        boolean primeiraAbaixo = fAnt == null && "ABAIXO".equals(fNova);
        if (!caiu && !primeiraAbaixo) {
            return;
        }
        String nome = lojas().getOrDefault(shopId, shopId);
        String texto = "⚠️ *RQS 99 · " + nome + "*\n"
                + (caiu && anterior.nota().compareTo(nova.nota()) != 0
                        ? "Caiu de " + num(anterior.nota(), 1) + " para *" + num(nova.nota(), 1) + "*" : "Nota *" + num(nova.nota(), 1) + "*")
                + switch (fNova) {
                    case "ABAIXO" -> ": abaixo de 7, fora dos dias de promoção da 99.";
                    case "BOA" -> ": abaixo de 9, perde o cupom de R$ 300" + ("JOIA".equals(fAnt) ? " e o selo Joia." : ".");
                    default -> ": perdeu o selo Joia (falta " + String.join("; ", faltaJoia(nova)) + ").";
                }
                + "\nCorte do mês: " + dia(hoje().with(TemporalAdjusters.lastDayOfMonth())) + ".";
        enviarAdmin("rqs", texto);
    }

    /** Dia 24, 15h: resumo das lojas em risco no corte do mês. */
    @Scheduled(cron = "0 0 15 24 * *", zone = "America/Sao_Paulo")
    public void resumoMensalAgendado() {
        try {
            resumoMensal();
        } catch (RuntimeException e) {
            log.error("Resumo RQS do dia 24 falhou: {}", e.getMessage());
        }
    }

    public String resumoMensal() {
        Carteira c = carteira();
        List<String> abaixo = new ArrayList<>();
        List<String> risco = new ArrayList<>();
        List<String> semLeitura = new ArrayList<>();
        for (LojaRqs l : c.lojas()) {
            if (l.atual() == null || l.semLeitura()) {
                semLeitura.add(l.nome());
            }
            if (l.atual() == null) {
                continue;
            }
            String n = num(l.atual().nota(), 1);
            if ("ABAIXO".equals(l.faixa())) {
                abaixo.add("• " + l.nome() + ": " + n);
            } else if (l.atual().nota().subtract(RqsRegras.PROMOCOES).compareTo(new BigDecimal("0.5")) <= 0) {
                risco.add("• " + l.nome() + ": " + n);
            }
        }
        StringBuilder sb = new StringBuilder("📋 *RQS 99 · corte em " + dia(c.corte()) + " (" + c.diasParaCorte() + " dias)*\n");
        sb.append(c.contagem().get("JOIA")).append(" Joia · ").append(c.contagem().get("NOVE")).append(" com 9+ sem o selo · ")
                .append(c.contagem().get("BOA")).append(" entre 7 e 8,9 · ")
                .append(c.contagem().get("ABAIXO")).append(" abaixo de 7\n");
        if (!abaixo.isEmpty()) {
            sb.append("\n*Abaixo de 7 (fora das promoções):*\n").append(String.join("\n", abaixo)).append("\n");
        }
        if (!risco.isEmpty()) {
            sb.append("\n*Em risco (até 7,5):*\n").append(String.join("\n", risco)).append("\n");
        }
        if (!semLeitura.isEmpty()) {
            sb.append("\n_Sem leitura recente: ").append(String.join(", ", semLeitura)).append("_");
        }
        String texto = sb.toString().strip();
        enviarAdmin("rqs-resumo", texto);
        return texto;
    }

    private void enviarAdmin(String tipo, String texto) {
        List<Grupo> admins = grupos.listar(true).stream().filter(Grupo::admin).toList();
        if (admins.isEmpty()) {
            log.warn("[RQS sem grupo admin] {}", texto);
        }
        admins.forEach(g -> envio.enviar(tipo, g, texto));
    }

    // ------------------------------------------------------------------ texto

    private static final DecimalFormatSymbols BR = DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR"));

    static String num(BigDecimal v, int casas) {
        if (v == null) {
            return "—";
        }
        BigDecimal s = v.setScale(casas, RoundingMode.HALF_UP);
        DecimalFormat f = new DecimalFormat(casas == 0 ? "#,##0" : "#,##0." + "#".repeat(casas), BR);
        return f.format(s);
    }

    /** "0,5 ponto", "1 ponto", "1,5 ponto", "2 pontos", "3 pontos": plural a partir de 2, como em português. */
    static String pontos(BigDecimal v) {
        return num(v, 1) + (v.compareTo(new BigDecimal("2")) >= 0 ? " pontos" : " ponto");
    }

    static String dia(LocalDate d) {
        return String.format("%02d/%02d", d.getDayOfMonth(), d.getMonthValue());
    }
}
