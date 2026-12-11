package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.precificacao.precificacao.ifood.IfoodException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/** Coleta, conferência e arquivo de conciliação do módulo Financial do iFood. */
@Service
public class FinanceiroIfoodService {

    private static final Logger log = LoggerFactory.getLogger(FinanceiroIfoodService.class);
    /** Tolerância da conferência eventos x repasse (0,01%, como pede a documentação), com mínimo de 1 centavo. */
    private static final BigDecimal TOLERANCIA = new BigDecimal("0.0001");

    private final FinanceiroIfoodClient cli;
    private final FinanceiroIfoodRepository repo;
    private final Clock clock;
    private final AtomicBoolean rodando = new AtomicBoolean(false);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public FinanceiroIfoodService(FinanceiroIfoodClient cli, FinanceiroIfoodRepository repo, Clock clock) {
        this.cli = cli;
        this.repo = repo;
        this.clock = clock;
    }

    public boolean configurado() {
        return cli.configurado();
    }

    public Map<String, Object> situacao() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configurado", cli.configurado());
        out.put("homologacao", cli.homologacao());
        out.put("clientId", cli.clientId());
        out.put("rodando", rodando.get());
        out.put("lojas", repo.lojas());
        return out;
    }

    // ------------------------------------------------------------------ coleta

    public record Resultado(String merchantId, String nome, int vendas, int eventos, int repasses, int antecipacoes,
                            String erro) {
    }

    /**
     * Venda a venda (API Sales) vem 20 por página e leva ~7 s por página: um mês de uma loja grande são dezenas de
     * páginas. Por isso só os últimos dias da janela buscam as vendas; custos e repasse saem dos lançamentos.
     */
    static final int DIAS_VENDAS = 3;
    /** Antes da janela, volta até tantos dias para rebuscar os dias com vendas ainda sem valores. */
    static final int DIAS_REBUSCA = 45;

    /** Faixas de busca da API Sales: dias soltos com venda incompleta (juntando os seguidos) e a janela de sempre. */
    static List<LocalDate[]> faixasVendas(List<LocalDate> incompletos, LocalDate de, LocalDate ate) {
        List<LocalDate[]> out = new ArrayList<>();
        for (LocalDate d : incompletos) {
            if (!d.isBefore(de)) {
                continue;
            }
            LocalDate[] ult = out.isEmpty() ? null : out.get(out.size() - 1);
            if (ult != null && ult[1].plusDays(1).equals(d)) {
                ult[1] = d;
            } else {
                out.add(new LocalDate[]{d, d});
            }
        }
        out.add(new LocalDate[]{de, ate});
        return out;
    }

    /** Coleta tudo de todas as lojas que autorizaram o app (só uma coleta por vez). */
    public List<Resultado> coletar(LocalDate de, LocalDate ate) {
        return coletar(de, ate, true);
    }

    /** comVendas=false pula a API Sales (carga de histórico); true busca só os últimos DIAS_VENDAS dias. */
    public List<Resultado> coletar(LocalDate de, LocalDate ate, boolean comVendas) {
        return coletar(de, ate, comVendas, false);
    }

    /** todasVendas: busca as vendas do período inteiro (carga do histórico de vendas), não só os últimos dias. */
    public List<Resultado> coletar(LocalDate de, LocalDate ate, boolean comVendas, boolean todasVendas) {
        if (!rodando.compareAndSet(false, true)) {
            throw new IllegalStateException("Já tem uma coleta do Financeiro rodando");
        }
        try {
            List<Resultado> out = new ArrayList<>();
            for (FinanceiroIfoodClient.Loja l : cli.lojas()) {
                out.add(coletarLoja(l, de, ate, comVendas, todasVendas));
            }
            return out;
        } finally {
            rodando.set(false);
        }
    }

    /** Ids das lojas que autorizaram o app. */
    public List<String> merchantIds() {
        return cli.lojas().stream().map(FinanceiroIfoodClient.Loja::merchantId).toList();
    }

    /** Coleta só as lojas dadas (sem vendas); espera, até ~3 h, se já tiver outra coleta rodando. */
    public List<Resultado> coletarLojas(java.util.Collection<String> ids, LocalDate de, LocalDate ate)
            throws InterruptedException {
        for (int i = 0; !rodando.compareAndSet(false, true); i++) {
            if (i >= 180) {
                throw new IllegalStateException("Outra coleta do Financeiro não terminou");
            }
            Thread.sleep(60_000);
        }
        try {
            List<Resultado> out = new ArrayList<>();
            for (FinanceiroIfoodClient.Loja l : cli.lojas()) {
                if (ids.contains(l.merchantId())) {
                    out.add(coletarLoja(l, de, ate, false, false));
                }
            }
            return out;
        } finally {
            rodando.set(false);
        }
    }

    private Resultado coletarLoja(FinanceiroIfoodClient.Loja l, LocalDate de, LocalDate ate, boolean comVendas,
                                  boolean todasVendas) {
        String m = l.merchantId();
        try {
            int nv = 0, ne = 0;
            LocalDate deVendas = !todasVendas && !cli.homologacao() && ate.minusDays(DIAS_VENDAS - 1L).isAfter(de)
                    ? ate.minusDays(DIAS_VENDAS - 1L) : de;   // no teste a base é pequena: busca tudo
            if (comVendas) {
                for (LocalDate[] faixa : faixasVendas(repo.diasIncompletos(m, deVendas.minusDays(DIAS_REBUSCA), deVendas.minusDays(1)),
                        deVendas, ate)) {
                    for (JsonNode p : cli.vendas(m, faixa[0], faixa[1])) {
                        List<LeitorFinanceiro.Venda> v = LeitorFinanceiro.vendas(p);
                        repo.salvarVendas(m, v);
                        nv += v.size();
                    }
                }
            }
            List<LeitorFinanceiro.Repasse> r = List.of();
            List<LeitorFinanceiro.Antecipacao> a = List.of();
            if (!todasVendas) { // carga do histórico de vendas: só as vendas
                for (JsonNode p : cli.eventos(m, de, ate)) {
                    List<LeitorFinanceiro.Evento> e = LeitorFinanceiro.eventos(p);
                    repo.salvarEventos(m, e);
                    ne += e.size();
                }
                // repasse sai até ~30 dias depois da apuração: busca pagamentos até 40 dias depois do fim
                r = LeitorFinanceiro.repasses(cli.repasses(m, de, ate.plusDays(40)));
                repo.salvarRepasses(m, r);
                a = semErro404(() -> LeitorFinanceiro.antecipacoes(cli.antecipacoes(m, de, ate)));
                repo.salvarAntecipacoes(m, a);
            }
            repo.coletaOk(m, l.nome(), de, ate, OffsetDateTime.now(clock));
            return new Resultado(m, l.nome(), nv, ne, r.size(), a.size(), null);
        } catch (RuntimeException e) {
            log.warn("[financeiro] coleta de {} falhou: {}", m, e.getMessage());
            repo.coletaErro(m, l.nome(), mensagem(e));
            return new Resultado(m, l.nome(), 0, 0, 0, 0, mensagem(e));
        }
    }

    /** 404 na antecipação = a loja não tem plano de antecipação (não é erro). */
    private static <T> List<T> semErro404(java.util.function.Supplier<List<T>> f) {
        try {
            return f.get();
        } catch (IfoodException e) {
            if (e.getStatus() == 404) {
                return List.of();
            }
            throw e;
        }
    }

    /** Mensagem clara para a tela, conforme o status do iFood. */
    static String mensagem(RuntimeException e) {
        if (e instanceof IfoodException ie) {
            return switch (ie.getStatus()) {
                case 0 -> "Sem resposta do iFood (rede). Tente de novo em alguns minutos.";
                case 400 -> "O iFood recusou a consulta (período ou parâmetros inválidos).";
                case 401 -> "Credenciais do app Financeiro inválidas ou expiradas.";
                case 403 -> "A loja não autorizou o app Financeiro do iFood.";
                case 404 -> "Nada encontrado no iFood para esse período.";
                case 409 -> "Já existe um pedido igual em andamento no iFood.";
                case 429 -> "Limite de consultas do iFood atingido; tentei de novo e não deu. Aguarde alguns minutos.";
                default -> ie.getStatus() >= 500 ? "O iFood está instável (erro " + ie.getStatus() + "). Tente mais tarde."
                        : "Erro " + ie.getStatus() + " do iFood.";
            };
        }
        return e.getMessage();
    }

    // ------------------------------------------------------------------ resumo

    /** Tudo de uma loja no período, com totais e a conferência eventos x repasse. */
    public Map<String, Object> resumo(String merchantId, LocalDate de, LocalDate ate) {
        List<Map<String, Object>> vendas = repo.vendas(merchantId, de, ate);
        List<Map<String, Object>> eventos = repo.eventos(merchantId, de, ate);
        List<Map<String, Object>> repasses = repo.repasses(merchantId, de, ate);
        List<Map<String, Object>> antecip = repo.antecipacoes(merchantId, de, ate);

        Map<String, BigDecimal> t = new LinkedHashMap<>();
        for (String k : List.of("itens", "taxa_entrega", "taxa_servico", "beneficio_ifood", "beneficio_loja",
                "beneficio_outros", "comissao", "taxa_pagamento", "outros", "saldo")) {
            t.put(k, BigDecimal.ZERO);
        }
        int concluidas = 0, canceladas = 0;
        for (Map<String, Object> v : vendas) {
            String st = String.valueOf(v.get("status"));
            if (st.startsWith("CANCEL")) {
                canceladas++;
            } else {
                concluidas++;
            }
            t.replaceAll((k, soma) -> soma.add(v.get(k) instanceof BigDecimal b ? b : BigDecimal.ZERO));
        }
        Map<String, Object> totais = new LinkedHashMap<>(t);
        totais.put("vendas", vendas.size());
        totais.put("concluidas", concluidas);
        totais.put("canceladas", canceladas);
        BigDecimal bruto = t.get("itens").add(t.get("taxa_entrega"));
        totais.put("bruto", bruto);
        totais.put("taxa_efetiva", bruto.signum() == 0 ? null
                : BigDecimal.ONE.subtract(t.get("saldo").divide(bruto, 4, java.math.RoundingMode.HALF_UP)));

        // eventos agrupados por tipo
        Map<String, BigDecimal[]> porTipo = new LinkedHashMap<>();
        for (Map<String, Object> e : eventos) {
            String nome = String.valueOf(e.get("nome"));
            boolean imp = Boolean.TRUE.equals(e.get("impacto"));
            BigDecimal v = e.get("valor") instanceof BigDecimal b ? b : BigDecimal.ZERO;
            BigDecimal[] s = porTipo.computeIfAbsent(nome, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            s[imp ? 0 : 1] = s[imp ? 0 : 1].add(v);
        }
        List<Map<String, Object>> tipos = new ArrayList<>();
        porTipo.forEach((k, s) -> tipos.add(Map.of("nome", k, "comImpacto", s[0], "informativo", s[1])));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("merchantId", merchantId);
        out.put("de", de);
        out.put("ate", ate);
        out.put("totais", totais);
        out.put("vendas", vendas);
        out.put("eventos", eventos);
        out.put("eventosPorTipo", tipos);
        out.put("repasses", repasses);
        out.put("conferencia", conferencia(merchantId, repasses));
        out.put("antecipacoes", antecip);
        out.put("conciliacoes", repo.conciliacoes(merchantId));
        return out;
    }

    /** Para cada período de apuração: soma dos eventos com impacto x valor do repasse (com tolerância). */
    List<Map<String, Object>> conferencia(String merchantId, List<Map<String, Object>> repasses) {
        Map<String, Object[]> porPeriodo = new LinkedHashMap<>();
        for (Map<String, Object> r : repasses) {
            Object ini = r.get("apuracao_inicio");
            Object fim = r.get("apuracao_fim");
            String tipo = String.valueOf(r.get("tipo")).toUpperCase(Locale.ROOT);
            if (!(tipo.equals("REPASSE") || tipo.equals("BOLETO") || tipo.startsWith("REGISTRO"))) {
                continue;
            }
            BigDecimal v = r.get("valor") instanceof BigDecimal b ? b : BigDecimal.ZERO;
            Object[] p = porPeriodo.computeIfAbsent(ini + "|" + fim, k -> new Object[]{ini, fim, BigDecimal.ZERO});
            p[2] = ((BigDecimal) p[2]).add(v);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] p : porPeriodo.values()) {
            LocalDate ini = toDate(p[0]);
            LocalDate fim = toDate(p[1]);
            if (ini == null || fim == null) {
                continue;
            }
            BigDecimal eventos = repo.somaEventosComImpacto(merchantId, ini, fim);
            BigDecimal repasse = (BigDecimal) p[2];
            BigDecimal dif = eventos.subtract(repasse);
            BigDecimal tol = repasse.abs().multiply(TOLERANCIA).max(new BigDecimal("0.01"));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("inicio", ini);
            m.put("fim", fim);
            m.put("eventos", eventos);
            m.put("repasse", repasse);
            m.put("diferenca", dif);
            m.put("confere", dif.abs().compareTo(tol) <= 0);
            out.add(m);
        }
        return out;
    }

    private static LocalDate toDate(Object o) {
        if (o instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (o instanceof LocalDate d) {
            return d;
        }
        return o == null ? null : LocalDate.parse(o.toString().substring(0, 10));
    }

    // ------------------------------------------------------------- conciliação

    /** Pede o arquivo do mês. Só meses fechados (até 24 meses atrás). 409 = já pedido: reaproveita o requestId. */
    public FinanceiroIfoodRepository.Conciliacao pedirConciliacao(String merchantId, String competencia) {
        YearMonth c = YearMonth.parse(competencia);
        YearMonth atual = YearMonth.now(clock.withZone(java.time.ZoneId.of("America/Sao_Paulo")));
        if (!c.isBefore(atual)) {
            throw new IllegalArgumentException("O arquivo de conciliação só existe para meses já fechados.");
        }
        if (c.isBefore(atual.minusMonths(24))) {
            throw new IllegalArgumentException("O iFood só gera o arquivo dos últimos 24 meses.");
        }
        try {
            String req = cli.pedirConciliacao(merchantId, competencia);
            repo.conciliacaoPedida(merchantId, competencia, req);
        } catch (IfoodException e) {
            if (e.getStatus() != 409) {
                throw e;
            }
            String antigo = repo.conciliacao(merchantId, competencia).map(FinanceiroIfoodRepository.Conciliacao::requestId)
                    .orElse(null);
            repo.conciliacaoPedida(merchantId, competencia, antigo);
        }
        return atualizarConciliacao(merchantId, competencia);
    }

    /** Vê se o arquivo ficou pronto; se ficou, baixa, guarda e resume. A tela chama com espera crescente. */
    public FinanceiroIfoodRepository.Conciliacao atualizarConciliacao(String merchantId, String competencia) {
        try {
            String link = cli.linkConciliacao(merchantId, competencia);
            if (link != null && !link.isBlank()) {
                byte[] gz = baixar(link);
                Resumo r = resumirCsv(gz);
                repo.conciliacaoPronta(merchantId, competencia, gz, r.linhas(), r.totalComImpacto());
            }
        } catch (IfoodException e) {
            if (e.getStatus() != 404 && e.getStatus() != 202) {
                repo.conciliacaoErro(merchantId, competencia, mensagem(e));
            }
        } catch (IOException e) {
            repo.conciliacaoErro(merchantId, competencia, "Falha ao baixar o arquivo: " + e.getMessage());
        }
        return repo.conciliacao(merchantId, competencia).orElse(null);
    }

    private byte[] baixar(String link) throws IOException {
        try {
            HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(link)).timeout(Duration.ofSeconds(60))
                    .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() != 200) {
                throw new IOException("HTTP " + r.statusCode());
            }
            return r.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrompido", e);
        }
    }

    public record Resumo(int linhas, BigDecimal totalComImpacto, List<String> colunas) {
    }

    /** Lê o CSV (gz, ';'): conta as linhas e soma o valor das que têm impacto_no_repasse = SIM. */
    public static Resumo resumirCsv(byte[] gz) throws IOException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(new ByteArrayInputStream(gz)), StandardCharsets.UTF_8))) {
            String cab = in.readLine();
            if (cab == null) {
                return new Resumo(0, BigDecimal.ZERO, List.of());
            }
            List<String> cols = List.of(cab.replace("﻿", "").split(";", -1));
            int iImpacto = indice(cols, "impacto_no_repasse");
            int iValor = indice(cols, "valor");
            int linhas = 0;
            BigDecimal total = BigDecimal.ZERO;
            for (String l = in.readLine(); l != null; l = in.readLine()) {
                if (l.isBlank()) {
                    continue;
                }
                linhas++;
                String[] c = l.split(";", -1);
                if (iImpacto >= 0 && iValor >= 0 && c.length > Math.max(iImpacto, iValor)
                        && limpar(c[iImpacto]).equalsIgnoreCase("SIM")) {
                    total = total.add(numero(c[iValor]));
                }
            }
            return new Resumo(linhas, total, cols);
        }
    }

    private static int indice(List<String> cols, String parte) {
        for (int i = 0; i < cols.size(); i++) {
            String c = limpar(cols.get(i)).toLowerCase(Locale.ROOT);
            if (c.equals(parte) || (parte.equals("valor") && (c.equals("valor") || c.equals("valor_transacao")))) {
                return i;
            }
        }
        for (int i = 0; i < cols.size(); i++) {
            if (limpar(cols.get(i)).toLowerCase(Locale.ROOT).startsWith(parte)) {
                return i;
            }
        }
        return -1;
    }

    private static String limpar(String s) {
        return s == null ? "" : s.trim().replace("\"", "");
    }

    private static BigDecimal numero(String s) {
        String t = limpar(s);
        if (t.isEmpty()) {
            return BigDecimal.ZERO;
        }
        if (t.contains(",")) {
            t = t.replace(".", "").replace(",", ".");
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** O CSV descompactado, para a pessoa baixar. */
    public byte[] csvConciliacao(String merchantId, String competencia) throws IOException {
        byte[] gz = repo.arquivoConciliacao(merchantId, competencia)
                .orElseThrow(() -> new IllegalArgumentException("Arquivo ainda não está pronto"));
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            return in.readAllBytes();
        }
    }
}
