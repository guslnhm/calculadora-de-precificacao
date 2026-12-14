package com.precificacao.precificacao.painel.selosuper;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository;
import com.precificacao.precificacao.painel.PainelRepository;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.painel.selosuper.SeloSuperRegras.Farol;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Selo Super do iFood por loja: nível registrado pela equipe (o oficial só existe no Portal do Parceiro) e a previsão
 * do próximo nível, como a página do Super calcula: 3 indicadores (avaliações, cancelamentos, pedidos com chamados),
 * do dia 1 do mês retrasado até ontem, sobre todos os pedidos (concluídos e cancelados). Para entrar no programa a loja
 * precisa de 180 pedidos e 40 avaliações nos 3 meses. O nível final é o pior dos 3 indicadores.
 *
 * Fontes: pedidos, cancelamentos e chamados pela API Sales (ifood_fin_venda, classificadas por SuperVenda); nota e
 * avaliações pela API de avaliações do iFood. Chamados são um teto (a API não traz o tipo da reclamação).
 */
@Service
public class SeloSuperService {

    public record Criterio(String id, String nome, BigDecimal valor, String unidade, BigDecimal meta, String regra,
                           Farol farol, String fonte, String detalhe, Integer nivel) {
    }

    public record NivelRegistrado(LocalDate competencia, int nivel, String registradoPor, OffsetDateTime registradoEm) {
    }

    /** Um pedido que conta (ou pode contar) para o Super. */
    public record PedidoSuper(String pedido, OffsetDateTime hora, String quando, String motivo, BigDecimal valor,
                              boolean cancelamento, boolean chamado) {
    }

    public record LojaSuper(String chave, String nome, Integer nivel, LocalDate competenciaNivel, boolean nivelEmDia,
                            List<NivelRegistrado> historico, LocalDate proximaAtualizacao, long diasParaAtualizacao,
                            LocalDate janelaInicio, LocalDate janelaFim, List<Criterio> criterios, Farol situacao,
                            Integer nivelPrevisto, boolean elegivel, List<PedidoSuper> pedidos, int classificando,
                            String avaliacoesStatus, OffsetDateTime avaliacoesEm) {
    }

    public record Carteira(LocalDate competenciaVigente, LocalDate proximaAtualizacao, long diasParaAtualizacao,
                           LocalDate janelaInicio, LocalDate janelaFim, List<LojaSuper> lojas,
                           Map<String, Integer> avaliacoes) {
    }

    /** Contagem da janela pela API Sales: todos os pedidos, cancelamentos do Super, chamados (teto). */
    record Contagem(int total, int cancelamentos, int chamados) {
    }

    private final PainelService painel;
    private final PainelRepository painelRepo;
    private final FinanceiroIfoodRepository financeiro;
    private final SeloSuperRepository repo;
    private final Clock clock;
    private final ZoneId zona;

