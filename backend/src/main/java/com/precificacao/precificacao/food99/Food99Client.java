package com.precificacao.precificacao.food99;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Chamadas à 99Food Open Platform que usamos (só leitura):
 * - token do financeiro (/v3/auth/authtoken/signIn, app_id + app_secret; vale ~6h);
 * - lojas vinculadas ao app (/v1/shop/shop/list, com assinatura MD5);
 * - link de autorização para o restaurante vincular a loja (/v1/auth/authorizationpage/getUrl);
 * - lançamentos do financeiro por dia (/v3/finance/finance/getShopBillDetail, paginado, até 200 por página).
 * Toda resposta vem como {errno, errmsg, data}; errno diferente de 0 vira Food99Exception.
 */
@Component
public class Food99Client {

    static final String TOKEN = "/v3/auth/authtoken/signIn";
    static final String LOJAS = "/v1/shop/shop/list";
    static final String AUTORIZADAS = "/v3/auth/authorization/getAuthorizedShops";
    static final String LINK_AUTORIZACAO = "/v1/auth/authorizationpage/getUrl";
    static final String EXTRATO = "/v3/finance/finance/getShopBillDetail";
    static final DateTimeFormatter DATA = DateTimeFormatter.BASIC_ISO_DATE;

    public record Loja(String shopId, String appShopId, String nome, boolean vinculada) {
    }

    public record Pagina(List<JsonNode> itens, int totalPaginas) {
    }

    private final Food99Properties props;
    private final Food99Api api;
    private final Clock clock;
    private String token;
    private Instant renovarEm = Instant.EPOCH;

    public Food99Client(Food99Properties props, Food99Api api, Clock clock) {
        this.props = props;
        this.api = api;
        this.clock = clock;
    }

    public boolean configurado() {
        return props.configurado();
    }

    // ------------------------------------------------------------------ chamadas

    /**
     * Lojas do app. A lista de vinculadas (v1 shop/list, em "shop_list") é a base: todas ali estão vinculadas e ela
     * vem completa numa página só. Os nomes vêm da lista de autorizadas (v3 getAuthorizedShops, até 15 por página),
     * página a página e sem derrubar a coleta se uma página falhar (com 18 lojas a 2ª página falhava e as lojas
     * ficavam sem nome). Loja que só aparece na v3 entra com o bound_flag dela.
     */
    public List<Loja> lojas() {
        Map<String, Loja> porId = new LinkedHashMap<>();
        RuntimeException erroV1 = null;
        try {
            for (Loja l : paginar(LOJAS, 100, s -> new Loja(s.path("shop_id").asText(), texto(s, "app_shop_id"),
                    texto(s, "shop_name"), !s.has("bound_flag") || s.path("bound_flag").asInt(0) == 1), false)) {
                porId.put(l.shopId(), l);
            }
        } catch (RuntimeException e) {
            erroV1 = e;
        }
        List<Loja> v3 = paginar(AUTORIZADAS, 15, s -> new Loja(s.path("shop_id").asText(), texto(s, "app_shop_id"),
                texto(s, "shop_name"), s.path("bound_flag").asInt(0) == 1), true);
        if (porId.isEmpty() && v3.isEmpty() && erroV1 != null) {
            throw erroV1;
        }
        for (Loja n : v3) {
            Loja b = porId.get(n.shopId());
            porId.put(n.shopId(), b == null ? n : new Loja(b.shopId(), b.appShopId() != null ? b.appShopId() : n.appShopId(),
                    n.nome() != null ? n.nome() : b.nome(), b.vinculada()));
        }
        return new ArrayList<>(porId.values());
    }

