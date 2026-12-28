package com.precificacao.precificacao.cardapio;

import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Linha;
import com.precificacao.precificacao.cardapio.CardapioRepository.Estado;
import com.precificacao.precificacao.cardapio.CardapioRepository.Pausa;
import com.precificacao.precificacao.cardapio.MensagensItens.Mudancas;
import com.precificacao.precificacao.cardapio.MensagensItens.Retorno;
import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.monitor.EnvioWhatsapp;
import com.precificacao.precificacao.monitor.GrupoWhatsappRepository;
import com.precificacao.precificacao.monitor.MonitorModelos.Grupo;
import com.precificacao.precificacao.monitor.MonitorModelos.LojaMerchant;
import com.precificacao.precificacao.monitor.MonitorProperties;
import com.precificacao.precificacao.monitor.MonitorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Monitor de itens pausados. O iFood não avisa quando um item é pausado, então de tempos em tempos
 * o cardápio de cada loja é relido e comparado com a leitura anterior.
 *
 * - item UNAVAILABLE → "pausado"; categoria UNAVAILABLE → "categoria" (uma linha só na mensagem);
 *   item disponível mas em /unsellableItems → "não vendável"; complemento UNAVAILABLE → "pausado".
 * - o que já estava pausado na 1ª leitura fica registrado, mas não gera alerta;
 * - com a loja fechada só registra; se ela abrir com a pausa ainda ativa, aí avisa;
 * - mudanças feitas pela própria tela (modo silencioso) ficam no histórico, mas não viram alerta.
 */
@Service
public class MonitorItensService {

    private static final Logger log = LoggerFactory.getLogger(MonitorItensService.class);

    private final ItensProperties cfg;
    private final MonitorProperties monitorCfg;
    private final LeitorCardapio leitor;
    private final CardapioRepository repo;
    private final MonitorRepository monitorRepo;
    private final GrupoWhatsappRepository grupos;
    private final EnvioWhatsapp envio;
    private final Clock clock;
    private final ZoneId zona;
    private final ItensTop top;

