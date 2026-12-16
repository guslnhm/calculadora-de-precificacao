import { useMemo, useState } from "react";
import { caixa, campo, cor, FONTES, inteiro, minutos, nomePlataforma, percentual, reais, reaisCurto, seloPlataforma, variacao, vazio } from "./fmt";

/** Cartão de número grande com variação. */
export function Cartao({ titulo, valor, delta, nota, destaque }) {
  return (
    <div style={{ ...caixa, padding: "14px 16px", minWidth: 0, borderColor: destaque || cor.borda }}>
      <div style={{ fontSize: 12, color: cor.textoSuave, textTransform: "uppercase", letterSpacing: 0.4 }}>{titulo}</div>
      <div style={{ fontSize: "clamp(17px, 1.2vw + 12px, 22px)", fontWeight: 600, letterSpacing: "-0.02em", color: cor.texto, margin: "6px 0 4px", lineHeight: 1.2, overflowWrap: "anywhere" }}>
        {valor}
      </div>
      <div style={{ fontSize: 12, display: "flex", gap: 8, flexWrap: "wrap" }}>
        {delta && <span style={{ color: delta.cor, fontWeight: 600 }}>{delta.texto}</span>}
        {nota && <span style={{ color: cor.textoSuave }}>{nota}</span>}
      </div>
    </div>
  );
}

export function Selo({ fonte }) {
  const f = FONTES[fonte];
  if (!f) return null;
  return (
    <span title={f.dica} style={{ fontSize: 10, padding: "2px 6px", borderRadius: 999, border: `1px solid ${cor.borda}`, color: cor.textoSuave, whiteSpace: "nowrap" }}>
      {f.rotulo}
    </span>
  );
}

const COLUNAS = [
  { id: "nome", rotulo: "Loja", valor: (l) => l.nome?.toLowerCase() },
  { id: "faturamento", rotulo: "Faturamento", valor: (l) => l.atual?.faturamento, num: true },
  { id: "vFat", rotulo: "Δ fat.", valor: (l) => l.variacao?.faturamento, num: true },
  { id: "pedidos", rotulo: "Pedidos", valor: (l) => l.atual?.pedidos, num: true },
  { id: "vPed", rotulo: "Δ ped.", valor: (l) => l.variacao?.pedidos, num: true },
  { id: "ticket", rotulo: "Ticket", valor: (l) => l.atual?.ticket, num: true },
  { id: "cancel", rotulo: "Cancel.", valor: (l) => l.atual?.taxaCancelamento, num: true },
  { id: "conversao", rotulo: "Conversão", valor: (l) => l.atual?.conversao, num: true },
  { id: "pronto", rotulo: "% conclusão", valor: (l) => l.pronto?.taxa, num: true },
  { id: "repasse", rotulo: "Repasse", valor: (l) => l.atual?.repasse, num: true },
  { id: "fechada", rotulo: "Fechada", valor: (l) => l.atual?.minutosFechada, num: true },
  { id: "perda", rotulo: "Perda est.", valor: (l) => l.atual?.perdaEstimada, num: true },
];

function Destaques({ titulo, linhas, valor, cor: c, onAbrir }) {
  return (
    <div style={{ ...caixa, minWidth: 0 }}>
      <div style={{ fontWeight: 700, marginBottom: 10 }}>{titulo}</div>
      {linhas.length === 0 && <div style={{ color: cor.textoSuave, fontSize: 13 }}>Nada a destacar.</div>}
      {linhas.map((l) => (
        <div key={l.chave} onClick={() => onAbrir(l)} style={{ cursor: "pointer", display: "flex", justifyContent: "space-between", gap: 10, fontSize: 13, padding: "5px 0", borderTop: `1px solid ${cor.grade}` }}>
          <span style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{l.nome}</span>
          <span style={{ color: c, fontWeight: 600, whiteSpace: "nowrap" }}>{valor(l)}</span>
        </div>
      ))}
    </div>
  );
}

