package com.precificacao.precificacao.painel;

import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;
import com.precificacao.precificacao.painel.PainelRepository.SemanaAcomp;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Novos mentorados: as 8 semanas depois de uma alteração de cardápio, contra as 4 semanas antes (só iFood).
 * Semanas de 7 dias contadas a partir do dia da alteração (como a análise manual da equipe). A loja também é
 * comparada com a carteira inteira nas mesmas datas, para separar o efeito do cardápio do movimento do mês.
 * Visitas e conversão não vêm pela API: são lançadas do Portal, semana a semana.
 */
@Service
public class NovosMentorados {

    static final int SEMANAS = 8;
    static final BigDecimal META_CONVERSAO = new BigDecimal("0.15");
    static final BigDecimal LIMITE_EFEITO = new BigDecimal("5");
    /** Variação da semana antes contra o começo das 4 semanas que caracteriza queda ou alta prévia. */
    static final BigDecimal LIMITE_TENDENCIA = new BigDecimal("30");
    static final List<String> DECISOES = List.of("MANTER", "AJUSTAR", "ALINHAR");

    private final PainelRepository repo;
    private final PainelService painel;

    public NovosMentorados(PainelRepository repo, PainelService painel) {
        this.repo = repo;
        this.painel = painel;
    }

    public record Janela(String rotulo, LocalDate inicio, LocalDate fim, int dias, boolean completa,
                         BigDecimal pedidos, BigDecimal faturamento, BigDecimal ticket, BigDecimal novosClientes,
                         BigDecimal cancelamentos, BigDecimal tempoEntrega, Integer visitas, BigDecimal conversao,
                         String decisao, String anotacao, String atualizadoPor) {
    }

    public record Leitura(String tipo, String titulo, String texto) {
    }

    public record Alerta(String tipo, String texto) {
    }

    public record DiaSemana(String dia, BigDecimal antes, BigDecimal depois) {
    }

    public record Carteira(BigDecimal antes, BigDecimal depois, BigDecimal variacao) {
    }

    public record Resumo(String chave, String nome, LocalDate semanaMarcada, LocalDate dia, boolean diaInformado,
                         int semanaAtual, int diasNaSemana, boolean encerrado, String status,
                         BigDecimal variacaoFaturamento, BigDecimal variacaoCarteira, List<Alerta> alertas,
                         String tendenciaAntes, BigDecimal variacaoAntes, BigDecimal variacaoSemanaAntes) {
    }

    public record Detalhe(Resumo resumo, LocalDate ultimoDia, List<Leitura> leituras, Janela antes, Janela semanaAntes,
                          Janela depois, Carteira carteira, List<Janela> semanasAntes, List<Janela> semanas,
                          List<Janela> meses, List<DiaSemana> diaSemana) {
    }

    // ------------------------------------------------------------------ lista

    /** Lojas do iFood com alteração de cardápio nas últimas 8 semanas (ou, com encerradas, nas últimas 26). */
    public List<Resumo> lista(boolean encerradas) {
        LocalDate hoje = painel.hoje();
        LocalDate desde = hoje.minusWeeks(encerradas ? 26 : SEMANAS).minusDays(7);
        Map<String, LocalDate> ultimas = repo.ultimasAlteracoesCardapio(hoje);
        Map<String, LocalDate> dias = repo.diasAlteracao();
        Map<String, String[]> nomes = painel.nomes();
        List<Resumo> out = new ArrayList<>();
        ultimas.forEach((chave, semana) -> {
            if (!ehMerchant(chave) || semana.isBefore(desde)) {
                return;
            }
            LocalDate dia = dias.getOrDefault(chave + "|" + semana, semana);
            Calculo c = calcular(chave, semana, dia, dias.containsKey(chave + "|" + semana), nomes, false);
            if (c.resumo.encerrado() == encerradas) {
                out.add(c.resumo);
            }
        });
        out.sort(Comparator.comparingInt(NovosMentorados::prioridade).thenComparing(Resumo::dia, Comparator.reverseOrder()));
        return out;
    }

    static int prioridade(Resumo r) {
        boolean atencao = r.alertas().stream().anyMatch(a -> !"INFO".equals(a.tipo()));
        return switch (r.status()) {
            case "NEGATIVO" -> 0;
            case "AGUARDANDO" -> atencao ? 1 : 3;
            case "NEUTRO", "RECUPERANDO" -> atencao ? 1 : 4;
            default -> atencao ? 2 : 5;
        };
    }

