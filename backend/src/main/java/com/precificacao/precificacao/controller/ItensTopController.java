package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.cardapio.ItensTop;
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

import java.util.List;
import java.util.Map;

/**
 * Top 5 itens mais vendidos de cada loja do iFood (lidos do Portal do Parceiro). Só a equipe: o mentorado não passa
 * em /painel/itens-top no AuthTokenFilter.
 */
@RestController
@RequestMapping("/painel/itens-top")
public class ItensTopController {

    private final ItensTop top;

    public ItensTopController(ItensTop top) {
        this.top = top;
    }

    @GetMapping
    public List<ItensTop.Loja> lojas() {
        return top.lojas();
    }

    /** Body: {"inicio":"2026-11-23","fim":"2026-12-22","itens":[{"nome":"X-Bacon","quantidade":412,"valor":14380.00}, …]} */
    @PutMapping("/{merchantId}")
    public ItensTop.Loja salvar(@PathVariable String merchantId, @RequestBody ItensTop.Leitura req, HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        Object u = s != null ? s.nome() : http.getAttribute("usuarioNome");
        return top.salvar(merchantId, req, u == null ? null : u.toString());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }
}
