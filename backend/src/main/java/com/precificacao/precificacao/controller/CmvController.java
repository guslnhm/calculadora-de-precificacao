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

    public CmvController(CmvService service) {
        this.service = service;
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

    public record PrecosRequest(List<Long> itemIds) {
    }

    /** Atualiza com o preço atual do iFood os itens pedidos (itemIds vazio/nulo = todos com alerta). */
    @PostMapping("/lojas/{lojaId}/atualizar-precos")
    public Map<String, Object> atualizarPrecos(@PathVariable long lojaId, @RequestBody(required = false) PrecosRequest req,
                                               HttpServletRequest http) {
        exigirLoja(http, lojaId);
        List<Long> ids = req == null || req.itemIds() == null || req.itemIds().isEmpty() ? null : req.itemIds();
        int n = service.atualizarPrecos(lojaId, ids);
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