    // ---------------------------------------------------------------- detalhe

    /** Acompanhamento da loja; semana = segunda-feira da alteração (null: a última marcada). */
    public Detalhe detalhe(String chave, LocalDate semana) {
        LocalDate hoje = painel.hoje();
        if (semana == null) {
            semana = repo.ultimasAlteracoesCardapio(hoje).get(chave);
        }
        if (semana == null) {
            throw new IllegalArgumentException("Esta loja não tem alteração de cardápio marcada");
        }
        Map<String, LocalDate> dias = repo.diasAlteracao();
        String k = chave + "|" + semana;
        return calcular(chave, semana, dias.getOrDefault(k, semana), dias.containsKey(k), painel.nomes(), true).detalhe;
    }

    public void salvarDia(String chave, LocalDate semana, LocalDate dia, String usuario) {
        if (semana == null || dia == null) {
            throw new IllegalArgumentException("Informe a semana e o dia da alteração");
        }
        LocalDate seg = semana.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (dia.isBefore(seg) || dia.isAfter(seg.plusDays(6))) {
            throw new IllegalArgumentException("O dia precisa estar na semana marcada (" + seg + " a " + seg.plusDays(6) + ")");
        }
        repo.salvarDiaAlteracao(chave, seg, dia, usuario);
    }

    public void salvarSemana(String chave, LocalDate inicio, Integer visitas, BigDecimal conversao, boolean mudaPortal,
                             String decisao, String anotacao, boolean mudaDecisao, String usuario) {
        if (inicio == null) {
            throw new IllegalArgumentException("Informe a semana");
        }
        if (visitas != null && visitas < 0) {
            throw new IllegalArgumentException("Visitas não pode ser negativo");
        }
        if (conversao != null && (conversao.signum() < 0 || conversao.compareTo(BigDecimal.ONE) > 0)) {
            throw new IllegalArgumentException("Conversão entre 0% e 100%");
        }
        if (decisao != null && !decisao.isBlank() && !DECISOES.contains(decisao)) {
            throw new IllegalArgumentException("Decisão inválida");
        }
        String nota = anotacao == null || anotacao.isBlank() ? null : anotacao.strip();
        if (nota != null && nota.length() > 1000) {
            throw new IllegalArgumentException("Anotação com no máximo 1000 caracteres");
        }
        repo.salvarSemanaAcomp(chave, inicio, visitas, conversao, mudaPortal,
                decisao == null || decisao.isBlank() ? null : decisao, nota, mudaDecisao, usuario);
    }

    // ------------------------------------------------------------------ cálculo

    private record Calculo(Resumo resumo, Detalhe detalhe) {
    }

    private Calculo calcular(String chave, LocalDate semana, LocalDate alt, boolean diaInformado,
                             Map<String, String[]> nomes, boolean completo) {
        LocalDate hoje = painel.hoje();
        LocalDate ultimo = hoje.minusDays(1); // os dados do iFood chegam no dia seguinte
        LocalDate de = alt.minusDays(28);
        LocalDate ate = alt.plusDays(7L * SEMANAS - 1);
        Map<LocalDate, LinhaDia> dias = new HashMap<>();
        for (LinhaDia d : repo.dias(chave, de, ate.isAfter(ultimo) ? ultimo : ate)) {
            dias.put(d.dia(), d);
        }
        Map<LocalDate, SemanaAcomp> manuais = repo.semanasAcomp(chave);

        Janela antes4 = janela("Média 4 semanas antes", alt.minusDays(28), alt.minusDays(1), dias, ultimo, null, 4);
        Janela semAntes = janela("Semana antes", alt.minusDays(7), alt.minusDays(1), dias, ultimo, manuais.get(alt.minusDays(7)), 1);
        // conversão "antes": média das semanas antes que tiverem conversão lançada
        List<SemanaAcomp> convAntes = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            SemanaAcomp m = manuais.get(alt.minusDays(7L * i));
            if (m != null && m.conversao() != null) {
                convAntes.add(m);
            }
        }
        if (!convAntes.isEmpty()) {
            antes4 = comConversao(antes4, media(convAntes.stream().map(SemanaAcomp::conversao).toList()),
                    convAntes.stream().allMatch(m -> m.visitas() != null)
                            ? (int) Math.round(convAntes.stream().mapToInt(SemanaAcomp::visitas).average().orElse(0)) : null);
        }

