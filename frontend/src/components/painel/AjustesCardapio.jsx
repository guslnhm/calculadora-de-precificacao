import { useState } from "react";
import { hojeIso } from "./ajustes";
import { painelApi } from "../../services/api";
import { COR_AJUSTE, COR_ALT_99, COR_ALT_IFOOD, botao, caixa, campo, cor, dataCurta } from "./fmt";

// Ajustes no cardápio: marcas menores nos gráficos do boletim (várias por período), cada uma com o dia e a
// descrição do que a consultoria ajustou. A "alteração de cardápio" (mudança grande, recordes contam a partir
// dela) continua no botão do cabeçalho.

const MAX = 500;

/** Linha de legenda das marcas, mostrada acima dos gráficos quando há alguma. */
export function LegendaMarcas({ ifood, n99, ajustes }) {
  if (!ifood && !n99 && !ajustes) return null;
  return (
    <div style={{ display: "flex", gap: 16, flexWrap: "wrap", fontSize: 12, color: cor.textoSuave, alignItems: "center" }}>
      {ifood && (
        <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
          <span style={{ display: "inline-block", width: 10, height: 10, borderRadius: 5, background: COR_ALT_IFOOD }} />
          Alteração de cardápio no iFood
        </span>
      )}
      {n99 && (
        <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
          <span style={{ display: "inline-block", width: 10, height: 10, borderRadius: 5, background: COR_ALT_99 }} />
          Alteração de cardápio na 99
        </span>
      )}
      {ajustes && (
        <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
          <span style={{ display: "inline-block", width: 8, height: 8, transform: "rotate(45deg)", background: COR_AJUSTE }} />
          Ajuste no cardápio · passe o mouse no gráfico para ler o que foi feito
        </span>
      )}
    </div>
  );
}

function Formulario({ inicial, min, onSalvar, onCancelar }) {
  const [dia, setDia] = useState(inicial.dia);
  const [descricao, setDescricao] = useState(inicial.descricao || "");
  const [msg, setMsg] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const hoje = hojeIso();

  async function salvar(e) {
    e.preventDefault();
    if (!descricao.trim()) {
      setMsg("Escreva o que foi ajustado.");
      return;
    }
    setOcupado(true);
    setMsg("");
    try {
      await onSalvar({ dia, descricao: descricao.trim() });
    } catch (err) {
      setMsg(err.message);
      setOcupado(false);
    }
  }

  return (
    <form onSubmit={salvar} style={{ display: "grid", gap: 8, padding: 12, borderRadius: 10, background: cor.campo, border: `1px solid ${cor.borda}` }}>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-start" }}>
        <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
          Dia do ajuste
          <input type="date" value={dia} min={min} max={hoje} required onChange={(e) => setDia(e.target.value)}
                 style={{ ...campo, width: 150 }} />
        </label>
        <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave, flex: "1 1 320px" }}>
          O que foi ajustado
          <textarea value={descricao} maxLength={MAX} rows={2} autoFocus
                    placeholder="Ex.: fotos novas nas pizzas salgadas; descrição do combo família reescrita"
                    onChange={(e) => setDescricao(e.target.value)}
                    style={{ ...campo, width: "100%", boxSizing: "border-box", resize: "vertical", fontFamily: "inherit" }} />
          <span style={{ fontSize: 11, textAlign: "right" }}>{descricao.length}/{MAX}</span>
        </label>
      </div>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <button type="submit" disabled={ocupado} style={botao}>{ocupado ? "Salvando…" : "Salvar ajuste"}</button>
        <button type="button" onClick={onCancelar}
                style={{ ...botao, background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>Cancelar</button>
        {msg && <span style={{ fontSize: 12, color: cor.ruim }}>{msg}</span>}
      </div>
    </form>
  );
}

/**
 * Bloco do boletim (só equipe): lança, edita e exclui ajustes. Com lojas somadas só lista (lançar é por loja).
 * O dia sugerido é hoje, se cair no período escolhido; senão, o último dia do período.
 */
