package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.painel.rqs.RqsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** RQS da 99 (Painel › RQS 99). Só a equipe: o mentorado não passa em /painel/rqs no AuthTokenFilter. */
@RestController
@RequestMapping("/painel/rqs")
public class RqsController {

    private final RqsService rqs;

    public RqsController(RqsService rqs) {
        this.rqs = rqs;
    }

    @GetMapping
    public RqsService.Carteira carteira() {
        return rqs.carteira();
    }

    @GetMapping("/lojas/{shopId}")
    public RqsService.Detalhe detalhe(@PathVariable String shopId) {
        return rqs.detalhe(shopId);
    }

    @PostMapping("/lojas/{shopId}/leituras")
    public RqsService.Leitura leitura(@PathVariable String shopId, @RequestBody RqsService.LeituraRequest req, HttpServletRequest http) {
        return rqs.salvarLeitura(shopId, req, usuario(http));
    }

    public record MesRequest(BigDecimal nota, String vantagens) {
    }

    @PutMapping("/lojas/{shopId}/meses/{mes}")
    public Map<String, Object> mes(@PathVariable String shopId,
                                   @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate mes,
                                   @RequestBody MesRequest req) {
        rqs.salvarMes(shopId, mes, req.nota(), req.vantagens());
        return Map.of("ok", true);
    }

    @GetMapping("/campanhas")
    public List<RqsService.Campanha> campanhas() {
        return rqs.campanhas();
    }

    @PutMapping("/campanhas")
    public List<RqsService.Campanha> salvarCampanhas(@RequestBody List<RqsService.CampanhaRequest> cs) {
        return rqs.salvarCampanhas(cs);
    }

    /** Manda agora o resumo do corte para o grupo Admin (o automático é no dia 24, às 15h). */
    @PostMapping("/resumo")
    public Map<String, Object> resumo() {
        return Map.of("texto", rqs.resumoMensal());
    }

    private static String usuario(HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        Object u = s != null ? s.nome() : http.getAttribute("usuarioNome");
        return u == null ? null : u.toString();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }
}