    public MonitorItensService(ItensProperties cfg, MonitorProperties monitorCfg, LeitorCardapio leitor,
                               CardapioRepository repo, MonitorRepository monitorRepo, GrupoWhatsappRepository grupos,
                               EnvioWhatsapp envio, Clock clock, IfoodProperties ifood) {
        this(cfg, monitorCfg, leitor, repo, monitorRepo, grupos, envio, clock, ifood, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public MonitorItensService(ItensProperties cfg, MonitorProperties monitorCfg, LeitorCardapio leitor,
                               CardapioRepository repo, MonitorRepository monitorRepo, GrupoWhatsappRepository grupos,
                               EnvioWhatsapp envio, Clock clock, IfoodProperties ifood, ItensTop top) {
        this.top = top;
        this.cfg = cfg;
        this.monitorCfg = monitorCfg;
        this.leitor = leitor;
        this.repo = repo;
        this.monitorRepo = monitorRepo;
        this.grupos = grupos;
        this.envio = envio;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    public boolean ligado() {
        return monitorCfg.ativo() && cfg.ativo();
    }

    /** Relê o cardápio de todas as lojas, registra as mudanças e avisa os grupos. */
    public List<Mudancas> ciclo() {
        List<String> ids = monitorRepo.lojasAtivas().stream().map(LojaMerchant::merchantId).toList();
        Map<String, Object> lidos = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, cfg.workers()));
        try {
            Map<String, Future<Cardapio>> futuros = new LinkedHashMap<>();
            ids.forEach(id -> futuros.put(id, pool.submit(() -> leitor.ler(id))));
            for (var e : futuros.entrySet()) {
                try {
                    lidos.put(e.getKey(), e.getValue().get());
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    lidos.put(e.getKey(), causa);
                }
            }
        } finally {
            pool.shutdown();
        }
        List<Mudancas> mudancas = new ArrayList<>();
        for (var e : lidos.entrySet()) {
            if (e.getValue() instanceof Cardapio c) {
                repo.salvarCardapio(c);
                Mudancas m = registrar(e.getKey(), c, false);
                if (!m.vazia()) {
                    mudancas.add(m);
                }
            } else {
                Throwable t = (Throwable) e.getValue();
                log.warn("Cardápio de {} não lido: {}", e.getKey(), t.getMessage());
                repo.erroLeitura(e.getKey(), t.getMessage(), agora());
            }
        }
        despachar(mudancas);
        return mudancas;
    }

    /** Lê uma loja agora (botão "Atualizar" da tela) e avisa o grupo se achar pausa nova. */
    public Cardapio lerLoja(String merchantId) {
        Cardapio c;
        try {
            c = leitor.ler(merchantId);
        } catch (RuntimeException e) {
            repo.erroLeitura(merchantId, e.getMessage(), agora());
            throw e;
        }
        repo.salvarCardapio(c);
        Mudancas m = registrar(merchantId, c, false);
        if (!m.vazia()) {
            despachar(List.of(m));
        }
        return c;
    }

    /**
     * Compara o cardápio com o estado salvo e registra pausas/retornos.
     * silencioso=true: mudança feita pela própria tela; registra sem avisar ninguém.
     */
    public synchronized Mudancas registrar(String merchantId, Cardapio c, boolean silencioso) {
        OffsetDateTime agora = agora();
        String loja = monitorRepo.nomesDasLojas().getOrDefault(merchantId, merchantId);
        Map<String, Estado> antes = repo.estados(merchantId);
        boolean primeiraLeitura = antes.isEmpty();

        Map<String, Linha> atuais = new LinkedHashMap<>();
        for (Linha l : CardapioModelos.linhas(c, cfg.complementos(), cfg.categoriasIgnoradas())) {
            atuais.putIfAbsent(l.chave(), l);
        }

        List<Linha> salvar = new ArrayList<>();
        Map<String, String> problemas = new HashMap<>();
        Map<String, OffsetDateTime> desde = new HashMap<>();
        List<Retorno> voltaram = new ArrayList<>();

        for (Linha l : atuais.values()) {
            String problema = l.problema(cfg.alertarNaoVendavel());
            String detalhe = "NAO_VENDAVEL".equals(problema) ? l.naoVendavel() : null;
            problemas.put(l.chave(), problema);
            Estado velho = antes.get(l.chave());

            if (velho == null) {
                desde.put(l.chave(), agora);
                salvar.add(l);
                if (problema != null) {
                    repo.abrirPausa(l, problema, detalhe, agora, primeiraLeitura || silencioso, false);
                }
                continue;
            }

            boolean mudou = !Objects.equals(velho.status(), l.status())
                    || !Objects.equals(velho.statusCategoria(), l.statusCategoria())
                    || !Objects.equals(velho.naoVendavel(), l.naoVendavel())
                    || precoDiferente(velho.preco(), l.preco())
                    || !Objects.equals(velho.nome(), l.nome())
                    || !Objects.equals(velho.categoria(), l.categoria())
                    || !Objects.equals(velho.problema(), problema);
            desde.put(l.chave(), Objects.equals(velho.problema(), problema) ? velho.desde() : agora);
            if (mudou) {
                salvar.add(l);
            }
            if (!Objects.equals(velho.problema(), problema)) {
                if (velho.problema() != null && problema != null) {
                    repo.atualizarPausa(merchantId, l.chave(), problema, detalhe);
                } else if (problema != null) {
                    repo.abrirPausa(l, problema, detalhe, agora, silencioso, false);
                } else {
                    repo.fecharPausa(merchantId, l.chave(), agora, "VOLTOU")
                            .filter(p -> p.avisado() && !silencioso)
                            .ifPresent(p -> voltaram.add(new Retorno(p, agora)));
                }
            }
        }

        Set<String> removidos = new LinkedHashSet<>(antes.keySet());
        removidos.removeAll(atuais.keySet());
        removidos.forEach(chave -> repo.fecharPausa(merchantId, chave, agora, "REMOVIDO"));
        repo.salvarEstados(salvar, problemas, desde, agora);
        repo.apagarEstados(merchantId, removidos);

        List<Pausa> avisar = List.of();
        if (!silencioso && (!cfg.somenteComLojaAberta() || lojaAberta(merchantId))) {
            avisar = repo.pausasPendentes(merchantId);
            repo.marcarAvisadas(avisar.stream().map(Pausa::id).toList());
        }
        return new Mudancas(merchantId, loja, avisar, voltaram, obrigatorios(c, avisar));
    }

    /** Complementos pausados que deixaram algum item sem poder ser pedido (grupo obrigatório sem opção suficiente). */
    static List<MensagensItens.Obrigatorio> obrigatorios(Cardapio c, List<Pausa> pausas) {
        List<MensagensItens.Obrigatorio> out = new ArrayList<>();
        Map<String, List<CardapioModelos.UsoObrigatorio>> usos = null;
        for (Pausa p : pausas) {
            if (!CardapioModelos.COMPLEMENTO.equals(p.tipo()) || !"PAUSADO".equals(p.problema())) {
                continue;
            }
            if (usos == null) {
                usos = CardapioModelos.usosObrigatorios(c);
            }
            // só quando trava: o grupo obrigatório ficou sem opção e o item não pode ser pedido
            List<CardapioModelos.UsoObrigatorio> u = usos.getOrDefault(p.catalogId() + "|" + p.entidadeId(), List.of())
                    .stream().filter(CardapioModelos.UsoObrigatorio::bloqueado).toList();
            if (!u.isEmpty()) {
                out.add(new MensagensItens.Obrigatorio(p, u));
            }
        }
        return out;
    }

    /** Uma mensagem por grupo, juntando todas as lojas dele. */
    void despachar(List<Mudancas> mudancas) {
        if (mudancas.isEmpty()) {
            return;
        }
        // complemento obrigatório pausado: avisa na hora, mesmo com o aviso geral desligado (trava o pedido do item)
        if (cfg.avisarObrigatorios()) {
            enviarPorGrupo(mudancas, "itens-obrigatorio", MensagensItens::mensagemObrigatorios);
        }
        Map<Long, MensagensItens.Campeao> campeoes = campeoes(mudancas);
        Set<String> todosItens = new java.util.HashSet<>();
        for (Mudancas m : mudancas) {
            if (ModoAvisoItens.TODOS.equals(modo(m.merchantId()))) {
                todosItens.add(m.merchantId());
            }
        }
        // modo "só campeões": item do top 5 pausado gera o alerta sério; os outros itens ficam para o resumo do dia
        List<Mudancas> soCampeoes = mudancas.stream().filter(m -> !todosItens.contains(m.merchantId())).toList();
        if (soCampeoes.stream().flatMap(m -> m.pausados().stream()).anyMatch(p -> campeoes.containsKey(p.id()))) {
            enviarPorGrupo(soCampeoes, "itens-campeao", lista -> MensagensItens.mensagemCampeoes(lista.stream()
                    .flatMap(m -> m.pausados().stream()).map(p -> campeoes.get(p.id())).filter(Objects::nonNull)
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new))));
        }
        // modo "todos os itens": qualquer item pausado, com o indicador de top 5
        List<Mudancas> todas = mudancas.stream()
                .filter(m -> todosItens.contains(m.merchantId()) && !m.pausados().isEmpty()).toList();
        if (!todas.isEmpty()) {
            List<Grupo> gs = grupos.listar(true);
            if (todas.stream().allMatch(m -> GrupoWhatsappRepository.gruposDaLoja(gs, m.merchantId()).isEmpty())) {
                log.warn("[itens sem grupo] {}", MensagensItens.mensagem(todas, false, zona, agora()));
            }
            enviarPorGrupo(todas, "itens", lista -> MensagensItens.mensagemTodos(lista, campeoes, zona, agora()));
        }
    }

    /** Modo de aviso da loja (só campeões ou todos os itens); sem a tabela de modos, o padrão da configuração. */
    String modo(String merchantId) {
        String padrao = cfg.avisarPausas() ? ModoAvisoItens.TODOS : ModoAvisoItens.CAMPEOES;
        if (modos == null) {
            return padrao;
        }
        try {
            return modos.modo(merchantId);
        } catch (RuntimeException e) {
            log.warn("Modo de aviso de {} não lido: {}", merchantId, e.getMessage());
            return padrao;
        }
    }

    private ModoAvisoItens modos;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setModos(ModoAvisoItens modos) {
        this.modos = modos;
    }

    /** Pausas (item pausado ou categoria inteira) de itens que estão no top 5 de vendas da loja, por id da pausa. */
    Map<Long, MensagensItens.Campeao> campeoes(List<Mudancas> mudancas) {
        Map<Long, MensagensItens.Campeao> out = new LinkedHashMap<>();
        if (top == null) {
            return out;
        }
        for (Mudancas m : mudancas) {
            for (Pausa p : m.pausados()) {
                if (!CardapioModelos.ITEM.equals(p.tipo()) || !("PAUSADO".equals(p.problema()) || "CATEGORIA".equals(p.problema()))) {
                    continue;
                }
                try {
                    top.doItem(p.merchantId(), p.nome()).ifPresent(t -> out.put(p.id(), new MensagensItens.Campeao(m.loja(), p, t)));
                } catch (RuntimeException e) {
                    log.warn("Top de itens de {} não lido: {}", p.merchantId(), e.getMessage());
                }
            }
        }
        return out;
    }

    private void enviarPorGrupo(List<Mudancas> mudancas, String tipo,
                                java.util.function.Function<List<Mudancas>, String> montar) {
        List<Grupo> todos = grupos.listar(true);
        Map<Long, List<Mudancas>> porGrupo = new LinkedHashMap<>();
        Map<Long, Grupo> grupoPorId = new HashMap<>();
        for (Mudancas m : mudancas) {
            for (Grupo g : GrupoWhatsappRepository.gruposDaLoja(todos, m.merchantId())) {
                porGrupo.computeIfAbsent(g.id(), k -> new ArrayList<>()).add(m);
                grupoPorId.put(g.id(), g);
            }
        }
        porGrupo.forEach((id, lista) -> {
            String texto = montar.apply(lista);
            if (!texto.isBlank()) {
                envio.enviar(tipo, grupoPorId.get(id), texto);
            }
        });
    }

    // ------------------------------------------------------------- resumo do início do dia

    /** Já passou do horário do resumo e ele ainda não saiu hoje? */
    public boolean resumoPendente() {
        String h = cfg.resumoHorario();
        if (!ligado() || h == null || h.isBlank()) {
            return false;
        }
        OffsetDateTime agora = agora();
        OffsetDateTime alvo = agora.atZoneSameInstant(zona).toLocalDate().atTime(java.time.LocalTime.parse(h))
                .atZone(zona).toOffsetDateTime();
        if (agora.isBefore(alvo)) {
            return false;
        }
        OffsetDateTime ultimo = monitorRepo.ultimoEnvio("itens-resumo");
        return ultimo == null || ultimo.isBefore(alvo);
    }

    /** Uma mensagem por grupo com os itens pausados agora em cada loja. Grupo sem nada pausado não recebe. */
    public synchronized Map<String, String> enviarResumo() {
        List<Pausa> abertas = repo.pausasAbertas();
        Map<String, String> nomes = monitorRepo.nomesDasLojas();
        Map<String, List<Pausa>> porLoja = new LinkedHashMap<>();
        for (Pausa p : abertas) {
            porLoja.computeIfAbsent(p.merchantId(), k -> new ArrayList<>()).add(p);
        }
        // campeões de venda (top 5) entre as pausas abertas: o resumo fala só deles e conta o resto
        Map<Long, MensagensItens.Campeao> campeoesAbertos = campeoes(porLoja.entrySet().stream()
                .map(e -> new Mudancas(e.getKey(), nomes.getOrDefault(e.getKey(), e.getKey()), e.getValue(), List.of()))
                .toList());
        List<Grupo> todos = grupos.listar(true);
        Map<String, String> enviados = new LinkedHashMap<>();
        for (Grupo g : todos) {
            Map<String, List<Pausa>> doGrupo = new LinkedHashMap<>();
            porLoja.forEach((m, lista) -> {
                if (GrupoWhatsappRepository.gruposDaLoja(todos, m).stream().anyMatch(x -> x.id() == g.id())) {
                    doGrupo.put(nomes.getOrDefault(m, m), lista);
                }
            });
            if (doGrupo.isEmpty()) {
                continue;
            }
            Set<String> comTodos = new java.util.HashSet<>();
            porLoja.keySet().forEach(m -> {
                if (doGrupo.containsKey(nomes.getOrDefault(m, m)) && ModoAvisoItens.TODOS.equals(modo(m))) {
                    comTodos.add(nomes.getOrDefault(m, m));
                }
            });
            String texto = MensagensItens.resumoDoDia(doGrupo, campeoesAbertos, comTodos, zona, agora());
            envio.enviar("itens-resumo", g, texto);
            enviados.put(g.nome(), texto);
        }
        if (enviados.isEmpty()) {
            // registra para não tentar de novo hoje
            monitorRepo.registrarEnvio("itens-resumo", null, null, List.of(), "(nenhum item pausado)", "SOMBRA", null, agora());
        }
        // o que entrou no resumo não é avisado de novo quando a loja abrir
        repo.marcarAvisadas(abertas.stream().map(Pausa::id).toList());
        return enviados;
    }

    /** Loja aberta = alguma operação OK ou com restrição. Sem leitura de status, considera aberta. */
    boolean lojaAberta(String merchantId) {
        var status = monitorRepo.statusAtual().entrySet().stream()
                .filter(e -> e.getKey().merchantId().equals(merchantId))
                .map(e -> e.getValue().estado())
                .toList();
        return status.isEmpty() || status.stream().anyMatch(s -> "OK".equals(s) || "WARNING".equals(s));
    }

    private static boolean precoDiferente(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a != b;
        }
        return a.compareTo(b) != 0;
    }

    private OffsetDateTime agora() {
        return OffsetDateTime.now(clock);
    }
}
