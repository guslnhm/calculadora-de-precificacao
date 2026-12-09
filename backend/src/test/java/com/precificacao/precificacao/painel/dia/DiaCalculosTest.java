package com.precificacao.precificacao.painel.dia;

import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository.FechamentoDia;
import com.precificacao.precificacao.painel.dia.DiaCalculos.Numeros;
import com.precificacao.precificacao.painel.dia.DiaCalculos.Recorde;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiaCalculosTest {

    private static Numeros n(LocalDate d, int ped, String fat, String repasse, String custo) {
        BigDecimal f = new BigDecimal(fat);
        return new Numeros(d, ped, f, f.divide(BigDecimal.valueOf(ped), 2, java.math.RoundingMode.HALF_UP), 0, null, null,
                repasse == null ? null : new BigDecimal(repasse), custo == null ? null : new BigDecimal(custo));
    }

    @Test
    void custoFechaAConta() {
        FechamentoDia f = new FechamentoDia("a", LocalDate.of(2026, 12, 8), 78, 78, new BigDecimal("4812"),
                new BigDecimal("410"), new BigDecimal("-580"), new BigDecimal("-140"), new BigDecimal("3450"));
        DiaCalculos.Custo c = DiaCalculos.custo(f);
        assertThat(c.descontoLoja()).isEqualByComparingTo("-410");
        // 4812 − 410 − 580 − 140 = 3682; repasse 3450: outros = −232
        assertThat(c.outros()).isEqualByComparingTo("-232");
        assertThat(c.custo()).isEqualByComparingTo("0.2830");
        assertThat(DiaCalculos.custo(null)).isNull();
    }

    @Test
    void recordesHistoricoDiaDaSemanaECardapio() {
        LocalDate hoje = LocalDate.of(2026, 12, 8); // terça
        List<Numeros> antes = new ArrayList<>();
        for (int i = 1; i <= 120; i++) {
            LocalDate d = hoje.minusDays(i);
            boolean terca = d.getDayOfWeek() == hoje.getDayOfWeek();
            // sábado forte (6000) segura o histórico de faturamento; terças até 4000
            String fat = d.getDayOfWeek() == java.time.DayOfWeek.SATURDAY ? "6000" : terca ? "4000" : "3000";
            antes.add(n(d, i == 100 ? 90 : 60, fat, i <= 40 ? "2500" : null, i <= 40 ? "0.30" : null));
        }
        Numeros dia = n(hoje, 80, "4500", "2600", "0.29");
        List<Recorde> rs = DiaCalculos.recordes(dia, antes, hoje.minusDays(30));
        // faturamento: não é histórico (6000), mas é a maior terça
        assertThat(rs).anyMatch(r -> r.indicador().equals("FATURAMENTO") && r.tipo().equals("DIA_SEMANA")
                && r.anterior().compareTo(new BigDecimal("4000")) == 0);
        // pedidos: 80 < 90 (há 100 dias) → não é histórico; terças com 60 → recorde de terça
        assertThat(rs).anyMatch(r -> r.indicador().equals("PEDIDOS") && r.tipo().equals("DIA_SEMANA"));
        // repasse: 40 dias de histórico financeiro, 2600 > 2500 → histórico
        assertThat(rs).anyMatch(r -> r.indicador().equals("REPASSE") && r.tipo().equals("HISTORICO"));
        // menor custo: 29% < 30% → histórico, valor positivo
        assertThat(rs).anyMatch(r -> r.indicador().equals("MENOR_CUSTO") && r.tipo().equals("HISTORICO")
                && r.valor().compareTo(new BigDecimal("0.29")) == 0 && r.anterior().compareTo(new BigDecimal("0.30")) == 0);
    }

    @Test
    void semHistoricoNaoTemRecorde() {
        LocalDate hoje = LocalDate.of(2026, 12, 8);
        List<Numeros> antes = List.of(n(hoje.minusDays(7), 10, "100", null, null));
        assertThat(DiaCalculos.recordes(n(hoje, 50, "5000", null, null), antes, null)).isEmpty();
    }

    @Test
    void resumo() {
        LocalDate hoje = LocalDate.of(2026, 12, 8);
        String r = DiaCalculos.resumo(n(hoje, 78, "4812", "3450", "0.283"), n(hoje.minusDays(7), 71, "4281", null, null),
                new BigDecimal("0.301"), 3);
        assertThat(r).isEqualTo("Terça foi 12% melhor que a terça passada, puxada por mais pedidos. "
                + "O custo do iFood ficou em 28,3%, abaixo da média do mês. E vieram 3 recordes!");
        String sab = DiaCalculos.resumo(n(LocalDate.of(2026, 12, 5), 50, "2000", null, null),
                n(LocalDate.of(2026, 11, 28), 50, "2500", null, null), null, 0);
        assertThat(sab).isEqualTo("Sábado foi 20% pior que o sábado passado, puxado pelo ticket menor.");
    }
}
