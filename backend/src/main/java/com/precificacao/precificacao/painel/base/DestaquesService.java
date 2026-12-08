package com.precificacao.precificacao.painel.base;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository;
import com.precificacao.precificacao.monitor.EnvioWhatsapp;
import com.precificacao.precificacao.monitor.GrupoWhatsappRepository;
import com.precificacao.precificacao.monitor.MonitorModelos.Grupo;
import com.precificacao.precificacao.monitor.MonitorProperties;
import com.precificacao.precificacao.monitor.MonitorRepository;
import com.precificacao.precificacao.painel.PainelRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Destaques do dia anterior (custo do iFood acima do limite e recordes) para o(s) grupo(s) admin, só com dados das
 * APIs do iFood (nada de relatório importado):
 * <ul>
 *   <li>custo do iFood: vendas de ontem da API Sales (coleta do Financeiro às 07:15);</li>
 *   <li>recordes: histórico diário do painel (API Analytics).</li>
 * </ul>
 * Sai uma vez por dia, a partir do horário do resumo diário, assim que as vendas de ontem chegaram (pelo menos
 * metade das do mesmo dia da semana anterior). Se até o meio-dia não chegarem, sai só com os recordes e avisa que o
 * custo ficou de fora.
 */
@Service
public class DestaquesService {

    private static final Logger log = LoggerFactory.getLogger(DestaquesService.class);
    static final LocalTime LIMITE_ESPERA = LocalTime.of(12, 0);
    static final Duration INTERVALO_CHECAGEM = Duration.ofMinutes(5);
    static final int DIAS_HISTORICO = 730;
    static final String SEM_CUSTO = "_Custo do iFood fora desta vez: as vendas de ontem ainda não chegaram da API do Financeiro._";

    private final PainelRepository painel;
    private final FinanceiroIfoodRepository financeiro;
    private final GrupoWhatsappRepository grupos;
    private final EnvioWhatsapp envio;
    private final MonitorRepository monitorRepo;
    private final MonitorProperties monitorCfg;
    private final Clock clock;
    private final ZoneId zona;
    private OffsetDateTime ultimaChecagem;

    public DestaquesService(PainelRepository painel, FinanceiroIfoodRepository financeiro, GrupoWhatsappRepository grupos,
                            EnvioWhatsapp envio, MonitorRepository monitorRepo, MonitorProperties monitorCfg, Clock clock,
                            IfoodProperties ifood) {
        this.painel = painel;
        this.financeiro = financeiro;
        this.grupos = grupos;
        this.envio = envio;
        this.monitorRepo = monitorRepo;
        this.monitorCfg = monitorCfg;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    /** Chamado a cada ciclo do monitor; checa no máximo a cada 5 min. */
    public synchronized void ciclo() {
        if (monitorCfg.resumoDiario() == null || monitorCfg.resumoDiario().isBlank()) {
            return;
        }
        OffsetDateTime agora = OffsetDateTime.now(clock);
        if (ultimaChecagem != null && Duration.between(ultimaChecagem, agora).compareTo(INTERVALO_CHECAGEM) < 0) {
            return;
        }
        ultimaChecagem = agora;
        LocalDate hoje = agora.atZoneSameInstant(zona).toLocalDate();
        OffsetDateTime inicio = hoje.atTime(LocalTime.parse(monitorCfg.resumoDiario())).atZone(zona).toOffsetDateTime();
        OffsetDateTime inicioHoje = hoje.atStartOfDay(zona).toOffsetDateTime();
        if (agora.isBefore(inicio) || enviadoDesde("destaques", inicioHoje)) {
            return;
        }
        LocalDate ontem = hoje.minusDays(1);
        if (painel.pedidosDoDia(ontem) <= 0) {
            return; // o Analytics ainda não liberou o dia
        }
        boolean vendas = vendasChegaram(ontem);
        if (vendas || !agora.isBefore(hoje.atTime(LIMITE_ESPERA).atZone(zona).toOffsetDateTime())) {
            enviar(ontem);
        }
    }

    private boolean enviadoDesde(String tipo, OffsetDateTime desde) {
        OffsetDateTime u = monitorRepo.ultimoEnvio(tipo);
        return u != null && !u.isBefore(desde);
    }

    /** As vendas do dia já vieram da API Sales (pelo menos 10 e metade das do mesmo dia da semana anterior). */
    boolean vendasChegaram(LocalDate dia) {
        return chegaram(financeiro.vendasConcluidas(dia), financeiro.vendasConcluidas(dia.minusDays(7)));
    }

    static boolean chegaram(int doDia, int semanaPassada) {
        return doDia >= 10 && doDia * 2 >= semanaPassada;
    }

    /** Texto dos destaques do dia (sem enviar). */
    public String texto(LocalDate dia) {
        Map<String, String> nomes = painel.nomesLojas();
        boolean comCusto = vendasChegaram(dia);
        List<Destaques.Custo> custos = comCusto ? DestaquesApi.custos(financeiro.vendasDoDia(dia), nomes) : List.of();
        List<Destaques.Recorde> recordes = DestaquesApi.recordes(painel.dias(null, dia.minusDays(DIAS_HISTORICO), dia),
                dia, painel.ultimasAlteracoesCardapio(dia), nomes);
        String t = Destaques.mensagem(dia, custos, recordes, Destaques.LIMITE_CUSTO);
        if (t == null) {
            t = "📈 *Destaques de ontem — " + dia.format(DateTimeFormatter.ofPattern("dd/MM"))
                    + "*\nNenhuma loja com custo do iFood acima de 35% e nenhum recorde.";
        }
        return comCusto ? t : t + "\n\n" + SEM_CUSTO;
    }

    /** Envia os destaques do dia ao(s) grupo(s) admin. */
    public synchronized Map<String, String> enviar(LocalDate dia) {
        return paraAdmins("destaques", texto(dia));
    }

    private Map<String, String> paraAdmins(String tipo, String texto) {
        List<Grupo> admins = grupos.listar(true).stream().filter(Grupo::admin).toList();
        Map<String, String> out = new LinkedHashMap<>();
        if (admins.isEmpty()) {
            log.warn("[destaques sem grupo admin] {}", texto);
            return out;
        }
        for (Grupo g : admins) {
            out.put(g.nome(), envio.enviar(tipo, g, texto));
        }
        return out;
    }
}
