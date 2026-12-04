import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { financeiroApi } from "../../services/api";
import { botao, caixa, campo, cor, dataCurta, inteiro, percentual, reais } from "./fmt";

// Financeiro iFood (módulo Financial, só leitura): vendas com comissões e taxas, lançamentos financeiros,
// repasses (com a conferência lançamentos x repasse), antecipações e o arquivo mensal de conciliação.

const iso = (d) => d.toISOString().slice(0, 10);

function mesPassado() {
  const hoje = new Date();
  const ini = new Date(hoje.getFullYear(), hoje.getMonth() - 1, 1);
  const fim = new Date(hoje.getFullYear(), hoje.getMonth(), 0);
  return [iso(ini), iso(fim)];
}

function quando(v) {
  if (!v) return "—";
  return new Date(v).toLocaleString("pt-BR", { timeZone: "America/Sao_Paulo", day: "2-digit", month: "2-digit",
    year: "2-digit", hour: "2-digit", minute: "2-digit" });
}

const dia = (v) => (v ? dataCurta(String(v).slice(0, 10)) + "/" + String(v).slice(2, 4) : "—");

const STATUS = {
  SCHEDULED: "Agendado", SUCCEED: "Pago", PAID: "Pago", COMPENSATED: "Compensado", FAILED: "Falhou",
  CANCELLED: "Cancelado", PENDING: "Pendente", CONCLUDED: "Concluída", CANCELED: "Cancelada",
  PROCESSANDO: "Processando", PRONTO: "Pronto", ERRO: "Erro",
};
const st = (s) => STATUS[s] || s || "—";

const RESP = { IFOOD: "iFood", MERCHANT: "Loja", ONLINE: "Online (iFood)", OFFLINE: "Na entrega (loja)" };
const resp = (s) => (s ? s.split(", ").map((x) => RESP[x] || x).join(", ") : "—");

function Valor({ v }) {
  if (v === null || v === undefined) return <span>—</span>;
  const n = Number(v);
  return <span style={{ color: n < 0 ? cor.ruim : n > 0 ? cor.texto : cor.textoSuave }}>{reais(n)}</span>;
}

function Cartao({ titulo, valor, sub }) {
  return (
    <div style={{ ...caixa, padding: 12, minWidth: 140, flex: "1 1 140px" }}>
      <div style={{ fontSize: 12, color: cor.textoSuave }}>{titulo}</div>
      <div style={{ fontSize: 20, fontWeight: 700, marginTop: 4 }}>{valor}</div>
      {sub && <div style={{ fontSize: 11, color: cor.textoSuave, marginTop: 2 }}>{sub}</div>}
    </div>
  );
}

