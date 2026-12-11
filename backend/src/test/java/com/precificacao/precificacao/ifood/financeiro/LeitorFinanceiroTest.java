package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Respostas no formato do ambiente de teste do iFood (dados fictícios). */
class LeitorFinanceiroTest {

    final ObjectMapper json = new ObjectMapper();

    JsonNode ler(String s) throws Exception {
        return json.readTree(s.replace('\'', '"'));
    }

    @Test
    void vendaComComissaoTaxasEBeneficios() throws Exception {
        JsonNode r = ler("""
                {'page':1,'size':1,'pageCount':1,'sales':[{'id':'s1','shortId':'0686','createdAt':'2025-08-01T15:23:33.832Z',
                 'currentStatus':'CONCLUDED','salesChannel':'IFOOD',
                 'saleGrossValue':{'bag':59.8,'deliveryFee':0,'serviceFee':-0.99},
                 'benefits':{'benefits':[{'target':'CART','value':10,'sponsorships':[{'name':'IFOOD','value':10},
                    {'name':'MERCHANT','value':0}]}],'totalValue':10},
                 'delivery':{'deliveryParameters':{'deliveryProduct':'SELF_DELIVERY_PARTIAL_AREA'}},
                 'payments':{'methods':[{'method':'PIX','type':'ONLINE','value':50.79,'liability':'IFOOD'}]},
                 'billingSummary':{'saleBalance':50.71,'billingEntries':[{'name':'PAYMENT_TRANSACTION_FEE','value':-1.91},
                    {'name':'ORDER_PAYMENT','value':50.79},{'name':'SERVICE_FEE','value':-0.99},
                    {'name':'ORDER_COMMISSION','value':-7.18},{'name':'IFOOD_SUBSIDY','value':10}]},
                 'orderEvents':[{'fullCode':'FINANCIAL_BILLED_ORDER_ENTRY','metadata':{'entries':[
                    {'amount':50.79,'expectedPaymentDate':'2025-08-27'}]}}]}]}""");
        List<LeitorFinanceiro.Venda> v = LeitorFinanceiro.vendas(r);
        assertThat(v).hasSize(1);
        LeitorFinanceiro.Venda x = v.get(0);
        assertThat(x.dia()).isEqualTo(LocalDate.of(2025, 8, 1));
        assertThat(x.itens()).isEqualByComparingTo("59.80");
        assertThat(x.comissao()).isEqualByComparingTo("-7.18");
        assertThat(x.taxaPagamento()).isEqualByComparingTo("-1.91");
        assertThat(x.outros()).isEqualByComparingTo("0");
        assertThat(x.beneficioIfood()).isEqualByComparingTo("10");
        assertThat(x.saldo()).isEqualByComparingTo("50.71");
        assertThat(x.pagamento()).isEqualTo("PIX (ONLINE)");
        assertThat(x.responsavel()).isEqualTo("IFOOD");
        assertThat(x.repassePrevisto()).isEqualTo(LocalDate.of(2025, 8, 27));
        assertThat(LeitorFinanceiro.temMaisVendas(r)).isFalse();
    }

    @Test
    void eventosIguaisNaoSeJuntam() throws Exception {
        JsonNode r = ler("""
                {'hasNextPage':false,'financialEvents':[
                 {'name':'ORDER_COMMISSION','trigger':'ORDER_CONCLUDED','competence':'2025-08',
                  'period':{'beginDate':'2025-08-01','endDate':'2025-08-03'},'hasTransferImpact':true,'amount':{'value':-7.18},
                  'settlement':{'expectedDate':'2025-08-27'},'reference':{'type':'ORDER','id':'s1'}},
                 {'name':'ORDER_COMMISSION','trigger':'ORDER_CONCLUDED','competence':'2025-08',
                  'period':{'beginDate':'2025-08-01','endDate':'2025-08-03'},'hasTransferImpact':true,'amount':{'value':-7.18},
                  'settlement':{'expectedDate':'2025-08-27'},'reference':{'type':'ORDER','id':'s1'}}]}""");
        List<LeitorFinanceiro.Evento> e = LeitorFinanceiro.eventos(r);
        assertThat(e).hasSize(2);
        assertThat(e.get(0).chave()).isNotEqualTo(e.get(1).chave());
        assertThat(e.get(0).impacto()).isTrue();
        assertThat(e.get(0).repassePrevisto()).isEqualTo(LocalDate.of(2025, 8, 27));
    }

    @Test
    void repasseSemRepetirAsOrigens() throws Exception {
        JsonNode r = ler("""
                {'balance':122.01,'settlements':[{'startDateCalculation':'2025-08-01','endDateCalculation':'2025-08-03',
                 'closingItems':[
                  {'id':'1','type':'REPASSE','amount':122.01,'status':'SCHEDULED','paymentDate':'2025-08-27',
                   'accountDetails':{'bankName':'BANCO XPTO'},
                   'originDetails':[{'id':'a','type':'SALDO POSITIVO','amount':139},{'id':'b','type':'SALDO NEGATIVO','amount':-16.99}]},
                  {'id':'a','type':'SALDO POSITIVO','amount':139,'status':'COMPENSATED','paymentDate':'2025-08-27'},
                  {'id':'b','type':'SALDO NEGATIVO','amount':-16.99,'status':'COMPENSATED','paymentDate':'2025-08-27'}]}]}""");
        List<LeitorFinanceiro.Repasse> rep = LeitorFinanceiro.repasses(r);
        assertThat(rep).hasSize(1);
        assertThat(rep.get(0).valor()).isEqualByComparingTo("122.01");
        assertThat(rep.get(0).dataPagamento()).isEqualTo(LocalDate.of(2025, 8, 27));
        assertThat(rep.get(0).banco()).contains("BANCO XPTO");
    }

