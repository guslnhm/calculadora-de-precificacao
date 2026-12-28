import { useEffect, useMemo, useState } from "react";
import { cardapioApi } from "../../services/api";
import { cores, s } from "../monitor/ui";

// Como cada loja recebe o aviso de item pausado no grupo do WhatsApp.
const MODOS = [
  { valor: "CAMPEOES", rotulo: "Só campeões (top 5)", dica: "Avisa na hora só quando um dos 5 mais vendidos é pausado." },
  { valor: "TODOS", rotulo: "Todos os itens", dica: "Avisa qualquer item pausado e marca os que são do top 5." },
];

/** Dois botões lado a lado: só campeões / todos os itens. */
export function SeletorModo({ valor, onTrocar, desabilitado, rotulo }) {
  return (
    <div role="radiogroup" aria-label={rotulo || "Aviso de item pausado"} style={{ display: "inline-flex", border: `1px solid ${cores.bordaCampo}`, borderRadius: "999px", overflow: "hidden" }}>
      {MODOS.map((m) => {
        const ativo = valor === m.valor;
        return (
          <button
            key={m.valor}
            type="button"
            role="radio"
            aria-checked={ativo}
            title={m.dica}
            disabled={desabilitado}
            onClick={() => !ativo && onTrocar(m.valor)}
            style={{
              padding: "4px 12px",
              fontSize: "13px",
              border: "none",
              cursor: desabilitado ? "wait" : "pointer",
              background: ativo ? cores.destaque : "transparent",
              color: ativo ? "#fff" : cores.texto,
              fontWeight: ativo ? "bold" : "normal",
            }}
          >
            {m.rotulo}
          </button>
        );
      })}
    </div>
  );
}

function useModos() {
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  useEffect(() => {
    let vivo = true;
    cardapioApi
      .avisoModos()
      .then((d) => vivo && setDados(d))
      .catch((e) => vivo && setErro(e.message));
    return () => {
      vivo = false;
    };
  }, []);
  async function trocar(merchantId, modo) {
    const salvo = await cardapioApi.salvarAvisoModo(merchantId, modo);
    setDados((d) => ({
      ...d,
      lojas: d.lojas.map((l) => (l.merchantId === merchantId ? { ...l, modo: salvo.modo, padrao: false, atualizadoPor: salvo.atualizadoPor } : l)),
    }));
  }
  return { dados, erro, trocar };
}

/** Linha de uma loja: nome + seletor, com o "salvando…" e o erro dela. */
function LinhaLoja({ loja, onTrocar }) {
  const [estado, setEstado] = useState("");
  async function trocar(modo) {
    setEstado("salvando…");
    try {
      await onTrocar(loja.merchantId, modo);
      setEstado("salvo ✓");
      setTimeout(() => setEstado(""), 1500);
    } catch (e) {
      setEstado(`não salvou: ${e.message}`);
    }
  }
  return (
    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "10px", flexWrap: "wrap", padding: "8px 0", borderTop: `1px solid ${cores.borda}` }}>
      <span style={{ fontSize: "14px" }}>
        {loja.nome}
        {loja.padrao && <span style={{ ...s.suave, marginLeft: "6px" }}>(padrão)</span>}
      </span>
      <span style={{ display: "inline-flex", alignItems: "center", gap: "8px" }}>
        {estado && <span style={{ ...s.suave, color: estado.startsWith("não") ? cores.vermelho : cores.textoSuave }}>{estado}</span>}
        <SeletorModo valor={loja.modo} onTrocar={trocar} desabilitado={estado === "salvando…"} rotulo={`Aviso de item pausado: ${loja.nome}`} />
      </span>
    </div>
  );
}

/** Card da tela "todas as lojas": escolhe, loja por loja, como o aviso de item pausado chega no grupo. */
export function AvisosPorLoja() {
  const { dados, erro, trocar } = useModos();
  const [filtro, setFiltro] = useState("");
  const lojas = useMemo(() => {
    const f = filtro.trim().toLowerCase();
    return (dados?.lojas || []).filter((l) => !f || l.nome.toLowerCase().includes(f));
  }, [dados, filtro]);
  const todos = (dados?.lojas || []).filter((l) => l.modo === "TODOS").length;
  const total = dados?.lojas?.length || 0;
  return (
    <details style={{ ...s.card, marginBottom: "16px" }}>
      <summary style={{ cursor: "pointer", display: "flex", justifyContent: "space-between", gap: "8px", flexWrap: "wrap", alignItems: "baseline" }}>
        <h3 style={{ ...s.cardTitulo, display: "inline", margin: 0 }}>Aviso de item pausado no WhatsApp</h3>
        <span style={s.suave}>
          {erro ? "não carregou" : dados === null ? "carregando…" : `${total - todos} só campeões · ${todos} todos os itens`}
        </span>
      </summary>
      <div style={{ ...s.suave, margin: "10px 0" }}>
        <b>Só campeões (top 5):</b> alerta sério na hora só quando um dos 5 mais vendidos é pausado; o resto aparece na contagem do resumo da manhã.
        <br />
        <b>Todos os itens:</b> avisa na hora qualquer item pausado, com 🏆 TOP 5 nos campeões, e o resumo da manhã lista cada item pausado.
        {dados?.padrao && <><br />Loja sem escolha segue o padrão: {MODOS.find((m) => m.valor === dados.padrao)?.rotulo.toLowerCase()}.</>}
      </div>
      {erro && <div style={s.erro}>{erro}</div>}
      {dados && (
        <>
          <input
            style={{ ...s.input, maxWidth: "320px", marginBottom: "6px" }}
            placeholder="Filtrar loja…"
            value={filtro}
            onChange={(e) => setFiltro(e.target.value)}
            aria-label="Filtrar loja"
          />
          {lojas.map((l) => (
            <LinhaLoja key={l.merchantId} loja={l} onTrocar={trocar} />
          ))}
          {lojas.length === 0 && <div style={s.suave}>Nenhuma loja com esse nome.</div>}
        </>
      )}
    </details>
  );
}

/** Seletor de uma loja só (no card de top 5 da loja). */
export function ModoDaLoja({ merchantId }) {
  const { dados, trocar } = useModos();
  const [estado, setEstado] = useState("");
  const loja = dados?.lojas?.find((l) => l.merchantId === merchantId);
  if (!loja) return null;
  async function mudar(modo) {
    setEstado("salvando…");
    try {
      await trocar(merchantId, modo);
      setEstado("");
    } catch (e) {
      setEstado(`não salvou: ${e.message}`);
    }
  }
  return (
    <div style={{ display: "flex", alignItems: "center", gap: "8px", flexWrap: "wrap", marginTop: "10px" }}>
      <span style={s.suave}>Aviso no WhatsApp:</span>
      <SeletorModo valor={loja.modo} onTrocar={mudar} desabilitado={estado === "salvando…"} />
      {estado && <span style={{ ...s.suave, color: estado.startsWith("não") ? cores.vermelho : undefined }}>{estado}</span>}
    </div>
  );
}
