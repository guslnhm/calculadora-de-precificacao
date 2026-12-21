import { useState } from "react";
import { painelApi } from "../../../services/api";
import { botao, campo, cor, dataCurta, inteiro, percentual, reais } from "../fmt";

// Tabela "semana a semana" do acompanhamento (no formato da análise manual da equipe): meses, a base de antes e as
// semanas depois da alteração, com setas contra a linha anterior do mesmo grupo. Visitas e conversão são lançadas
// do Portal aqui mesmo, por semana.

const META = 0.15;

function seta(atual, anterior, { inverso = false } = {}) {
  if (atual == null || anterior == null) return { s: "", c: undefined };
  const a = Number(atual);
  const b = Number(anterior);
  if (Math.abs(a - b) < 1e-9) return { s: "= ", c: undefined };
  const subiu = a > b;
  const bom = inverso ? !subiu : subiu;
  return { s: subiu ? "↑ " : "↓ ", c: bom ? cor.bom : cor.ruim };
}

function Celula({ v, ant, fmt, neutra, inverso }) {
  const { s, c } = neutra ? { s: "", c: undefined } : seta(v, ant, { inverso });
  return (
    <td style={{ padding: "9px 10px", textAlign: "right", whiteSpace: "nowrap", color: c || (neutra ? cor.textoSuave : cor.texto),
                 fontWeight: c ? 700 : 400 }}>
      {v == null ? "—" : `${s}${fmt(v)}`}
    </td>
  );
}

