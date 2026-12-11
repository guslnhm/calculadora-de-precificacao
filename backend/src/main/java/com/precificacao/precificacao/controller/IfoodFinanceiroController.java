package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.AcessoException;
import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.ifood.IfoodException;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/** Financeiro iFood (módulo Financial): coleta, resumo por loja, CSVs e arquivo de conciliação. Só a equipe. */
@RestController
@RequestMapping("/painel/ifood-fin")
public class IfoodFinanceiroController {

    private final FinanceiroIfoodService service;
    private final com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository repo;

    public IfoodFinanceiroController(FinanceiroIfoodService service,
                                     com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository repo) {
        this.service = service;
        this.repo = repo;
    }

    static void exigirEquipe(HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        if (s == null || s.mentorado()) {
            throw new AcessoException(HttpStatus.FORBIDDEN, "Sem permissão");
        }
    }

    @GetMapping("/situacao")
    public Map<String, Object> situacao(HttpServletRequest http) {
        exigirEquipe(http);
        return service.situacao();
    }

    /** Coleta em segundo plano (vendas, eventos, repasses e antecipações de todas as lojas do app). */
    @PostMapping("/coletar")
    public Map<String, Object> coletar(HttpServletRequest http,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
                                       @RequestParam(defaultValue = "true") boolean vendas,
                                       @RequestParam(defaultValue = "false") boolean todasVendas) {
        exigirEquipe(http);
        exigirConfigurado();
        if (de.isAfter(ate) || ChronoUnit.DAYS.between(de, ate) > 120) {
            throw AcessoException.invalido("Período inválido (máximo 120 dias)");
        }
        Thread t = new Thread(() -> {
            try {
                service.coletar(de, ate, vendas, todasVendas);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(IfoodFinanceiroController.class)
                        .warn("[financeiro] coleta falhou: {}", e.getMessage());
            }
        }, "ifood-financeiro-coleta");
        t.setDaemon(true);
        t.start();
        return Map.of("iniciada", true);
    }

    /** Venda como a API Sales devolveu (equipe; para conferir campos que ainda não usamos). */
    @GetMapping(value = "/venda", produces = "application/json")
    public String venda(HttpServletRequest http, @RequestParam String merchantId, @RequestParam String saleId) {
        exigirEquipe(http);
        return repo.jsonVenda(merchantId, saleId)
                .orElseThrow(() -> new AcessoException(org.springframework.http.HttpStatus.NOT_FOUND, "Venda não encontrada"));
    }

    @GetMapping("/resumo")
    public Map<String, Object> resumo(HttpServletRequest http, @RequestParam String merchantId,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        exigirEquipe(http);
        return service.resumo(merchantId, de, ate);
    }

    /** Vendas ou eventos do período em CSV (ponto e vírgula, vírgula decimal, abre direto no Excel). */
    @GetMapping("/csv")
    public ResponseEntity<byte[]> csv(HttpServletRequest http, @RequestParam String merchantId,
                                      @RequestParam String tipo,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        exigirEquipe(http);
        Map<String, Object> r = service.resumo(merchantId, de, ate);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> linhas = (List<Map<String, Object>>) r.get(switch (tipo) {
            case "vendas" -> "vendas";
            case "eventos" -> "eventos";
            case "repasses" -> "repasses";
            default -> throw AcessoException.invalido("tipo deve ser vendas, eventos ou repasses");
        });
        return arquivo(paraCsv(linhas), tipo + "-" + de + "-a-" + ate + ".csv");
    }

    static byte[] paraCsv(List<Map<String, Object>> linhas) {
        StringBuilder sb = new StringBuilder("﻿");
        if (!linhas.isEmpty()) {
            sb.append(String.join(";", linhas.get(0).keySet())).append("\r\n");
            for (Map<String, Object> l : linhas) {
                boolean primeiro = true;
                for (Object v : l.values()) {
                    if (!primeiro) {
                        sb.append(';');
                    }
                    primeiro = false;
                    if (v instanceof BigDecimal b) {
                        sb.append(b.toPlainString().replace('.', ','));
                    } else if (v != null) {
                        String s = v.toString();
                        sb.append(s.contains(";") || s.contains("\"") || s.contains("\n")
                                ? "\"" + s.replace("\"", "\"\"") + "\"" : s);
                    }
                }
                sb.append("\r\n");
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static ResponseEntity<byte[]> arquivo(byte[] corpo, String nome) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header("Content-Disposition", "attachment; filename=\"" + nome + "\"")
                .body(corpo);
    }

    public record PedidoConciliacao(String merchantId, String competencia) {
    }

    @PostMapping("/conciliacao")
    public FinanceiroIfoodRepository.Conciliacao pedirConciliacao(HttpServletRequest http,
                                                                  @RequestBody PedidoConciliacao req) {
        exigirEquipe(http);
        exigirConfigurado();
        return service.pedirConciliacao(req.merchantId(), req.competencia());
    }

    @PostMapping("/conciliacao/atualizar")
    public FinanceiroIfoodRepository.Conciliacao atualizarConciliacao(HttpServletRequest http,
                                                                      @RequestBody PedidoConciliacao req) {
        exigirEquipe(http);
        exigirConfigurado();
        return service.atualizarConciliacao(req.merchantId(), req.competencia());
    }

    @GetMapping("/conciliacao.csv")
    public ResponseEntity<byte[]> baixarConciliacao(HttpServletRequest http, @RequestParam String merchantId,
                                                    @RequestParam String competencia) throws IOException {
        exigirEquipe(http);
        return arquivo(service.csvConciliacao(merchantId, competencia), "conciliacao-" + competencia + ".csv");
    }

    private void exigirConfigurado() {
        if (!service.configurado()) {
            throw new AcessoException(HttpStatus.SERVICE_UNAVAILABLE,
                    "App Financeiro do iFood não configurado (IFOOD_FIN_CLIENT_ID / IFOOD_FIN_CLIENT_SECRET)");
        }
    }

    @ExceptionHandler(IfoodException.class)
    public ResponseEntity<Map<String, Object>> erroIfood(IfoodException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("erro", e.getMessage(),
                "status", e.getStatus()));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, Object>> erroRequisicao(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", String.valueOf(e.getMessage())));
    }
}