    @Test
    void antecipacaoCalculaTaxa() throws Exception {
        JsonNode r = ler("""
                {'settlements':[{'beginCalculationDate':'2025-08-04','endCalculationDate':'2025-08-10',
                 'closingItems':[{'type':'SEMANAL','status':'SUCCEED','originalPaymentAmount':100,
                  'anticipatedPaymentAmount':98.01,'originalPaymentDate':'2025-09-03','anticipatedPaymentDate':'2025-08-13'}]}]}""");
        List<LeitorFinanceiro.Antecipacao> a = LeitorFinanceiro.antecipacoes(r);
        assertThat(a).hasSize(1);
        assertThat(a.get(0).taxaValor()).isEqualByComparingTo("1.99");
        assertThat(a.get(0).taxaPercentual()).isEqualByComparingTo("1.99");
        assertThat(LeitorFinanceiro.antecipacoes(ler("{'settlements':[]}"))).isEmpty();
    }

    @Test
    void csvDeConciliacaoSomaSoOQueTemImpacto() throws Exception {
        String csv = "competencia;descricao_lancamento;valor_transacao;impacto_no_repasse\n"
                + "2025-08;Venda;50,79;SIM\n2025-08;Comissao;-7,18;SIM\n2025-08;Vale-refeicao;30,00;NAO\n";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(b)) {
            gz.write(csv.getBytes(StandardCharsets.UTF_8));
        }
        FinanceiroIfoodService.Resumo r = FinanceiroIfoodService.resumirCsv(b.toByteArray());
        assertThat(r.linhas()).isEqualTo(3);
        assertThat(r.totalComImpacto()).isEqualByComparingTo("43.61");
    }

    @Test
    void vendaSemValoresAindaFicaVazia() throws Exception {
        JsonNode r = ler("{'sales':[{'id':'s9','shortId':'2787','createdAt':'2026-12-03T15:10:04Z','currentStatus':'CONCLUDED'}]}");
        LeitorFinanceiro.Venda v = LeitorFinanceiro.vendas(r).get(0);
        assertThat(v.itens()).isNull();
        assertThat(v.taxaEntrega()).isNull();
        assertThat(v.saldo()).isNull();
        assertThat(v.dia()).isEqualTo(LocalDate.parse("2026-12-03"));
    }

    @Test
    void rebuscaDiasIncompletosJuntandoOsSeguidos() {
        LocalDate d = LocalDate.parse("2026-12-07");
        List<LocalDate[]> f = FinanceiroIfoodService.faixasVendas(
                List.of(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-02"), LocalDate.parse("2026-12-04")), d,
                LocalDate.parse("2026-12-09"));
        assertThat(f).hasSize(3);
        assertThat(f.get(0)).containsExactly(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-02"));
        assertThat(f.get(1)).containsExactly(LocalDate.parse("2026-12-04"), LocalDate.parse("2026-12-04"));
        assertThat(f.get(2)).containsExactly(d, LocalDate.parse("2026-12-09"));
        assertThat(FinanceiroIfoodService.faixasVendas(List.of(), d, d)).hasSize(1);
    }

    @Test
    void vendaSemPagamentoAindaNaoTemFechamento() throws Exception {
        JsonNode r = ler("{'sales':[{'id':'s8','createdAt':'2026-12-08T15:10:04Z','currentStatus':'CONCLUDED',"
                + "'saleGrossValue':{'bag':30,'deliveryFee':5,'serviceFee':0},'billingSummary':{'saleBalance':0.0}}]}");
        LeitorFinanceiro.Venda v = LeitorFinanceiro.vendas(r).get(0);
        assertThat(v.itens()).isNull();
        assertThat(v.saldo()).isNull();
    }

    @Test
    void mesmoLancamentoComOutrosCamposDiferentesTemAMesmaChave() throws Exception {
        String base = "'name':'ORDER_COMMISSION','description':'X','trigger':'ORDER_CONCLUDED','competence':'2026-12',"
                + "'period':{'beginDate':'2026-12-01','endDate':'2026-12-07'},'reference':{'type':'ORDER','id':'o1',"
                + "'date':'2026-12-03T10:00:00Z'},'hasTransferImpact':true,'amount':{'value':-2.91}";
        JsonNode a = ler("{'financialEvents':[{" + base + ",'settlement':{'status':'PENDING'}}]}");
        JsonNode b = ler("{'financialEvents':[{" + base + ",'settlement':{'status':'SCHEDULED'},'extra':1}]}");
        assertThat(LeitorFinanceiro.eventos(a).get(0).chave()).isEqualTo(LeitorFinanceiro.eventos(b).get(0).chave());
        // repetido na mesma resposta continua contando duas vezes
        JsonNode c = ler("{'financialEvents':[{" + base + "},{" + base + "}]}");
        List<LeitorFinanceiro.Evento> ev = LeitorFinanceiro.eventos(c);
        assertThat(ev.get(0).chave()).isNotEqualTo(ev.get(1).chave());
    }
}