    /** @param tolerante se true, uma página com erro encerra a leitura e devolve o que já veio, em vez de falhar */
    private List<Loja> paginar(String caminho, int tamanho, java.util.function.Function<JsonNode, Loja> ler,
                               boolean tolerante) {
        List<Loja> out = new ArrayList<>();
        int pagina = 1;
        int paginas;
        do {
            if (pagina > 1) {
                try {
                    Thread.sleep(1100); // limite de chamadas por segundo da 99
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("app_id", appId());
            p.put("page_no", pagina);
            p.put("page_size", tamanho);
            p.put("timestamp", clock.instant().getEpochSecond());
            p.put("sign", assinar(p, props.appSecret()));
            JsonNode d;
            try {
                d = dados(api.post(caminho, p, null), caminho);
            } catch (RuntimeException e) {
                if (!tolerante) {
                    throw e;
                }
                break;
            }
            JsonNode lista = d.has("shops") ? d.path("shops") : d.path("shop_list");
            lista.forEach(s -> out.add(ler.apply(s)));
            if (d.has("total_page")) {
                paginas = d.path("total_page").asInt(1);
            } else {
                int total = d.path("total").asInt(d.path("total_cnt").asInt(lista.size()));
                paginas = Math.max(1, (total + tamanho - 1) / tamanho);
            }
            pagina++;
        } while (pagina <= paginas && pagina <= 50);
        return out;
    }

    private static String texto(JsonNode s, String campo) {
        String v = s.path(campo).asText("");
        return v.isBlank() ? null : v;
    }

    /**
     * Diagnóstico: respostas cruas da 99 para a lista de lojas vinculadas (v1) e autorizadas (v3), sem os telefones
     * das lojas. Só para a equipe conferir o formato quando a coleta não acha as lojas.
     */
    public Map<String, Object> diagnostico() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String caminho : List.of(LOJAS, AUTORIZADAS)) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("app_id", appId());
            p.put("page_no", 1);
            p.put("page_size", caminho.equals(LOJAS) ? 100 : 15);
            p.put("timestamp", clock.instant().getEpochSecond());
            p.put("sign", assinar(p, props.appSecret()));
            try {
                JsonNode r = api.post(caminho, p, null).deepCopy();
                r.findParents("shop_phone").forEach(n -> ((com.fasterxml.jackson.databind.node.ObjectNode) n).remove("shop_phone"));
                out.put(caminho, r);
            } catch (RuntimeException e) {
                out.put(caminho, "erro: " + e.getMessage());
            }
        }
        return out;
    }

    public String linkAutorizacao() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("app_id", appId());
        return dados(api.post(LINK_AUTORIZACAO, p, null), LINK_AUTORIZACAO).path("url").asText();
    }

    /** Uma página dos lançamentos do financeiro de uma loja (acceptor_code = app_shop_id) no período. */
    public Pagina extrato(String acceptorCode, LocalDate de, LocalDate ate, int pagina) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("acceptor_code", acceptorCode);
        p.put("page_no", pagina);
        p.put("page_size", 200);
        p.put("start_date", de.format(DATA));
        p.put("end_date", ate.format(DATA));
        JsonNode resp;
        try {
            resp = api.post(EXTRATO, p, token(false));
            verificar(resp, EXTRATO);
        } catch (Food99Exception e) {
            // token vencido/recusado: refaz uma vez
            resp = api.post(EXTRATO, p, token(true));
        }
        JsonNode d = dados(resp, EXTRATO);
        List<JsonNode> itens = new ArrayList<>();
        d.path("data").forEach(itens::add);
        return new Pagina(itens, d.path("total_page").asInt(1));
    }

    // ------------------------------------------------------------------ token

    synchronized String token(boolean forcar) {
        if (forcar || token == null || !clock.instant().isBefore(renovarEm)) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("retailer", props.appId().strip());
            p.put("secret", props.appSecret().strip());
            JsonNode r = api.post(TOKEN, p, null);
            JsonNode d = r.has("data") && r.path("data").has("accessToken") ? r.path("data") : r;
            if (r.has("errno") && r.path("errno").asInt() != 0 || !d.hasNonNull("accessToken")) {
                throw new Food99Exception(r.path("errno").asInt(-1), "Token do financeiro da 99Food recusado: "
                        + r.path("errmsg").asText("sem accessToken na resposta"));
            }
            token = d.path("accessToken").asText();
            long validade = d.path("expiresIn").asLong(3600);
            renovarEm = clock.instant().plusSeconds(Math.max(60, validade - 600));
        }
        return token;
    }

    // ------------------------------------------------------------------ apoio

    private Object appId() {
        if (!configurado()) {
            throw new Food99Exception(0, "Credenciais da 99Food não configuradas (FOOD99_APP_ID e FOOD99_APP_SECRET)");
        }
        String id = props.appId().strip();
        return id.matches("\\d+") ? new BigInteger(id) : id;
    }

    static void verificar(JsonNode r, String caminho) {
        if (r.has("errno") && r.path("errno").asInt() != 0) {
            throw new Food99Exception(r.path("errno").asInt(), "99Food recusou " + caminho + ": errno "
                    + r.path("errno").asInt() + " — " + r.path("errmsg").asText(""));
        }
    }

    static JsonNode dados(JsonNode r, String caminho) {
        verificar(r, caminho);
        return r.has("data") ? r.path("data") : r;
    }

    /**
     * Assinatura da 99Food: parâmetros não vazios (sem o próprio sign) em ordem alfabética, "k=v" unidos por "&",
     * com o app_secret no fim; MD5 em hexadecimal minúsculo.
     */
    static String assinar(Map<String, Object> params, String secret) {
        String base = new TreeMap<>(params).entrySet().stream()
                .filter(e -> !e.getKey().equals("sign") && e.getValue() != null && !String.valueOf(e.getValue()).isEmpty())
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&")) + secret;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(base.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
