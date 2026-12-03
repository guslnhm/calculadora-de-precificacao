package com.precificacao.precificacao.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.precificacao.precificacao.ifood.IfoodException;
import com.precificacao.precificacao.ifood.IfoodHttp;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodClient;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Chamada crua ao módulo Financial do iFood com o app próprio (IFOOD_FIN_CLIENT_ID / IFOOD_FIN_CLIENT_SECRET), para
 * conferência. Só a equipe; só caminhos do Financial e do Merchant. Por padrão manda x-request-homologation: true.
 */
@RestController
@RequestMapping("/painel/ifood-fin")
public class IfoodFinanceiroTesteController {

    private final FinanceiroIfoodClient cli;

    public IfoodFinanceiroTesteController(FinanceiroIfoodClient cli) {
        this.cli = cli;
    }

    public record PedidoPost(String caminho, Object corpo, Boolean homologacao) {
    }

    /** GET num caminho do iFood, ex.: /merchant/v1.0/merchants ou /financial/v3.0/merchants/{id}/sales?... */
    @GetMapping("/teste")
    public ResponseEntity<Map<String, Object>> get(HttpServletRequest http, @RequestParam String caminho,
                                                   @RequestParam(defaultValue = "true") boolean homologacao) {
        IfoodFinanceiroController.exigirEquipe(http);
        return chamar("GET", caminho, null, homologacao);
    }

    /** POST de leitura (ex.: pedir o arquivo de conciliação sob demanda). */
    @PostMapping("/teste")
    public ResponseEntity<Map<String, Object>> post(HttpServletRequest http, @RequestBody PedidoPost req) {
        IfoodFinanceiroController.exigirEquipe(http);
        if (req.caminho() == null || !req.caminho().startsWith("/financial/")) {
            return ResponseEntity.badRequest().body(Map.of("erro", "POST só em /financial/"));
        }
        return chamar("POST", req.caminho(), req.corpo() == null ? Map.of() : req.corpo(),
                req.homologacao() == null || req.homologacao());
    }

    private ResponseEntity<Map<String, Object>> chamar(String metodo, String caminho, Object corpo, boolean homolog) {
        if (!cli.configurado()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erro", "IFOOD_FIN_CLIENT_ID / IFOOD_FIN_CLIENT_SECRET não configuradas"));
        }
        if (caminho == null || caminho.contains("..")
                || !(caminho.startsWith("/financial/") || caminho.startsWith("/merchant/"))) {
            return ResponseEntity.badRequest().body(Map.of("erro", "Caminho precisa começar com /financial/ ou /merchant/"));
        }
        IfoodHttp h = cli.http(homolog);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("caminho", caminho);
        out.put("homologacao", homolog);
        try {
            JsonNode r = h.enviar(metodo, caminho, null, corpo);
            out.put("status", 200);
            out.put("resposta", r);
        } catch (IfoodException e) {
            out.put("status", e.getStatus());
            out.put("erro", e.getMessage());
            out.put("corpo", e.getCorpo());
        }
        return ResponseEntity.ok(out);
    }
}
