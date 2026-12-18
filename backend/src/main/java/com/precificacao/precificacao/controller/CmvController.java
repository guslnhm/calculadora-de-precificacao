package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.cmv.CmvHistorico;
import com.precificacao.precificacao.cmv.CmvService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Controle de CMV por loja (tela "CMV"). */
@RestController
@RequestMapping("/cmv")
public class CmvController {

    private final CmvService service;
    private final com.precificacao.precificacao.cmv.CmvImportacao importacao;
    private final com.precificacao.precificacao.cmv.CmvPlanilha planilha;
    private final com.precificacao.precificacao.service.ItemService itens;

    public CmvController(CmvService service, com.precificacao.precificacao.cmv.CmvImportacao importacao,
                         com.precificacao.precificacao.cmv.CmvPlanilha planilha,
                         com.precificacao.precificacao.service.ItemService itens) {
        this.service = service;
        this.importacao = importacao;
        this.planilha = planilha;
        this.itens = itens;
    }

    public record SalvarPlanilhaRequest(List<com.precificacao.precificacao.cmv.CmvPlanilha.Decisao> linhas) {
    }

    /** Lê a planilha de custos e sugere o item de cada linha (nada é gravado). */
    @PostMapping("/lojas/{lojaId}/planilha")
    public com.precificacao.precificacao.cmv.CmvPlanilha.Previa lerPlanilha(@PathVariable long lojaId,
            @org.springframework.web.bind.annotation.RequestParam("arquivo") org.springframework.web.multipart.MultipartFile arquivo,
            HttpServletRequest http) throws java.io.IOException {
        exigirLoja(http, lojaId);
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Envie a planilha (.xlsx)");
        }
        try (java.io.InputStream in = arquivo.getInputStream()) {
            return planilha.ler(lojaId, in);
        }
    }

    @PostMapping("/lojas/{lojaId}/planilha/salvar")
    public Map<String, Object> salvarPlanilha(@PathVariable long lojaId, @RequestBody SalvarPlanilhaRequest req,
                                              HttpServletRequest http) {
        exigirLoja(http, lojaId);
        var r = planilha.salvar(lojaId, req.linhas() == null ? List.of() : req.linhas());
        return Map.of("resultado", r, "loja", service.loja(lojaId));
    }

    /** Planilha modelo com os itens da loja (A = nome, B = CMV a preencher, C = código). */
    @GetMapping("/lojas/{lojaId}/planilha-modelo")
    public ResponseEntity<byte[]> modelo(@PathVariable long lojaId, HttpServletRequest http) {
        exigirLoja(http, lojaId);
        byte[] xlsx = itens.planilhaCustos(lojaId);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"custos-loja-" + lojaId + ".xlsx\"")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(xlsx);
    }

    /** chaves = os itens escolhidos (nome normalizado, como a prévia devolve). */
    public record ImportarRequest(List<String> chaves) {
    }

    /** Loja nova: itens do cardápio do iFood (unidade principal) para escolher o que importar. Só equipe. */
    @GetMapping("/lojas/{lojaId}/cardapio-ifood")
    public com.precificacao.precificacao.cmv.CmvImportacao.Previa cardapioIfood(@PathVariable long lojaId, HttpServletRequest http) {
        exigirEquipe(http);
        return importacao.previa(lojaId);
    }

    @PostMapping("/lojas/{lojaId}/importar-ifood")
    public Map<String, Object> importar(@PathVariable long lojaId, @RequestBody ImportarRequest req, HttpServletRequest http) {
        exigirEquipe(http);
        Object u = http.getAttribute("usuarioNome");
        int n = importacao.importar(lojaId, req.chaves() == null ? List.of() : req.chaves(), u == null ? null : u.toString());
        return Map.of("criados", n, "loja", service.loja(lojaId));
    }

    private void exigirEquipe(HttpServletRequest http) {
        if (permitidas(http) != null) {
            throw new SecurityException("Só a consultoria importa o cardápio");
        }
    }

    public record CmvRequest(BigDecimal cmv) {
    }

    public record ComercializadoRequest(boolean valor) {
    }

    public record NovoItemRequest(String nome, BigDecimal cmv, BigDecimal precoIfood) {
    }

    @GetMapping("/lojas")
    public List<CmvService.LojaResumo> lojas(HttpServletRequest http) {
        return service.lojas(permitidas(http));
    }

    @GetMapping("/lojas/{lojaId}")
    public CmvService.LojaCmv loja(@PathVariable long lojaId, HttpServletRequest http) {
        exigirLoja(http, lojaId);
        return service.loja(lojaId);
    }

    @PostMapping("/lojas/{lojaId}/itens")
    public CmvService.LojaCmv novoItem(@PathVariable long lojaId, @RequestBody NovoItemRequest req, HttpServletRequest http) {
        exigirLoja(http, lojaId);
        service.novoItem(lojaId, req.nome(), req.cmv(), req.precoIfood());
        return service.loja(lojaId);
    }

    @PutMapping("/itens/{itemId}/cmv")
    public Map<String, Object> cmv(@PathVariable long itemId, @RequestBody CmvRequest req, HttpServletRequest http) {
        long loja = service.lojaDoItem(itemId);
        exigirLoja(http, loja);
        service.salvarCmv(itemId, req.cmv());
        return Map.of("ok", true);
    }

    @PutMapping("/itens/{itemId}/comercializado")
    public Map<String, Object> comercializado(@PathVariable long itemId, @RequestBody ComercializadoRequest req,
                                              HttpServletRequest http) {
        exigirLoja(http, service.lojaDoItem(itemId));
        service.comercializado(itemId, req.valor());
        return Map.of("ok", true);
    }

    /** itemIds vazio = todos com alerta; merchantId vazio = todas as unidades. */
    public record PrecosRequest(List<Long> itemIds, String merchantId) {
    }

    /** Atualiza com o preço atual do iFood os itens pedidos (itemIds vazio/nulo = todos com alerta). */
    @PostMapping("/lojas/{lojaId}/atualizar-precos")
    public Map<String, Object> atualizarPrecos(@PathVariable long lojaId, @RequestBody(required = false) PrecosRequest req,
                                               HttpServletRequest http) {
        exigirLoja(http, lojaId);
        List<Long> ids = req == null || req.itemIds() == null || req.itemIds().isEmpty() ? null : req.itemIds();
        String unidade = req == null || req.merchantId() == null || req.merchantId().isBlank() ? null : req.merchantId();
        int n = service.atualizarPrecos(lojaId, ids, unidade);
        return Map.of("atualizados", n, "loja", service.loja(lojaId));
    }

    @GetMapping("/itens/{itemId}/historico")
    public List<CmvHistorico.Mudanca> historico(@PathVariable long itemId, HttpServletRequest http) {
        exigirLoja(http, service.lojaDoItem(itemId));
        return service.historico(itemId);
    }

    /** null = todas (equipe). Mentorado: as lojas da calculadora ligadas às unidades do iFood dele. */
    Collection<Long> permitidas(HttpServletRequest http) {
        com.precificacao.precificacao.acesso.Sessao s = com.precificacao.precificacao.acesso.Sessao.de(http);
        if (s == null || !s.mentorado()) {
            return null;
        }
        return service.lojasDasChaves(s.lojas());
    }

    private void exigirLoja(HttpServletRequest http, long lojaId) {
        Collection<Long> p = permitidas(http);
        if (p != null && !p.contains(lojaId)) {
            throw new SecurityException("Sem acesso a esta loja");
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> recusado(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", "RECUSADO", "mensagem", e.getMessage()));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> semAcesso(SecurityException e) {
        return ResponseEntity.status(403).body(Map.of("erro", "SEM_ACESSO", "mensagem", e.getMessage()));
    }
}