export function BlocoAjustes({ chave, periodo, de, ajustes, onMudou, podeLancar }) {
  const [novo, setNovo] = useState(false);
  const [editando, setEditando] = useState(null);
  const [excluindo, setExcluindo] = useState(null);
  const [verTodos, setVerTodos] = useState(false);
  const hoje = hojeIso();
  const diaSugerido = periodo && hoje >= periodo.inicio && hoje <= periodo.fim ? hoje
    : periodo && periodo.fim < hoje ? periodo.fim : hoje;
  const lista = [...ajustes].sort((a, b) => (a.dia === b.dia ? b.id - a.id : a.dia < b.dia ? 1 : -1));
  const mostrados = verTodos ? lista : lista.slice(0, 5);

  async function excluir(id) {
    await painelApi.excluirAjusteCardapio(id);
    setExcluindo(null);
    onMudou();
  }

  const link = { background: "none", border: "none", padding: 0, cursor: "pointer", fontSize: 12, fontWeight: 600 };
  return (
    <div style={{ ...caixa, minWidth: 0, display: "grid", gap: 10 }}>
      <div style={{ display: "flex", alignItems: "baseline", gap: "4px 10px", flexWrap: "wrap" }}>
        <span style={{ display: "inline-block", width: 9, height: 9, transform: "rotate(45deg)", background: COR_AJUSTE, alignSelf: "center" }} />
        <span style={{ fontWeight: 700 }}>Ajustes no cardápio</span>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>
          {ajustes.length === 0 ? "nenhum nos períodos dos gráficos"
            : `${ajustes.length} ${ajustes.length === 1 ? "ajuste" : "ajustes"} nos períodos dos gráficos`}
          {" · "}mudanças menores, para analisar o antes e o depois (não mexem nos recordes)
        </span>
        {podeLancar && !novo && (
          <button type="button" onClick={() => { setNovo(true); setEditando(null); }} style={{ ...botao, marginLeft: "auto", padding: "6px 12px" }}>
            + Novo ajuste
          </button>
        )}
      </div>

      {novo && (
        <Formulario inicial={{ dia: diaSugerido }} min={de} onCancelar={() => setNovo(false)}
                    onSalvar={async (d) => {
                      await painelApi.criarAjusteCardapio({ chave, ...d });
                      setNovo(false);
                      onMudou();
                    }} />
      )}

      {mostrados.length > 0 && (
        <div style={{ display: "grid" }}>
          {mostrados.map((a) => (editando === a.id ? (
            <div key={a.id} style={{ padding: "6px 0" }}>
              <Formulario inicial={a} min={de} onCancelar={() => setEditando(null)}
                          onSalvar={async (d) => {
                            await painelApi.editarAjusteCardapio(a.id, d);
                            setEditando(null);
                            onMudou();
                          }} />
            </div>
          ) : (
            <div key={a.id} style={{ display: "flex", gap: 12, alignItems: "baseline", padding: "7px 0", borderTop: `1px solid ${cor.grade}`, fontSize: 13 }}>
              <b style={{ whiteSpace: "nowrap", minWidth: 42 }}>{dataCurta(a.dia)}</b>
              <span style={{ flex: 1, minWidth: 0, overflowWrap: "anywhere" }}>
                {a.descricao}
                {a.criadoPor && <span style={{ color: cor.textoSuave, fontSize: 12 }}> · {a.criadoPor}</span>}
              </span>
              {podeLancar && (excluindo === a.id ? (
                <span style={{ display: "inline-flex", gap: 8, whiteSpace: "nowrap", fontSize: 12 }}>
                  Excluir?
                  <button type="button" onClick={() => excluir(a.id)} style={{ ...link, color: cor.ruim }}>Sim</button>
                  <button type="button" onClick={() => setExcluindo(null)} style={{ ...link, color: cor.textoSuave }}>Não</button>
                </span>
              ) : (
                <span style={{ display: "inline-flex", gap: 10, whiteSpace: "nowrap" }}>
                  <button type="button" onClick={() => { setEditando(a.id); setNovo(false); }} style={{ ...link, color: cor.destaque }}>Editar</button>
                  <button type="button" onClick={() => setExcluindo(a.id)} style={{ ...link, color: cor.textoSuave }}>Excluir</button>
                </span>
              ))}
            </div>
          )))}
        </div>
      )}
      {lista.length > 5 && (
        <button type="button" onClick={() => setVerTodos((v) => !v)} style={{ ...link, color: cor.destaque, justifySelf: "start" }}>
          {verTodos ? "mostrar menos" : `ver todos os ${lista.length}`}
        </button>
      )}
    </div>
  );
}