function Tabela({ colunas, linhas, limite = 50, vazio = "Nada no período." }) {
  const [mostrar, setMostrar] = useState(limite);
  if (!linhas?.length) return <div style={{ fontSize: 13, color: cor.textoSuave }}>{vazio}</div>;
  return (
    <div style={{ overflowX: "auto" }}>
      <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
        <thead>
          <tr>
            {colunas.map((c) => (
              <th key={c.t} style={{ textAlign: c.num ? "right" : "left", padding: "6px 8px", color: cor.textoSuave,
                fontWeight: 600, whiteSpace: "nowrap", borderBottom: `1px solid ${cor.borda}` }}>{c.t}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {linhas.slice(0, mostrar).map((l, i) => (
            <tr key={i} style={{ borderBottom: `1px solid ${cor.grade}` }}>
              {colunas.map((c) => (
                <td key={c.t} style={{ textAlign: c.num ? "right" : "left", padding: "6px 8px", whiteSpace: "nowrap" }}>
                  {c.f(l)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      {linhas.length > mostrar && (
        <button style={{ ...botao, marginTop: 8, background: cor.campo, color: cor.texto, border: `1px solid ${cor.bordaCampo}` }}
                onClick={() => setMostrar(mostrar + limite)}>
          Mostrar mais ({linhas.length - mostrar} restantes)
        </button>
      )}
    </div>
  );
}

function Secao({ titulo, dica, acoes, children, aberta = true }) {
  const [abrir, setAbrir] = useState(aberta);
  return (
    <div style={{ ...caixa, display: "grid", gap: 10 }}>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <button onClick={() => setAbrir(!abrir)} style={{ background: "none", border: "none", cursor: "pointer",
          fontWeight: 700, fontSize: 15, color: cor.texto, padding: 0 }}>
          {abrir ? "▾" : "▸"} {titulo}
        </button>
        {dica && <span style={{ fontSize: 12, color: cor.textoSuave }}>{dica}</span>}
        <div style={{ marginLeft: "auto", display: "flex", gap: 6 }}>{acoes}</div>
      </div>
      {abrir && children}
    </div>
  );
}

// no celular o campo ocupa a linha sem passar da tela (o padding entra na largura)
const cheio = { width: "100%", minWidth: 0, maxWidth: "100%", boxSizing: "border-box" };
const encolhe = { flex: "1 1 0", minWidth: 0, width: "100%", boxSizing: "border-box" };
const botaoClaro = { ...botao, background: cor.campo, color: cor.texto, border: `1px solid ${cor.bordaCampo}` };

/** Meses já fechados (o iFood só gera o arquivo de conciliação deles), do mais recente para trás. */
function competencias() {
  const out = [];
  const hoje = new Date();
  for (let i = 1; i <= 24; i++) {
    const d = new Date(hoje.getFullYear(), hoje.getMonth() - i, 1);
    out.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`);
  }
  return out;
}

function Conciliacao({ merchantId, lista, onMudou }) {
  const meses = useMemo(competencias, []);
  const [mes, setMes] = useState(meses[0]);
  const [msg, setMsg] = useState("");
  const [esperando, setEsperando] = useState(false);
  const parar = useRef(false);
  const atual = (lista || []).find((c) => c.competencia === mes);

  useEffect(() => () => {
    parar.current = true;
  }, []);

  // Espera o arquivo ficar pronto com espera crescente (2 s, 4 s ... até 30 s), por no máximo 10 minutos.
  async function esperar() {
    setEsperando(true);
    parar.current = false;
    let espera = 2000;
    const fim = Date.now() + 10 * 60 * 1000;
    try {
      while (!parar.current && Date.now() < fim) {
        await new Promise((r) => setTimeout(r, espera));
        const c = await financeiroApi.atualizarConciliacao(merchantId, mes);
        onMudou();
        if (c?.status === "PRONTO" || c?.status === "ERRO") {
          setMsg(c.status === "PRONTO" ? "Arquivo pronto" : c.erro || "Erro ao gerar o arquivo");
          return;
        }
        espera = Math.min(espera * 2, 30000);
      }
      if (!parar.current) setMsg("O iFood ainda não terminou. Clique em \"Ver se ficou pronto\" daqui a pouco.");
    } catch (e) {
      setMsg(e.message);
    } finally {
      setEsperando(false);
    }
  }

  async function pedir() {
    setMsg("Pedindo o arquivo ao iFood...");
    try {
      const c = await financeiroApi.pedirConciliacao(merchantId, mes);
      onMudou();
      if (c?.status === "PRONTO") setMsg("Arquivo pronto");
      else {
        setMsg("Gerando no iFood...");
        esperar();
      }
    } catch (e) {
      setMsg(e.message);
    }
  }

  async function baixar() {
    try {
      await financeiroApi.baixarConciliacao(merchantId, mes);
    } catch (e) {
      setMsg(e.message);
    }
  }

  return (
    <Secao titulo="Arquivo de conciliação (mensal)"
           dica="arquivo oficial do iFood com todos os lançamentos do mês; só para meses já fechados">
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <select style={campo} value={mes} onChange={(e) => { setMes(e.target.value); setMsg(""); }}>
          {meses.map((m) => <option key={m} value={m}>{m.split("-").reverse().join("/")}</option>)}
        </select>
        <button style={botao} disabled={esperando} onClick={pedir}>
          {atual ? "Gerar de novo" : "Gerar arquivo"}
        </button>
        {atual?.status === "PROCESSANDO" && (
          <button style={botaoClaro} disabled={esperando} onClick={esperar}>Ver se ficou pronto</button>
        )}
        {atual?.status === "PRONTO" && <button style={botaoClaro} onClick={baixar}>Baixar CSV</button>}
        {esperando && <span style={{ fontSize: 12, color: cor.textoSuave }}>⏳ aguardando o iFood...</span>}
        {msg && <span style={{ fontSize: 12, color: cor.textoSuave }}>{msg}</span>}
      </div>
      <Tabela vazio="Nenhum arquivo pedido ainda." linhas={lista} colunas={[
        { t: "Mês", f: (c) => c.competencia.split("-").reverse().join("/") },
        { t: "Situação", f: (c) => (c.status === "PROCESSANDO" ? "Solicitado / processando" : st(c.status)) },
        { t: "Pedido em", f: (c) => quando(c.pedidoEm) },
        { t: "Concluído em", f: (c) => quando(c.prontoEm) },
        { t: "Lançamentos", num: true, f: (c) => inteiro(c.linhas) },
        { t: "Total com impacto no repasse", num: true, f: (c) => <Valor v={c.totalImpacto} /> },
        { t: "Erro", f: (c) => c.erro || "" },
      ]} />
    </Secao>
  );
}

/** Data e hora de agora, atualizadas a cada segundo (o iFood pede nos vídeos de homologação). */
function Relogio() {
  const [agora, setAgora] = useState(() => new Date());
  useEffect(() => {
    const t = setInterval(() => setAgora(new Date()), 1000);
    return () => clearInterval(t);
  }, []);
  return <span>agora: {agora.toLocaleDateString("pt-BR")} {agora.toLocaleTimeString("pt-BR")}</span>;
}

export default function FinanceiroIfood({ mobile }) {
  const [situacao, setSituacao] = useState(null);
  const [merchantId, setMerchantId] = useState("");
  const [[de, ate], setPeriodo] = useState(mesPassado);
  const [dados, setDados] = useState(null);
  const [msg, setMsg] = useState("");
  const [carregando, setCarregando] = useState(false);

  const carregarSituacao = useCallback(async () => {
    try {
      const s = await financeiroApi.situacao();
      setSituacao(s);
      setMerchantId((m) => m || s.lojas?.[0]?.merchant_id || "");
      return s;
    } catch (e) {
      setMsg(e.message);
      return null;
    }
  }, []);

  const carregar = useCallback(async () => {
    if (!merchantId) return;
    await Promise.resolve(); // o estado muda depois do efeito, não dentro dele
    setCarregando(true);
    try {
      setDados(await financeiroApi.resumo(merchantId, de, ate));
      setMsg("");
    } catch (e) {
      setMsg(e.message);
    } finally {
      setCarregando(false);
    }
  }, [merchantId, de, ate]);

  useEffect(() => {
    carregarSituacao();
  }, [carregarSituacao]);

  useEffect(() => {
    carregar();
  }, [carregar]);

  async function coletar() {
    setMsg("Buscando no iFood...");
    try {
      await financeiroApi.coletar(de, ate);
      for (let i = 0; i < 120; i++) {
        await new Promise((r) => setTimeout(r, 3000));
        const s = await carregarSituacao();
        if (s && !s.rodando) break;
      }
      setMsg("Dados atualizados do iFood");
      carregar();
    } catch (e) {
      setMsg(e.message);
    }
  }

  async function csv(tipo) {
    try {
      await financeiroApi.baixarCsv(merchantId, tipo, de, ate);
    } catch (e) {
      setMsg(e.message);
    }
  }

  const lojas = situacao?.lojas || [];
  const lojaAtual = lojas.find((l) => l.merchant_id === merchantId);
  const t = dados?.totais;
  const conferencia = dados?.conferencia || [];
  const conferePorPeriodo = Object.fromEntries(conferencia.map((c) => [`${c.inicio}|${c.fim}`, c]));

  return (
    <div style={{ display: "grid", gap: 14 }}>
      <div style={{ ...caixa, display: "grid", gap: 10 }}>
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <div style={{ fontWeight: 700 }}>Financeiro iFood</div>
          {situacao && (
            <span style={{ fontSize: 12, padding: "2px 8px", borderRadius: 10,
              background: situacao.homologacao ? "var(--rz-tint-amarelo)" : "var(--rz-tint-verde)", color: cor.texto }}>
              {!situacao.configurado ? "app não configurado" : situacao.homologacao ? "ambiente de teste do iFood" : "produção"}
            </span>
          )}
          <span style={{ fontSize: 12, color: cor.textoSuave }}>
            vendas, comissões, taxas, repasses e antecipações direto da API financeira do iFood
          </span>
        </div>
        {situacao?.clientId && (
          <div style={{ fontSize: 12, color: cor.textoSuave, display: "flex", gap: 12, flexWrap: "wrap" }}>
            <span>client_id do app: <code style={{ wordBreak: "break-all" }}>{situacao.clientId}</code></span>
            <Relogio />
          </div>
        )}
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <select style={mobile ? { ...campo, ...cheio } : { ...campo, minWidth: 260, maxWidth: "100%" }} value={merchantId}
                  onChange={(e) => setMerchantId(e.target.value)}>
            {!lojas.length && <option value="">Nenhuma loja coletada ainda</option>}
            {lojas.map((l) => <option key={l.merchant_id} value={l.merchant_id}>{l.nome || l.merchant_id}</option>)}
          </select>
          <div style={{ display: "flex", gap: 8, alignItems: "center", minWidth: 0, ...(mobile ? { width: "100%" } : {}) }}>
            <label style={{ fontSize: 12, color: cor.textoSuave }}>de</label>
            <input type="date" style={mobile ? { ...campo, ...encolhe } : campo} value={de}
                   onChange={(e) => setPeriodo([e.target.value, ate])} />
            <label style={{ fontSize: 12, color: cor.textoSuave }}>até</label>
            <input type="date" style={mobile ? { ...campo, ...encolhe } : campo} value={ate}
                   onChange={(e) => setPeriodo([de, e.target.value])} />
          </div>
          <button style={mobile ? { ...botao, flex: "1 1 auto" } : botao} disabled={situacao?.rodando} onClick={coletar}>
            {situacao?.rodando ? "Buscando no iFood..." : "Buscar no iFood"}
          </button>
          <button style={mobile ? { ...botaoClaro, flex: "1 1 auto" } : botaoClaro} onClick={carregar}>Atualizar tela</button>
        </div>
        <div style={{ fontSize: 12, color: cor.textoSuave, display: "flex", gap: 12, flexWrap: "wrap" }}>
          <span>Última busca: {quando(lojaAtual?.ultima_coleta)}
            {lojaAtual?.de ? ` (período ${dia(lojaAtual.de)} a ${dia(lojaAtual.ate)})` : ""}</span>
          {carregando && <span>carregando...</span>}
          {lojaAtual?.erro && <span style={{ color: cor.ruim }}>⚠ {lojaAtual.erro}</span>}
          {msg && <span>{msg}</span>}
        </div>
      </div>

      {t && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <Cartao titulo="Vendas" valor={inteiro(t.vendas)} sub={`${inteiro(t.concluidas)} concluídas · ${inteiro(t.canceladas)} canceladas`} />
          <Cartao titulo="Valor bruto" valor={reais(t.bruto)} sub={`itens ${reais(t.itens)} + entrega ${reais(t.taxa_entrega)}`} />
          <Cartao titulo="Promoções" valor={reais(Number(t.beneficio_loja) + Number(t.beneficio_ifood) + Number(t.beneficio_outros))}
                  sub={`loja ${reais(t.beneficio_loja)} · iFood ${reais(t.beneficio_ifood)}`} />
          <Cartao titulo="Comissão iFood" valor={reais(t.comissao)} />
          <Cartao titulo="Taxas" valor={reais(Number(t.taxa_pagamento) + Number(t.taxa_servico) + Number(t.outros))}
                  sub={`pagamento ${reais(t.taxa_pagamento)} · serviço ${reais(t.taxa_servico)} · outras ${reais(t.outros)}`} />
          <Cartao titulo="Líquido das vendas" valor={reais(t.saldo)} sub={`custo iFood efetivo ${percentual(t.taxa_efetiva)}`} />
        </div>
      )}

      {dados && (
        <>
          <Secao titulo="Repasses" dica="valor que o iFood deposita (ou cobra) por período de apuração"
                 acoes={<button style={botaoClaro} onClick={() => csv("repasses")}>CSV</button>}>
            <Tabela linhas={dados.repasses} vazio="Nenhum repasse no período." colunas={[
              { t: "Apuração", f: (r) => `${dia(r.apuracao_inicio)} a ${dia(r.apuracao_fim)}` },
              { t: "Tipo", f: (r) => r.tipo },
              { t: "Valor", num: true, f: (r) => <Valor v={r.valor} /> },
              { t: "Situação", f: (r) => st(r.status) },
              { t: "Pagamento", f: (r) => dia(r.data_pagamento) },
              { t: "Conta", f: (r) => {
                if (!r.banco || !["SUCCEED", "PAID", "COMPENSATED"].includes(r.status)) return "—";
                try {
                  const b = JSON.parse(r.banco);
                  return `${b.bankName || ""} ag ${b.branchCode || "—"} cc ${b.accountNumber ? "•••" + String(b.accountNumber).slice(-3) : "—"}`;
                } catch {
                  return "—";
                }
              } },
              { t: "Confere com os lançamentos", f: (r) => {
                const c = conferePorPeriodo[`${r.apuracao_inicio}|${r.apuracao_fim}`];
                if (!c) return "—";
                return c.confere
                  ? <span style={{ color: cor.bom }}>✓ confere</span>
                  : <span style={{ color: cor.ruim }}>✗ diferença {reais(c.diferenca)}</span>;
              } },
            ]} />
          </Secao>

          <Secao titulo="Antecipações" dica="repasse adiantado (D+1 ou D+7) e a taxa cobrada">
            <Tabela linhas={dados.antecipacoes} vazio="Sem antecipação no período (ou a loja não tem plano de antecipação)." colunas={[
              { t: "Apuração", f: (a) => `${dia(a.apuracao_inicio)} a ${dia(a.apuracao_fim)}` },
              { t: "Plano", f: (a) => a.tipo || "—" },
              { t: "Valor original", num: true, f: (a) => <Valor v={a.valor_original} /> },
              { t: "Recebido antecipado", num: true, f: (a) => <Valor v={a.valor_antecipado} /> },
              { t: "Taxa", num: true, f: (a) => <>{reais(a.taxa_valor)} ({a.taxa_percentual != null ? `${Number(a.taxa_percentual).toLocaleString("pt-BR")}%` : "—"})</> },
              { t: "Data original", f: (a) => dia(a.data_original) },
              { t: "Data antecipada", f: (a) => dia(a.data_antecipada) },
              { t: "Dias a menos", num: true, f: (a) => (a.data_original && a.data_antecipada
                ? Math.round((new Date(a.data_original) - new Date(a.data_antecipada)) / 86400000) : "—") },
              { t: "Situação", f: (a) => st(a.status) },
            ]} />
          </Secao>

          <Secao titulo="Lançamentos financeiros" dica="cada crédito e débito; só os com impacto entram no repasse"
                 acoes={<button style={botaoClaro} onClick={() => csv("eventos")}>CSV</button>}>
            <Tabela linhas={dados.eventosPorTipo} vazio="Nenhum lançamento no período." colunas={[
              { t: "Lançamento", f: (e) => e.nome },
              { t: "Com impacto no repasse", num: true, f: (e) => <Valor v={e.comImpacto} /> },
              { t: "Só informativo", num: true, f: (e) => <Valor v={e.informativo} /> },
            ]} />
            <Secao titulo={`Todos os lançamentos (${dados.eventos?.length || 0})`} aberta={false}>
              <Tabela linhas={dados.eventos} colunas={[
                { t: "Período", f: (e) => `${dia(e.periodo_inicio)} a ${dia(e.periodo_fim)}` },
                { t: "Lançamento", f: (e) => e.nome },
                { t: "Gatilho", f: (e) => e.gatilho || "—" },
                { t: "Valor", num: true, f: (e) => <Valor v={e.valor} /> },
                { t: "Impacto", f: (e) => (e.impacto ? "Sim" : "Não") },
                { t: "Repasse previsto", f: (e) => dia(e.repasse_previsto) },
                { t: "Pedido", f: (e) => (e.ref_id ? String(e.ref_id).slice(0, 8) : "—") },
              ]} />
            </Secao>
          </Secao>

          <Secao titulo="Vendas" dica="pedido a pedido, com quem pagou, comissão, taxas e o líquido"
                 acoes={<button style={botaoClaro} onClick={() => csv("vendas")}>CSV</button>}>
            <Tabela linhas={dados.vendas} colunas={[
              { t: "Pedido", f: (v) => v.short_id || String(v.sale_id).slice(0, 8) },
              { t: "Data", f: (v) => quando(v.criado_em) },
              { t: "Situação", f: (v) => st(v.status) },
              { t: "Pagamento", f: (v) => v.pagamento || "—" },
              { t: "Responsável", f: (v) => resp(v.responsavel) },
              { t: "Bruto", num: true, f: (v) => <Valor v={Number(v.itens) + Number(v.taxa_entrega)} /> },
              { t: "Promo loja", num: true, f: (v) => <Valor v={v.beneficio_loja ? -v.beneficio_loja : 0} /> },
              { t: "Promo iFood", num: true, f: (v) => <Valor v={v.beneficio_ifood} /> },
              { t: "Comissão", num: true, f: (v) => <Valor v={v.comissao} /> },
              { t: "Taxas", num: true, f: (v) => <Valor v={Number(v.taxa_pagamento) + Number(v.taxa_servico) + Number(v.outros)} /> },
              { t: "Líquido", num: true, f: (v) => <Valor v={v.saldo} /> },
              { t: "Repasse previsto", f: (v) => dia(v.repasse_previsto) },
            ]} />
          </Secao>

          {merchantId && <Conciliacao merchantId={merchantId} lista={dados.conciliacoes} onMudou={carregar} />}
        </>
      )}
    </div>
  );
}