        List<Janela> semanas = new ArrayList<>();
        int semanaAtual = 0;
        int diasNaSemana = 0;
        for (int k = 1; k <= SEMANAS; k++) {
            LocalDate ini = alt.plusDays(7L * (k - 1));
            if (ini.isAfter(ultimo)) {
                if (semanaAtual == 0) {
                    semanaAtual = k;
                    diasNaSemana = 0;
                }
                break;
            }
            Janela j = janela("Semana " + k, ini, ini.plusDays(6), dias, ultimo, manuais.get(ini), 1);
            semanas.add(j);
            if (!j.completa()) {
                semanaAtual = k;
                diasNaSemana = j.dias();
            }
        }
        boolean encerrado = semanas.size() == SEMANAS && semanas.get(SEMANAS - 1).completa();
        if (semanaAtual == 0) {
            semanaAtual = encerrado ? SEMANAS + 1 : semanas.size() + 1;
        }
        List<Janela> completas = semanas.stream().filter(Janela::completa).toList();
        Janela depois = completas.isEmpty() ? null : mediaSemanas(completas);

        // carteira: todas as lojas do iFood menos esta, mesmas datas
        Carteira carteira = null;
        BigDecimal varLoja = null;
        BigDecimal varCart = null;
        if (depois != null && antes4.faturamento() != null && antes4.faturamento().signum() > 0) {
            LocalDate fimDepois = completas.get(completas.size() - 1).fim();
            Map<LocalDate, BigDecimal[]> tot = repo.totaisPorDia(alt.minusDays(28), fimDepois);
            BigDecimal cAntes = BigDecimal.ZERO;
            BigDecimal cDepois = BigDecimal.ZERO;
            for (Map.Entry<LocalDate, BigDecimal[]> e : tot.entrySet()) {
                LinhaDia meu = dias.get(e.getKey());
                BigDecimal v = e.getValue()[0].subtract(meu == null || meu.gmv() == null ? BigDecimal.ZERO : meu.gmv());
                if (e.getKey().isBefore(alt)) {
                    cAntes = cAntes.add(v);
                } else {
                    cDepois = cDepois.add(v);
                }
            }
            cAntes = cAntes.divide(BigDecimal.valueOf(4), 2, RoundingMode.HALF_UP);
            cDepois = cDepois.divide(BigDecimal.valueOf(completas.size()), 2, RoundingMode.HALF_UP);
            varCart = variacao(cDepois, cAntes);
            carteira = new Carteira(cAntes, cDepois, varCart);
            varLoja = variacao(depois.faturamento(), antes4.faturamento());
        }

        List<Janela> semanasAntes = new ArrayList<>();
        for (int i = 4; i >= 1; i--) {
            LocalDate ini = alt.minusDays(7L * i);
            semanasAntes.add(janela(i == 1 ? "Semana antes" : i + " semanas antes", ini, ini.plusDays(6), dias, ultimo, manuais.get(ini), 1));
        }
        // tendência antes da alteração: semana antes × começo das 4 semanas (as 2 primeiras)
        BigDecimal inicioAntes = semanasAntes.get(0).faturamento().add(semanasAntes.get(1).faturamento())
                .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal varAntes = variacao(semAntes.faturamento(), inicioAntes);
        String tendencia = varAntes == null ? null : varAntes.compareTo(LIMITE_TENDENCIA.negate()) <= 0 ? "QUEDA"
                : varAntes.compareTo(LIMITE_TENDENCIA) >= 0 ? "ALTA" : null;
        BigDecimal varSemAntes = depois == null ? null : variacao(depois.faturamento(), semAntes.faturamento());

