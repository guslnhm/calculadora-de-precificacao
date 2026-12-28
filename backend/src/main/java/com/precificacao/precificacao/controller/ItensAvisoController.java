package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.cardapio.ModoAvisoItens;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Modo do aviso de item pausado no WhatsApp, por loja: só campeões de venda (top 5) ou todos os itens. Só a equipe:
 * o mentorado não passa em /painel/itens-aviso no AuthTokenFilter.
 */
@RestController
@RequestMapping("/painel/itens-aviso")
public class ItensAvisoController {

    private final ModoAvisoItens modos;

    public ItensAvisoController(ModoAvisoItens modos) {
        this.modos = modos;
    }

    @GetMapping
    public Map<String, Object> lojas() {
        return Map.of("padrao", modos.padrao(), "lojas", modos.lojas());
    }

    public record Escolha(String modo) {
    }

    /** Body: {"modo":"CAMPEOES"} ou {"modo":"TODOS"} */
    @PutMapping("/{merchantId}")
    public ModoAvisoItens.Loja salvar(@PathVariable String merchantId, @RequestBody Escolha req, HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        Object u = s != null ? s.nome() : http.getAttribute("usuarioNome");
        return modos.salvar(merchantId, req == null ? null : req.modo(), u == null ? null : u.toString());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }
}