    public SeloSuperService(PainelService painel, PainelRepository painelRepo, FinanceiroIfoodRepository financeiro,
                            SeloSuperRepository repo, Clock clock, IfoodProperties ifood) {
        this.painel = painel;
        this.painelRepo = painelRepo;
        this.financeiro = financeiro;
        this.repo = repo;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    LocalDate hoje() {
        return LocalDate.now(clock.withZone(zona));
    }

    public LojaSuper loja(String chave) {
        String nome = painel.opcoesLojas().stream().filter(o -> o.chave().equals(chave)).map(PainelService.OpcaoLoja::nome)
                .findFirst().orElse(chave);
        return calcular(Map.of(chave, nome), true).get(0);
    }

    public Carteira carteira() {
        Set<String> inativas = painelRepo.lojasInativas();
        Map<String, String> lojas = new LinkedHashMap<>();
        for (PainelService.OpcaoLoja o : painel.opcoesLojas()) {
            if (PainelService.IFOOD.equals(o.plataforma()) && !o.chave().startsWith("99:") && !inativas.contains(o.chave())) {
                lojas.put(o.chave(), o.nome());
            }
        }
        List<LojaSuper> out = calcular(lojas, false);
        Map<String, Integer> av = new LinkedHashMap<>();
        repo.avaliacoes().values().forEach(a -> av.merge(a.status(), 1, Integer::sum));
        LocalDate hoje = hoje();
        LocalDate prox = SeloSuperRegras.proximaAtualizacao(hoje);
        return new Carteira(SeloSuperRegras.competenciaVigente(hoje), prox, ChronoUnit.DAYS.between(hoje, prox),
                SeloSuperRegras.inicioJanela(hoje), hoje.minusDays(1), out, av);
    }

    public void salvarNivel(String chave, LocalDate competencia, Integer nivel, String usuario) {
        if (competencia.getDayOfMonth() != SeloSuperRegras.DIA_ATUALIZACAO) {
            throw new IllegalArgumentException("A competência é sempre um dia 10");
        }
        if (nivel != null && (nivel < 1 || nivel > 5)) {
            throw new IllegalArgumentException("Nível vai de 1 a 5");
        }
        repo.salvarNivel(chave, competencia, nivel, usuario);
    }

    List<LojaSuper> calcular(Map<String, String> lojas, boolean detalhes) {
        LocalDate hoje = hoje();
        LocalDate fim = hoje.minusDays(1);
        LocalDate ini = SeloSuperRegras.inicioJanela(hoje);
        LocalDate prox = SeloSuperRegras.proximaAtualizacao(hoje);
        LocalDate vigente = SeloSuperRegras.competenciaVigente(hoje);

        List<String> merchants = lojas.keySet().stream().filter(c -> c.matches("[0-9a-fA-F-]{36}")).toList();
        Map<String, int[]> contagens = merchants.isEmpty() ? Map.of()
                : financeiro.contagemSuper(lojas.size() == 1 ? merchants : null, ini, fim);
        Map<String, List<SeloSuperRepository.Nivel>> niveis = repo.niveis(hoje);
        Map<String, SeloSuperRepository.Avaliacao> avaliacoes = repo.avaliacoes();
        Map<String, String> motivos = detalhes ? repo.motivosPorCodigo() : Map.of();

        List<LojaSuper> out = new ArrayList<>();
        for (Map.Entry<String, String> e : lojas.entrySet()) {
            String chave = e.getKey();
            int[] n = contagens.get(chave);
            Contagem c = n == null || n[0] == 0 ? null : new Contagem(n[0], n[1], n[2]);
            int classificando = n == null ? 0 : n[3];
            SeloSuperRepository.Avaliacao av = avaliacoes.get(chave);
            List<Criterio> cs = criterios(c, av);
            List<SeloSuperRepository.Nivel> ns = niveis.getOrDefault(chave, List.of());
            SeloSuperRepository.Nivel atual = ns.isEmpty() ? null : ns.get(0);
            List<NivelRegistrado> hist = detalhes
                    ? ns.stream().limit(12).map(x -> new NivelRegistrado(x.competencia(), x.nivel(), x.registradoPor(), x.registradoEm())).toList()
                    : List.of();
            List<PedidoSuper> pedidos = detalhes && c != null
                    ? financeiro.pedidosSuper(chave, ini, fim).stream().map(p -> pedido(p, motivos)).toList()
                    : List.of();
            boolean elegivel = cs.stream().filter(x -> "REQ".equals(x.regra())).allMatch(x -> x.farol() != Farol.VERMELHO);
            out.add(new LojaSuper(chave, e.getValue(), atual == null ? null : atual.nivel(),
                    atual == null ? null : atual.competencia(), atual != null && !atual.competencia().isBefore(vigente),
                    hist, prox, ChronoUnit.DAYS.between(hoje, prox), ini, fim, cs,
                    SeloSuperRegras.pior(cs.stream().map(Criterio::farol).toList()), nivelPrevisto(cs), elegivel, pedidos,
                    classificando, av == null ? null : av.status(), av == null ? null : av.atualizadoEm()));
        }
        return out;
    }

    static PedidoSuper pedido(FinanceiroIfoodRepository.PedidoSuper p, Map<String, String> motivos) {
        String cod = p.codigo() == null ? "" : p.codigo();
        String motivo = motivos.get(cod);
        if (motivo == null) {
            motivo = SeloSuperRegras.motivoCodigo(cod);
        }
        String quando = !p.entregue() ? "antes da entrega"
                : p.cancelado() ? "depois da entrega, cancelado inteiro" : "depois da entrega, reembolso parcial";
        return new PedidoSuper(p.pedido(), p.hora(), quando, motivo, p.valor(), p.cancelamento(), p.chamado());
    }

    /** Nível que a loja teria hoje: o pior dos 3 indicadores (o de chamados é pelo teto); null sem dado ou fora do programa. */
    static Integer nivelPrevisto(List<Criterio> cs) {
        Integer pior = null;
        for (Criterio c : cs) {
            if ("REQ".equals(c.regra())) {
                if (c.farol() == Farol.VERMELHO) {
                    return null;
                }
                continue;
            }
            if (c.nivel() == null) {
                return null;
            }
            pior = pior == null ? c.nivel() : Math.min(pior, c.nivel());
        }
        return pior;
    }

    static List<Criterio> criterios(Contagem c, SeloSuperRepository.Avaliacao av) {
        List<Criterio> cs = new ArrayList<>();
        boolean temAv = av != null && "OK".equals(av.status());

        // requisitos para entrar no programa
        Integer pedidos = c == null ? null : c.total();
        cs.add(new Criterio("pedidos", "Pedidos nos 3 meses", pedidos == null ? null : BigDecimal.valueOf(pedidos), "pedidos",
                BigDecimal.valueOf(SeloSuperRegras.MIN_PEDIDOS), "REQ", SeloSuperRegras.requisito(pedidos, SeloSuperRegras.MIN_PEDIDOS),
                c == null ? null : "API de vendas iFood", c == null ? "sem vendas da API no período" : "concluídos e cancelados",
                null));
        Integer total = temAv ? av.total() : null;
        cs.add(new Criterio("avaliacoes", "Avaliações recebidas", total == null ? null : BigDecimal.valueOf(total), "avaliacoes",
                BigDecimal.valueOf(SeloSuperRegras.MIN_AVALIACOES), "REQ", SeloSuperRegras.requisito(total, SeloSuperRegras.MIN_AVALIACOES),
                temAv ? "API de avaliações iFood" : null, semAvaliacao(av), null));

        // os 3 indicadores
        BigDecimal nota = temAv ? av.nota() : null;
        cs.add(new Criterio("nota", "Avaliações (nota média)", nota, "nota", SeloSuperRegras.MIN_NOTA, "MIN",
                SeloSuperRegras.nota(nota), temAv ? "API de avaliações iFood" : null, semAvaliacao(av),
                SeloSuperRegras.nivelNota(nota)));

        BigDecimal canc = c == null ? null : SeloSuperRegras.taxa(c.cancelamentos(), c.total());
        cs.add(new Criterio("cancelamento", "Cancelamentos", canc, "pct", SeloSuperRegras.MAX_CANCELAMENTO, "MAX",
                SeloSuperRegras.maximo(canc, SeloSuperRegras.MAX_CANCELAMENTO), c == null ? null : "API de vendas iFood",
                c == null ? "sem vendas da API no período"
                        : c.cancelamentos() + " de " + c.total() + " pedidos, por problema da loja",
                SeloSuperRegras.nivelCancelamento(canc)));

        BigDecimal cham = c == null ? null : SeloSuperRegras.taxa(c.chamados(), c.total());
        Farol fCham = SeloSuperRegras.maximo(cham, SeloSuperRegras.MAX_ERROS);
        String dCham;
        if (c == null) {
            dCham = "sem vendas da API no período";
        } else if (fCham == Farol.VERMELHO) {
            // é teto: acima da meta não quer dizer fora; só o Portal confirma
            fCham = Farol.AMARELO;
            dCham = "até " + c.chamados() + " de " + c.total() + " pedidos; o teto passou da meta, confira no Portal";
        } else {
            dCham = "até " + c.chamados() + " de " + c.total() + " pedidos (estimativa pelo teto; o Portal costuma mostrar menos)";
        }
        cs.add(new Criterio("chamados", "Pedidos com chamados", cham, "pct", SeloSuperRegras.MAX_ERROS, "MAX", fCham,
                c == null ? null : "API de vendas iFood (teto)", dCham, SeloSuperRegras.nivelChamados(cham)));
        return cs;
    }

    private static String semAvaliacao(SeloSuperRepository.Avaliacao av) {
        if (av == null) {
            return "ainda não lido da API de avaliações";
        }
        return switch (av.status()) {
            case "OK" -> null;
            case "SEM_ACESSO" -> "a loja ainda não autorizou o app de avaliações (módulo Review)";
            default -> "falha ao ler as avaliações: " + (av.detalhe() == null ? av.status() : av.detalhe());
        };
    }
}