        String status;
        if (depois == null || varLoja == null) {
            status = "AGUARDANDO";
        } else {
            BigDecimal efeito = varLoja.subtract(varCart == null ? BigDecimal.ZERO : varCart);
            status = efeito.compareTo(LIMITE_EFEITO) >= 0 ? "POSITIVO"
                    : efeito.compareTo(LIMITE_EFEITO.negate()) <= 0 ? "NEGATIVO" : "NEUTRO";
            // a loja já vinha caindo: a média de antes tem semanas melhores; se depois está acima da semana antes,
            // a queda contra a média não é do cardápio
            if ("QUEDA".equals(tendencia) && !"POSITIVO".equals(status) && varSemAntes != null
                    && varSemAntes.compareTo(LIMITE_EFEITO) >= 0) {
                status = "RECUPERANDO";
            }
        }
        List<Alerta> alertas = new ArrayList<>();
        if ("QUEDA".equals(tendencia)) {
            alertas.add(new Alerta("ATENCAO", "já vinha em queda antes"));
        } else if ("ALTA".equals(tendencia)) {
            alertas.add(new Alerta("INFO", "já vinha em alta antes"));
        }
        alertas.addAll(alertas(antes4, semAntes, depois, semanas));
        String[] nome = nomes.getOrDefault(chave, new String[]{chave, "IFOOD"});
        Resumo resumo = new Resumo(chave, nome[0], semana, alt, diaInformado, semanaAtual, diasNaSemana, encerrado,
                status, varLoja, varCart, alertas, tendencia, varAntes, varSemAntes);
        if (!completo) {
            return new Calculo(resumo, null);
        }
        List<Leitura> leituras = leituras(status, antes4, semAntes, depois, carteira, varLoja, semanas, completas);
        if (tendencia != null && depois != null) {
            leituras.add(Math.min(1, leituras.size()), leituraTendencia(tendencia, inicioAntes, semAntes, depois, varAntes, varSemAntes,
                    completas.get(completas.size() - 1)));
        }
        List<Janela> meses = meses(chave, alt, ultimo);
        List<DiaSemana> porDia = porDiaDaSemana(dias, alt, ultimo);
        return new Calculo(resumo, new Detalhe(resumo, ultimo, leituras, antes4, semAntes, depois, carteira, semanasAntes, semanas, meses, porDia));
    }

    /** Janela de dias; divisor > 1 devolve a média por semana (ex.: 4 semanas antes). */
    static Janela janela(String rotulo, LocalDate ini, LocalDate fim, Map<LocalDate, LinhaDia> dias, LocalDate ultimo,
                         SemanaAcomp manual, int divisor) {
        int ped = 0;
        int canc = 0;
        int novos = 0;
        boolean temNovos = false;
        BigDecimal fat = BigDecimal.ZERO;
        BigDecimal tempoPond = BigDecimal.ZERO;
        int pedTempo = 0;
        LocalDate fimDados = fim.isAfter(ultimo) ? ultimo : fim;
        int n = fimDados.isBefore(ini) ? 0 : (int) ChronoUnit.DAYS.between(ini, fimDados) + 1;
        for (LocalDate d = ini; !d.isAfter(fimDados); d = d.plusDays(1)) {
            LinhaDia l = dias.get(d);
            if (l == null) {
                continue;
            }
            ped += l.pedidos();
            canc += l.cancelados();
            if (l.gmv() != null) {
                fat = fat.add(l.gmv());
            }
            if (l.novosClientes() != null) {
                novos += l.novosClientes();
                temNovos = true;
            }
            if (l.tempoEntrega() != null && l.pedidos() > 0) {
                tempoPond = tempoPond.add(l.tempoEntrega().multiply(BigDecimal.valueOf(l.pedidos())));
                pedTempo += l.pedidos();
            }
        }
        BigDecimal div = BigDecimal.valueOf(divisor);
        BigDecimal pedidos = BigDecimal.valueOf(ped).divide(div, 2, RoundingMode.HALF_UP);
        BigDecimal faturamento = fat.divide(div, 2, RoundingMode.HALF_UP);
        BigDecimal ticket = ped == 0 ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP);
        BigDecimal tempo = pedTempo == 0 ? null : tempoPond.divide(BigDecimal.valueOf(pedTempo), 1, RoundingMode.HALF_UP);
        return new Janela(rotulo, ini, fim, n, !fim.isAfter(ultimo), pedidos, faturamento, ticket,
                temNovos ? BigDecimal.valueOf(novos).divide(div, 2, RoundingMode.HALF_UP) : null,
                BigDecimal.valueOf(canc).divide(div, 2, RoundingMode.HALF_UP), tempo,
                manual == null ? null : manual.visitas(), manual == null ? null : manual.conversao(),
                manual == null ? null : manual.decisao(), manual == null ? null : manual.anotacao(),
                manual == null ? null : manual.atualizadoPor());
    }

    static Janela comConversao(Janela j, BigDecimal conversao, Integer visitas) {
        return new Janela(j.rotulo(), j.inicio(), j.fim(), j.dias(), j.completa(), j.pedidos(), j.faturamento(), j.ticket(),
                j.novosClientes(), j.cancelamentos(), j.tempoEntrega(), visitas, conversao, j.decisao(), j.anotacao(),
                j.atualizadoPor());
    }

    /** Média por semana das semanas completas depois da alteração. */
    static Janela mediaSemanas(List<Janela> js) {
        BigDecimal n = BigDecimal.valueOf(js.size());
        BigDecimal ped = js.stream().map(Janela::pedidos).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fat = js.stream().map(Janela::faturamento).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> novos = js.stream().map(Janela::novosClientes).filter(java.util.Objects::nonNull).toList();
        List<BigDecimal> tempos = js.stream().map(Janela::tempoEntrega).filter(java.util.Objects::nonNull).toList();
        List<BigDecimal> convs = js.stream().map(Janela::conversao).filter(java.util.Objects::nonNull).toList();
        List<Integer> vis = js.stream().map(Janela::visitas).filter(java.util.Objects::nonNull).toList();
        return new Janela("Média depois", js.get(0).inicio(), js.get(js.size() - 1).fim(), js.size() * 7, true,
                ped.divide(n, 2, RoundingMode.HALF_UP), fat.divide(n, 2, RoundingMode.HALF_UP),
                ped.signum() == 0 ? null : fat.divide(ped, 2, RoundingMode.HALF_UP),
                novos.isEmpty() ? null : novos.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(novos.size()), 2, RoundingMode.HALF_UP),
                js.stream().map(Janela::cancelamentos).reduce(BigDecimal.ZERO, BigDecimal::add).divide(n, 2, RoundingMode.HALF_UP),
                media(tempos), vis.isEmpty() ? null : (int) Math.round(vis.stream().mapToInt(Integer::intValue).average().orElse(0)),
                convs.isEmpty() ? null : media(convs), null, null, null);
    }

    static BigDecimal media(List<BigDecimal> xs) {
        return xs.isEmpty() ? null : xs.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(xs.size()), 4, RoundingMode.HALF_UP);
    }

    /** Variação percentual (ex.: 17.8), null se a base for zero. */
    static BigDecimal variacao(BigDecimal atual, BigDecimal base) {
        if (atual == null || base == null || base.signum() == 0) {
            return null;
        }
        return atual.subtract(base).multiply(BigDecimal.valueOf(100)).divide(base, 1, RoundingMode.HALF_UP);
    }

    static List<Alerta> alertas(Janela antes, Janela semAntes, Janela depois, List<Janela> semanas) {
        List<Alerta> out = new ArrayList<>();
        List<Janela> comConv = semanas.stream().filter(j -> j.conversao() != null).toList();
        long abaixo = comConv.stream().filter(j -> j.conversao().compareTo(META_CONVERSAO) < 0).count();
        if (abaixo >= 2 || (!comConv.isEmpty() && comConv.get(comConv.size() - 1).conversao().compareTo(META_CONVERSAO) < 0)) {
            out.add(new Alerta("ATENCAO", "conversão abaixo de 15%"));
        }
        if (depois != null) {
            BigDecimal vPed = variacao(depois.pedidos(), antes.pedidos());
            BigDecimal vTicket = variacao(depois.ticket(), antes.ticket());
            if (vPed != null && vTicket != null && vPed.compareTo(new BigDecimal("-10")) <= 0 && vTicket.compareTo(new BigDecimal("5")) >= 0) {
                out.add(new Alerta("ATENCAO", "menos pedidos com ticket maior"));
            }
            if (depois.cancelamentos().compareTo(new BigDecimal("3")) >= 0
                    && depois.cancelamentos().compareTo(antes.cancelamentos().multiply(BigDecimal.valueOf(2))) >= 0) {
                out.add(new Alerta("ATENCAO", "cancelamentos subiram"));
            }
            BigDecimal vNovos = variacao(depois.novosClientes(), antes.novosClientes());
            if (vNovos != null && vNovos.compareTo(new BigDecimal("-20")) <= 0) {
                out.add(new Alerta("ATENCAO", "menos clientes novos"));
            }
        }
        long semConv = semanas.stream().filter(j -> j.completa() && j.conversao() == null).count()
                + (semAntes.conversao() == null ? 1 : 0);
        if (semConv > 0) {
            out.add(new Alerta("INFO", "falta lançar visitas de " + semConv + (semConv == 1 ? " semana" : " semanas")));
        }
        return out;
    }

    static List<Leitura> leituras(String status, Janela antes, Janela semAntes, Janela depois, Carteira carteira,
                                  BigDecimal varLoja, List<Janela> semanas, List<Janela> completas) {
        List<Leitura> out = new ArrayList<>();
        if (depois == null) {
            out.add(new Leitura("INFO", "Primeira semana em andamento.",
                    "A leitura começa quando a semana 1 fechar. Até lá, acompanhe a tabela dia a dia pelo boletim."));
            return out;
        }
        int n = completas.size();
        String base = " sobre as 4 semanas antes (" + reais(antes.faturamento()) + ")";
        if (varLoja != null) {
            String titulo = varLoja.signum() > 0 ? "Vendendo mais." : varLoja.signum() < 0 ? "Vendendo menos." : "Vendas iguais.";
            out.add(new Leitura(varLoja.signum() >= 0 ? "BOM" : "RUIM", titulo,
                    "Faturamento médio de " + reais(depois.faturamento()) + " por semana " + (n == 1 ? "na semana 1" : "nas " + n + " semanas")
                            + " depois da alteração, " + pct(varLoja, true) + base + "."));
        }
        if (carteira != null && carteira.variacao() != null && varLoja != null) {
            BigDecimal dif = varLoja.subtract(carteira.variacao());
            String cmp = dif.abs().compareTo(BigDecimal.ONE) < 0 ? "igual à média dos clientes"
                    : num(dif.abs(), 0) + " p.p. " + (dif.signum() > 0 ? "melhor" : "pior") + " que a média dos clientes";
            String mov = carteira.variacao().abs().compareTo(new BigDecimal("2")) < 0 ? "ficou estável (" + pct(carteira.variacao(), true) + ")"
                    : (carteira.variacao().signum() > 0 ? "subiu " : "caiu ") + pct(carteira.variacao().abs(), false);
            boolean melhor = dif.compareTo(LIMITE_EFEITO) >= 0;
            boolean pior = dif.compareTo(LIMITE_EFEITO.negate()) <= 0;
            String titulo = melhor ? "Não foi o mês." : pior ? "Pior que a carteira." : "Igual à carteira.";
            out.add(new Leitura(melhor ? "BOM" : pior && !"RECUPERANDO".equals(status) ? "RUIM" : "INFO", titulo,
                    "A carteira inteira " + mov + " no mesmo período: a loja foi " + cmp + "."));
        }
        BigDecimal vTicket = variacao(depois.ticket(), antes.ticket());
        BigDecimal vPed = variacao(depois.pedidos(), antes.pedidos());
        if (vTicket != null && vPed != null) {
            String titulo = vTicket.signum() > 0 && vPed.signum() >= 0 ? "Pedido maior."
                    : vTicket.signum() > 0 ? "Pedido maior, menos pedidos." : vPed.signum() > 0 ? "Mais pedidos, ticket menor." : "Menos pedidos.";
            String tipo = vTicket.signum() >= 0 && vPed.signum() >= 0 ? "BOM" : vTicket.signum() < 0 && vPed.signum() < 0 ? "RUIM" : "INFO";
            out.add(new Leitura(tipo, titulo, "Ticket " + (vTicket.signum() >= 0 ? "subiu" : "caiu") + " de " + reaisCentavos(antes.ticket())
                    + " para " + reaisCentavos(depois.ticket()) + " (" + pct(vTicket, true) + ") e pedidos " + pct(vPed, true) + "."));
        }
        List<Janela> comConv = semanas.stream().filter(j -> j.conversao() != null).toList();
        if (!comConv.isEmpty()) {
            long abaixo = comConv.stream().filter(j -> j.conversao().compareTo(META_CONVERSAO) < 0).count();
            Janela ult = comConv.get(comConv.size() - 1);
            String antesTxt = antes.conversao() != null ? " (antes " + pct(antes.conversao().multiply(BigDecimal.valueOf(100)), false) + ")" : "";
            if (abaixo > 0) {
                String vis = depois.visitas() != null && antes.visitas() != null && antes.visitas() > 0
                        ? (depois.visitas() > antes.visitas() * 1.05 ? " As visitas subiram (" + depois.visitas() + " por semana, antes " + antes.visitas()
                        + "), mas menos gente fecha o pedido: vale revisar o topo do cardápio e os preços de entrada."
                        : depois.visitas() < antes.visitas() * 0.95 ? " As visitas também caíram (" + depois.visitas() + " por semana, antes "
                        + antes.visitas() + "): vale olhar destaque, promoções e avaliação." : "") : "";
                out.add(new Leitura("ATENCAO", "Conversão abaixo da meta.", "Abaixo de 15% em " + abaixo + " de " + comConv.size()
                        + (comConv.size() == 1 ? " semana lançada" : " semanas lançadas") + " (" + pct(ult.conversao().multiply(BigDecimal.valueOf(100)), false)
                        + " na última)" + antesTxt + "." + vis));
            } else {
                out.add(new Leitura("BOM", "Conversão boa.", "Acima de 15% em todas as semanas lançadas ("
                        + pct(ult.conversao().multiply(BigDecimal.valueOf(100)), false) + " na última)" + antesTxt + "."));
            }
        } else {
            out.add(new Leitura("INFO", "Sem conversão lançada.", "Lance as visitas e a conversão do Portal na tabela para a leitura incluir o funil."));
        }
        BigDecimal vNovos = variacao(depois.novosClientes(), antes.novosClientes());
        if (vNovos != null && vNovos.abs().compareTo(new BigDecimal("10")) >= 0) {
            out.add(new Leitura(vNovos.signum() > 0 ? "BOM" : "ATENCAO", vNovos.signum() > 0 ? "Mais clientes novos." : "Menos clientes novos.",
                    num(depois.novosClientes(), 0) + " por semana (antes " + num(antes.novosClientes(), 0) + ", " + pct(vNovos, true) + ")."));
        }
        String tempo = depois.tempoEntrega() != null && antes.tempoEntrega() != null
                ? "entrega média de " + num(depois.tempoEntrega(), 0) + " min (antes " + num(antes.tempoEntrega(), 0) + ")" : null;
        String canc = num(depois.cancelamentos(), 1) + " cancelamentos por semana (antes " + num(antes.cancelamentos(), 1) + ")";
        out.add(new Leitura("INFO", "Operação.", (tempo == null ? "" : capital(tempo) + "; ") + (tempo == null ? capital(canc) : canc) + "."));
        return out;
    }

    /** Leitura da tendência antes da alteração, com a comparação contra a semana logo antes. */
    static Leitura leituraTendencia(String tendencia, BigDecimal inicioAntes, Janela semAntes, Janela depois,
                                    BigDecimal varAntes, BigDecimal varSemAntes, Janela ultima) {
        boolean queda = "QUEDA".equals(tendencia);
        StringBuilder t = new StringBuilder("Antes da alteração o faturamento já ").append(queda ? "caía" : "subia").append(": ")
                .append(reais(inicioAntes)).append(" por semana no começo das 4 semanas e ").append(reais(semAntes.faturamento()))
                .append(" na semana antes (").append(pct(varAntes, true)).append("). ");
        t.append(queda ? "A média de antes inclui semanas melhores, então a comparação com ela exagera a queda. "
                : "Parte da alta pode ser a tendência, e não só o cardápio. ");
        t.append("Contra a semana antes, o faturamento por semana depois foi ").append(pct(varSemAntes, true));
        BigDecimal vPed = variacao(depois.pedidos(), semAntes.pedidos());
        if (vPed != null) {
            t.append(" e os pedidos ").append(pct(vPed, true));
        }
        if (semAntes.conversao() != null && ultima.conversao() != null) {
            t.append("; a conversão foi de ").append(pct(semAntes.conversao().multiply(BigDecimal.valueOf(100)), false))
                    .append(" para ").append(pct(ultima.conversao().multiply(BigDecimal.valueOf(100)), false));
        }
        t.append(".");
        String tipo = varSemAntes == null ? "INFO" : queda ? (varSemAntes.compareTo(LIMITE_EFEITO) >= 0 ? "BOM" : "ATENCAO") : "INFO";
        return new Leitura(tipo, queda ? "Já vinha caindo." : "Já vinha subindo.", t.toString());
    }

    /** Meses do iFood, do mês antes da alteração até o atual (o atual vai até ontem). */
    List<Janela> meses(String chave, LocalDate alt, LocalDate ultimo) {
        LocalDate primeiro = alt.withDayOfMonth(1).minusMonths(1);
        LocalDate atual = ultimo.withDayOfMonth(1);
        int quantos = (int) ChronoUnit.MONTHS.between(primeiro, atual) + 1;
        if (quantos < 1) {
            return List.of();
        }
        try {
            PainelService.Loja l = painel.loja(chave, PainelService.MENSAL, atual, Math.min(quantos, 6), PainelService.IFOOD);
            List<Janela> out = new ArrayList<>();
            for (PainelService.PontoSerie p : l.serie()) {
                PainelService.Metricas m = p.metricas();
                if (m == null) {
                    continue;
                }
                LocalDate fim = p.periodo().fim().isAfter(ultimo) ? ultimo : p.periodo().fim();
                Integer visitas = m.conversao() != null && m.conversao().signum() > 0 && m.pedidos() != null
                        ? (int) Math.round(m.pedidos() / m.conversao().doubleValue()) : null;
                out.add(new Janela(nomeMes(p.periodo().inicio()) + (fim.isBefore(p.periodo().fim()) ? " até agora" : ""),
                        p.periodo().inicio(), fim, (int) ChronoUnit.DAYS.between(p.periodo().inicio(), fim) + 1,
                        !p.periodo().fim().isAfter(ultimo), m.pedidos() == null ? null : BigDecimal.valueOf(m.pedidos()),
                        m.faturamento(), m.ticket(), m.novosClientes() == null ? null : BigDecimal.valueOf(m.novosClientes()),
                        m.cancelamentos() == null ? null : BigDecimal.valueOf(m.cancelamentos()), m.tempoEntrega(),
                        visitas, m.conversao(), null, null, null));
            }
            return out;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** Venda média por dia da semana: 4 semanas antes × dias depois da alteração (até ontem, no máximo 8 semanas). */
    static List<DiaSemana> porDiaDaSemana(Map<LocalDate, LinhaDia> dias, LocalDate alt, LocalDate ultimo) {
        LocalDate fimDepois = alt.plusDays(7L * SEMANAS - 1);
        if (fimDepois.isAfter(ultimo)) {
            fimDepois = ultimo;
        }
        String[] nomes = {"Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"};
        BigDecimal[][] soma = new BigDecimal[7][2];
        int[][] qtd = new int[7][2];
        for (int i = 0; i < 7; i++) {
            soma[i][0] = BigDecimal.ZERO;
            soma[i][1] = BigDecimal.ZERO;
        }
        for (LocalDate d = alt.minusDays(28); !d.isAfter(fimDepois); d = d.plusDays(1)) {
            int lado = d.isBefore(alt) ? 0 : 1;
            int w = d.getDayOfWeek().getValue() - 1;
            LinhaDia l = dias.get(d);
            qtd[w][lado]++;
            if (l != null && l.gmv() != null) {
                soma[w][lado] = soma[w][lado].add(l.gmv());
            }
        }
        List<DiaSemana> out = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            out.add(new DiaSemana(nomes[i],
                    qtd[i][0] == 0 ? null : soma[i][0].divide(BigDecimal.valueOf(qtd[i][0]), 2, RoundingMode.HALF_UP),
                    qtd[i][1] == 0 ? null : soma[i][1].divide(BigDecimal.valueOf(qtd[i][1]), 2, RoundingMode.HALF_UP)));
        }
        return out;
    }

    // ------------------------------------------------------------------ texto

    private static final DecimalFormatSymbols BR = DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR"));

    static String num(BigDecimal v, int casas) {
        if (v == null) {
            return "—";
        }
        DecimalFormat f = new DecimalFormat(casas == 0 ? "#,##0" : "#,##0." + "0".repeat(casas), BR);
        return f.format(v.setScale(casas, RoundingMode.HALF_UP));
    }

    static String reais(BigDecimal v) {
        return "R$ " + num(v, 0);
    }

    static String reaisCentavos(BigDecimal v) {
        return "R$ " + num(v, 2);
    }

    static String pct(BigDecimal v, boolean sinal) {
        if (v == null) {
            return "—";
        }
        String s = num(v.abs(), 1) + "%";
        return sinal ? (v.signum() > 0 ? "+" : v.signum() < 0 ? "−" : "") + s : (v.signum() < 0 ? "−" : "") + s;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String nomeMes(LocalDate d) {
        String[] m = {"Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho", "Julho", "Agosto", "Setembro", "Outubro",
                "Novembro", "Dezembro"};
        return m[d.getMonthValue() - 1];
    }

    static boolean ehMerchant(String chave) {
        return chave != null && !chave.startsWith("bi:") && !chave.startsWith("99:");
    }
}