function ConversaoCelula({ linha, chave, exportando, onSalvo }) {
  const [editando, setEditando] = useState(false);
  const [visitas, setVisitas] = useState(linha.visitas ?? "");
  const [conv, setConv] = useState(linha.conversao != null ? String((Number(linha.conversao) * 100).toFixed(2)).replace(".", ",") : "");
  const [erro, setErro] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const podeLancar = linha.editavel && !exportando;

  async function salvar(e) {
    e.preventDefault();
    const c = conv.trim() === "" ? null : Number(conv.replace(",", ".")) / 100;
    const v = String(visitas).trim() === "" ? null : Number(String(visitas).replace(/\./g, ""));
    if ((c != null && (Number.isNaN(c) || c < 0 || c > 1)) || (v != null && (Number.isNaN(v) || v < 0))) {
      setErro("Confira os números");
      return;
    }
    setOcupado(true);
    try {
      await painelApi.salvarSemanaAcomp(chave, linha.inicio, { visitas: v, conversao: c, portal: true });
      setEditando(false);
      onSalvo();
    } catch (err) {
      setErro(err.message);
    } finally {
      setOcupado(false);
    }
  }

  if (editando) {
    return (
      <td colSpan={2} style={{ padding: "6px 10px" }}>
        <form onSubmit={salvar} style={{ display: "flex", gap: 6, alignItems: "center", justifyContent: "flex-end", flexWrap: "wrap" }}>
          <input aria-label="Conversão (%)" placeholder="conv. %" value={conv} onChange={(e) => setConv(e.target.value)} autoFocus
                 inputMode="decimal" style={{ ...campo, width: 74, padding: "6px 8px" }} />
          <input aria-label="Visitas" placeholder="visitas" value={visitas} onChange={(e) => setVisitas(e.target.value)}
                 inputMode="numeric" style={{ ...campo, width: 74, padding: "6px 8px" }} />
          <button type="submit" disabled={ocupado} style={{ ...botao, padding: "6px 10px" }}>{ocupado ? "…" : "Salvar"}</button>
          <button type="button" onClick={() => setEditando(false)}
                  style={{ ...botao, padding: "6px 10px", background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>×</button>
          {erro && <span style={{ fontSize: 11.5, color: cor.ruim, width: "100%", textAlign: "right" }}>{erro}</span>}
        </form>
      </td>
    );
  }
  const c = linha.conversao;
  return (
    <>
      <td style={{ padding: "9px 10px", textAlign: "right", whiteSpace: "nowrap" }}>
        {c != null ? (
          <button type="button" disabled={!podeLancar} onClick={() => setEditando(true)} title={podeLancar ? "Editar visitas e conversão" : undefined}
                  style={{ all: "unset", cursor: podeLancar ? "pointer" : "default", color: Number(c) >= META ? cor.bom : cor.ruim, fontWeight: 700 }}>
            {percentual(c, 2)} <span style={{ fontSize: 10.5 }}>{Number(c) >= META ? "BOA" : "ABAIXO"}</span>
          </button>
        ) : podeLancar ? (
          <button type="button" onClick={() => setEditando(true)}
                  style={{ font: "inherit", fontSize: 12, fontWeight: 600, color: cor.destaque, background: "transparent",
                           border: `1px solid ${cor.borda}`, borderRadius: 8, padding: "4px 10px", cursor: "pointer" }}>
            + lançar
          </button>
        ) : <span style={{ color: cor.textoSuave }}>—</span>}
      </td>
      <td style={{ padding: "9px 10px", textAlign: "right", whiteSpace: "nowrap", color: linha.visitasCalculada ? cor.textoSuave : cor.texto }}>
        {linha.visitas == null ? "—" : `${linha.visitasCalculada ? "≈ " : ""}${inteiro(linha.visitas)}`}
      </td>
    </>
  );
}

export default function TabelaAcomp({ dados, chave, exportando, onSalvo }) {
  const meses = (dados.meses || []).map((m) => ({ ...m, grupo: "mes", visitasCalculada: m.visitas != null }));
  const base = [
    { ...dados.antes, grupo: "base", rotulo: "Média 4 semanas antes", sub: `${dataCurta(dados.antes.inicio)} a ${dataCurta(dados.antes.fim)} · base da comparação`, neutra: true },
    { ...dados.semanaAntes, grupo: "base", sub: `${dataCurta(dados.semanaAntes.inicio)} a ${dataCurta(dados.semanaAntes.fim)}`, neutra: true, editavel: true },
  ];
  const semanas = dados.semanas.map((s) => ({
    ...s, grupo: "semana", editavel: true, neutra: !s.completa,
    rotulo: s.completa ? s.rotulo : `${s.rotulo} · em andamento`,
    sub: `${dataCurta(s.inicio)} a ${dataCurta(s.fim)}${s.completa ? "" : ` · ${s.dias} de 7 dias`}`,
  }));
  const linhas = [...meses, ...base, ...semanas];
  const anterior = (i) => {
    const l = linhas[i];
    if (l.grupo === "mes") return i > 0 && linhas[i - 1].grupo === "mes" ? linhas[i - 1] : null;
    if (l.grupo === "semana") return i > 0 && (linhas[i - 1].grupo === "semana" || linhas[i - 1].rotulo === "Semana antes") ? linhas[i - 1] : null;
    return null;
  };
  const th = { padding: "9px 10px", textAlign: "right", fontWeight: 600, fontSize: 12, color: cor.textoSuave, background: cor.campo, whiteSpace: "nowrap" };
  return (
    <div style={{ overflowX: "auto", border: `1px solid ${cor.borda}`, borderRadius: 12 }}>
      <table style={{ width: "100%", minWidth: 900, borderCollapse: "collapse", fontSize: 13.5 }}>
        <thead>
          <tr>
            <th scope="col" style={{ ...th, textAlign: "left", width: "24%" }}>Período</th>
            <th scope="col" style={th}>Vendas</th>
            <th scope="col" style={th}>Faturamento</th>
            <th scope="col" style={th}>Ticket</th>
            <th scope="col" style={th}>Conversão</th>
            <th scope="col" style={th}>Visitas</th>
            <th scope="col" style={th}>Novos clientes</th>
            <th scope="col" style={th}>Cancelados</th>
          </tr>
        </thead>
        <tbody>
          {linhas.map((l, i) => {
            const ant = anterior(i);
            const neutra = l.neutra || !ant;
            const separa = l.grupo === "base" && linhas[i - 1]?.grupo === "mes";
            const fundo = !l.completa ? cor.campo : undefined;
            return (
              <tr key={`${l.grupo}-${l.inicio}`} style={{ borderTop: separa ? `2px solid ${cor.borda}` : `1px solid ${cor.borda}`, background: fundo }}>
                <th scope="row" style={{ padding: "9px 10px", textAlign: "left", fontWeight: 400 }}>
                  <div style={{ fontWeight: 700 }}>{l.rotulo}</div>
                  <div style={{ fontSize: 11.5, color: cor.textoSuave }}>{l.sub || `${dataCurta(l.inicio)} a ${dataCurta(l.fim)}`}</div>
                </th>
                <Celula v={l.pedidos} ant={ant?.pedidos} fmt={(v) => inteiro(v)} neutra={neutra} />
                <Celula v={l.faturamento} ant={ant?.faturamento} fmt={(v) => reais(v, true)} neutra={neutra} />
                <Celula v={l.ticket} ant={ant?.ticket} fmt={(v) => reais(v)} neutra={neutra} />
                <ConversaoCelula key={`${l.inicio}-${l.conversao}-${l.visitas}`} linha={l} chave={chave} exportando={exportando} onSalvo={onSalvo} />
                <Celula v={l.novosClientes} ant={ant?.novosClientes} fmt={(v) => inteiro(v)} neutra={neutra} />
                <Celula v={l.cancelamentos} ant={ant?.cancelamentos} fmt={(v) => (l.grupo === "base" && l.rotulo.startsWith("Média")
                  ? Number(v).toLocaleString("pt-BR", { maximumFractionDigits: 1 }) : inteiro(v))} neutra={neutra} inverso />
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