export default function Carteira({ dados, onAbrirLoja, mobile = false, clientes, clienteId, onCliente }) {
  const [busca, setBusca] = useState("");
  const [ordem, setOrdem] = useState({ id: "faturamento", desc: true });
  const cliente = clientes?.find((c) => String(c.id) === String(clienteId)) || null;
  const doCliente = useMemo(
    () => (dados?.linhas || []).filter((l) => !cliente || cliente.chaves.includes(l.chave)),
    [dados, cliente],
  );

  const linhas = useMemo(() => {
    const t = busca.trim().toLowerCase();
    const col = COLUNAS.find((c) => c.id === ordem.id);
    return doCliente
      .filter((l) => !t || (l.nome || "").toLowerCase().includes(t))
      .sort((a, b) => {
        const va = col.valor(a);
        const vb = col.valor(b);
        if (vazio(va) && vazio(vb)) return 0;
        if (vazio(va)) return 1;
        if (vazio(vb)) return -1;
        const r = col.num ? Number(va) - Number(vb) : String(va).localeCompare(String(vb));
        return ordem.desc ? -r : r;
      });
  }, [doCliente, busca, ordem]);

  if (!dados) return null;
  const t = cliente ? somarTotais(doCliente) : dados.totais || {};
  const comDados = doCliente.filter((l) => l.atual?.faturamento != null && l.anterior?.faturamento != null);
  const quedas = [...comDados].filter((l) => Number(l.variacao?.faturamento) < 0)
    .sort((a, b) => a.variacao.faturamento - b.variacao.faturamento).slice(0, 5);
  const altas = [...comDados].filter((l) => Number(l.variacao?.faturamento) > 0)
    .sort((a, b) => b.variacao.faturamento - a.variacao.faturamento).slice(0, 5);
  const fechadas = doCliente.filter((l) => Number(l.atual?.perdaEstimada) > 0)
    .sort((a, b) => b.atual.perdaEstimada - a.atual.perdaEstimada).slice(0, 5);

  return (
    <div style={{ display: "grid", gap: 16, minWidth: 0, gridTemplateColumns: "minmax(0, 1fr)" }}>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(140px, 100%), 1fr))", gap: 12 }}>
        <Cartao titulo="Faturamento" valor={reaisCurto(t.faturamento)} delta={variacao(t.variacaoFaturamento)} nota="vs período anterior" />
        <Cartao titulo="Pedidos" valor={inteiro(t.pedidos)} delta={variacao(t.variacaoPedidos)} nota="vs período anterior" />
        <Cartao titulo="Ticket médio" valor={reais(t.ticket)} />
        <Cartao titulo="Cancelamentos" valor={inteiro(t.cancelamentos)} />
        <Cartao titulo="Perda estimada" valor={reaisCurto(t.perdaEstimada)} nota={`${minutos(t.minutosFechada)} fechadas`} destaque={Number(t.perdaEstimada) > 0 ? "#F2B79B" : undefined} />
        <Cartao titulo="Lojas com dados" valor={inteiro(t.lojas)} />
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(260px, 100%), 1fr))", gap: 12 }}>
        <Destaques titulo="▼ Maiores quedas" onAbrir={onAbrirLoja} linhas={quedas} cor={cor.ruim} valor={(l) => variacao(l.variacao.faturamento).texto} />
        <Destaques titulo="▲ Maiores altas" onAbrir={onAbrirLoja} linhas={altas} cor={cor.bom} valor={(l) => variacao(l.variacao.faturamento).texto} />
        <Destaques titulo="Mais vendas perdidas (fechada)" onAbrir={onAbrirLoja} linhas={fechadas} cor={cor.texto} valor={(l) => `${reais(l.atual.perdaEstimada, true)} · ${minutos(l.atual.minutosFechada)}`} />
      </div>

      <div style={caixa}>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12, alignItems: "center" }}>
          {clientes && clientes.length > 0 && (
            <select value={clienteId || ""} onChange={(e) => onCliente(e.target.value)} aria-label="Cliente"
                    style={{ ...campo, flex: mobile ? "1 1 100%" : undefined, fontWeight: cliente ? 600 : 400 }}>
              <option value="">Todos os clientes</option>
              {clientes.map((c) => <option key={c.id} value={c.id}>{c.nome}</option>)}
            </select>
          )}
          <input placeholder="Buscar loja..." value={busca} onChange={(e) => setBusca(e.target.value)}
                 style={{ ...campo, flex: mobile ? "1 1 100%" : undefined }} />
          {mobile && (
            <select value={`${ordem.id}:${ordem.desc ? "d" : "a"}`} style={{ ...campo, flex: 1 }} aria-label="Ordenar por"
                    onChange={(e) => { const [id, d] = e.target.value.split(":"); setOrdem({ id, desc: d === "d" }); }}>
              {ORDENS_MOBILE.map((o) => <option key={o.v} value={o.v}>{o.rotulo}</option>)}
            </select>
          )}
          <span style={{ color: cor.textoSuave, fontSize: 12, marginLeft: "auto" }}>
            {linhas.length} loja(s){mobile ? "" : " · clique numa loja para ver o boletim"}
          </span>
        </div>
        {mobile && <ListaMobile linhas={linhas} onAbrirLoja={onAbrirLoja} />}
        <div style={{ overflowX: "auto", display: mobile ? "none" : undefined }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13 }}>
            <thead>
              <tr>
                {COLUNAS.map((c) => (
                  <th
                    key={c.id}
                    onClick={() => setOrdem((o) => ({ id: c.id, desc: o.id === c.id ? !o.desc : c.num }))}
                    style={{ border: "none", textAlign: c.num ? "right" : "left", padding: "8px 10px", color: cor.textoSuave, fontWeight: 600, cursor: "pointer", whiteSpace: "nowrap", borderBottom: `1px solid ${cor.borda}` }}
                  >
                    {c.rotulo} {ordem.id === c.id ? (ordem.desc ? "↓" : "↑") : ""}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {linhas.map((l) => {
                const a = l.atual || {};
                const vf = variacao(l.variacao?.faturamento);
                const vp = variacao(l.variacao?.pedidos);
                return (
                  <tr key={l.chave} onClick={() => onAbrirLoja(l)} style={{ cursor: "pointer", borderBottom: `1px solid ${cor.grade}` }}
                      onMouseEnter={(e) => (e.currentTarget.style.background = cor.campo)}
                      onMouseLeave={(e) => (e.currentTarget.style.background = "transparent")}>
                    <td style={{ border: "none", padding: "8px 10px", maxWidth: 280 }}>
                      <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
                        <span style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{l.nome}</span>
                        {(l.plataformas || []).map((p) => <span key={p} style={seloPlataforma(p)}>{nomePlataforma(p)}</span>)}
                        <Selo fonte={a.fonte} />
                      </div>
                    </td>
                    <td style={td}>{reais(a.faturamento)}</td>
                    <td style={{ ...td, color: vf.cor }}>{vf.texto}</td>
                    <td style={td}>{inteiro(a.pedidos)}</td>
                    <td style={{ ...td, color: vp.cor }}>{vp.texto}</td>
                    <td style={td}>{reais(a.ticket)}</td>
                    <td style={td}>{percentual(a.taxaCancelamento)}</td>
                    <td style={td}>{percentual(a.conversao)}</td>
                    <td style={td} title={l.pronto ? `${l.pronto.prontos} de ${l.pronto.concluidos} pedidos concluídos marcados como pronto` : "iFood: pedidos marcados como pronto ÷ concluídos"}>{percentual(l.pronto?.taxa)}</td>
                    <td style={td}>{reais(a.repasse, true)}</td>
                    <td style={td}>{a.minutosFechada ? minutos(a.minutosFechada) : "—"}</td>
                    <td style={{ ...td, color: Number(a.perdaEstimada) > 0 ? cor.ruim : cor.textoSuave }}>{Number(a.perdaEstimada) > 0 ? reais(a.perdaEstimada, true) : "—"}</td>
                  </tr>
                );
              })}
              {linhas.length === 0 && (
                <tr><td colSpan={COLUNAS.length} style={{ border: "none", padding: 20, textAlign: "center", color: cor.textoSuave }}>Sem dados neste período.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

const td = { border: "none", padding: "8px 10px", textAlign: "right", whiteSpace: "nowrap" };

const num = (v) => (v == null || Number.isNaN(Number(v)) ? 0 : Number(v));
const pct = (a, b) => (b ? Math.round((a / b - 1) * 1000) / 10 : null);

/** Totais da carteira filtrada por cliente (o servidor manda os totais da carteira toda). */
function somarTotais(linhas) {
  const s = (f) => linhas.reduce((acc, l) => acc + num(f(l)), 0);
  const fat = s((l) => l.atual?.faturamento);
  const ped = s((l) => l.atual?.pedidos);
  const comAnterior = linhas.filter((l) => l.anterior?.faturamento != null);
  const fatAntes = comAnterior.reduce((acc, l) => acc + num(l.anterior.faturamento), 0);
  const fatAgora = comAnterior.reduce((acc, l) => acc + num(l.atual?.faturamento), 0);
  const pedAntes = comAnterior.reduce((acc, l) => acc + num(l.anterior?.pedidos), 0);
  const pedAgora = comAnterior.reduce((acc, l) => acc + num(l.atual?.pedidos), 0);
  return {
    faturamento: fat,
    pedidos: ped,
    ticket: ped ? fat / ped : null,
    cancelamentos: s((l) => l.atual?.cancelamentos),
    perdaEstimada: s((l) => l.atual?.perdaEstimada),
    minutosFechada: s((l) => l.atual?.minutosFechada),
    lojas: linhas.filter((l) => l.atual?.faturamento != null).length,
    variacaoFaturamento: pct(fatAgora, fatAntes),
    variacaoPedidos: pct(pedAgora, pedAntes),
  };
}

const ORDENS_MOBILE = [
  { v: "faturamento:d", rotulo: "Maior faturamento" },
  { v: "vFat:a", rotulo: "Maior queda" },
  { v: "vFat:d", rotulo: "Maior alta" },
  { v: "pedidos:d", rotulo: "Mais pedidos" },
  { v: "conversao:a", rotulo: "Menor conversão" },
  { v: "perda:d", rotulo: "Mais vendas perdidas" },
  { v: "nome:a", rotulo: "Nome (A–Z)" },
];

/** No celular, cada loja vira um cartão: nome e faturamento em destaque, o resto numa linha abaixo. */
function ListaMobile({ linhas, onAbrirLoja }) {
  if (linhas.length === 0) {
    return <div style={{ padding: 20, textAlign: "center", color: cor.textoSuave }}>Sem dados neste período.</div>;
  }
  return (
    <div style={{ display: "grid", margin: "0 -4px" }}>
      {linhas.map((l) => {
        const a = l.atual || {};
        const vf = variacao(l.variacao?.faturamento);
        const extras = [
          a.pedidos != null && `${inteiro(a.pedidos)} ped.`,
          a.ticket != null && `ticket ${reais(a.ticket)}`,
          a.conversao != null && `conv. ${percentual(a.conversao)}`,
        ].filter(Boolean);
        const perda = Number(a.perdaEstimada) > 0;
        return (
          <button key={l.chave} onClick={() => onAbrirLoja(l)}
                  style={{ display: "grid", gridTemplateColumns: "minmax(0, 1fr) auto", gap: "4px 12px", alignItems: "center",
                           textAlign: "left", width: "100%", background: "none", border: "none", borderTop: `1px solid ${cor.grade}`,
                           padding: "12px 4px", cursor: "pointer", color: cor.texto }}>
            <span style={{ fontWeight: 600, fontSize: 14, lineHeight: 1.3, display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }}>
              {l.nome}
            </span>
            <span style={{ textAlign: "right", fontWeight: 600, fontSize: 15, whiteSpace: "nowrap" }}>{reaisCurto(a.faturamento)}</span>
            <span style={{ display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap", fontSize: 12, color: cor.textoSuave }}>
              {(l.plataformas || []).map((p) => <span key={p} style={seloPlataforma(p)}>{nomePlataforma(p)}</span>)}
              {extras.join(" · ")}
              {perda && <span style={{ color: cor.ruim }}>· perda {reaisCurto(a.perdaEstimada)}</span>}
            </span>
            <span style={{ textAlign: "right", fontSize: 12, fontWeight: 600, color: vf.cor, whiteSpace: "nowrap" }}>{vf.texto}</span>
          </button>
        );
      })}
    </div>
  );
}
