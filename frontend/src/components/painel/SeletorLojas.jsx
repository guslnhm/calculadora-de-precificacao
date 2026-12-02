import { useEffect, useMemo, useRef, useState } from "react";
import { campo, cor, nomePlataforma, seloPlataforma } from "./fmt";

/** Lista de lojas com caixinhas, busca e "marcar todas". Usada no seletor do boletim e no cadastro de clientes. */
export function ListaMarcavel({ opcoes, marcadas, onChange, altura = 320, donoDe }) {
  const [busca, setBusca] = useState("");
  const t = busca.trim().toLowerCase();
  const visiveis = opcoes.filter((o) => !t || (o.nome || "").toLowerCase().includes(t));
  const set = new Set(marcadas);
  const todasVisiveis = visiveis.length > 0 && visiveis.every((o) => set.has(o.chave));

  function alternar(chave) {
    onChange(set.has(chave) ? marcadas.filter((c) => c !== chave) : [...marcadas, chave]);
  }

  function alternarTodas() {
    const chaves = visiveis.map((o) => o.chave);
    onChange(todasVisiveis ? marcadas.filter((c) => !chaves.includes(c)) : [...new Set([...marcadas, ...chaves])]);
  }

  return (
    <div style={{ display: "grid", gap: 8 }}>
      <input placeholder="Buscar loja..." value={busca} onChange={(e) => setBusca(e.target.value)} style={{ ...campo, width: "100%" }} />
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 12, color: cor.textoSuave }}>
        <span>{marcadas.length} marcada(s)</span>
        {visiveis.length > 0 && (
          <button type="button" onClick={alternarTodas} style={linkBtn}>
            {todasVisiveis ? "Desmarcar todas" : t ? "Marcar as encontradas" : "Marcar todas"}
          </button>
        )}
      </div>
      <div style={{ maxHeight: altura, overflowY: "auto", border: `1px solid ${cor.borda}`, borderRadius: 8 }}>
        {visiveis.length === 0 && <div style={{ padding: 12, fontSize: 13, color: cor.textoSuave }}>Nenhuma loja.</div>}
        {visiveis.map((o) => {
          const dono = donoDe?.(o.chave);
          return (
            <label key={o.chave} style={{ display: "flex", gap: 10, alignItems: "center", padding: "9px 10px", cursor: "pointer",
                                          borderTop: `1px solid ${cor.grade}`, fontSize: 13, background: set.has(o.chave) ? "rgba(80,154,209,0.08)" : undefined }}>
              <input type="checkbox" checked={set.has(o.chave)} onChange={() => alternar(o.chave)} style={{ padding: 0, margin: 0, width: 16, height: 16, flexShrink: 0 }} />
              <span style={{ flex: 1, minWidth: 0 }}>
                <span style={{ display: "block", overflowWrap: "anywhere" }}>{o.nome}</span>
                {dono && <span style={{ fontSize: 11, color: cor.textoSuave }}>hoje em: {dono}</span>}
              </span>
              <span style={{ display: "flex", gap: 4, flexShrink: 0 }}>
                {(o.plataformas || []).map((p) => <span key={p} style={seloPlataforma(p)}>{nomePlataforma(p)}</span>)}
              </span>
            </label>
          );
        })}
      </div>
    </div>
  );
}

/**
 * Uma barra só para escolher as lojas do boletim: o cliente (opcional) filtra a lista e marca as lojas dele;
 * as lojas marcadas são somadas.
 */
export default function SeletorLojas({ opcoes, selecionadas, onChange, clientes, clienteId, onCliente, mobile }) {
  const [aberto, setAberto] = useState(false);
  const caixaRef = useRef(null);
  const cliente = clientes?.find((c) => String(c.id) === String(clienteId)) || null;
  const lista = useMemo(
    () => (cliente ? opcoes.filter((o) => cliente.chaves.includes(o.chave)) : opcoes),
    [cliente, opcoes],
  );

  useEffect(() => {
    if (!aberto) return undefined;
    const fora = (e) => {
      if (caixaRef.current && !caixaRef.current.contains(e.target)) setAberto(false);
    };
    const esc = (e) => e.key === "Escape" && setAberto(false);
    document.addEventListener("mousedown", fora);
    document.addEventListener("keydown", esc);
    return () => {
      document.removeEventListener("mousedown", fora);
      document.removeEventListener("keydown", esc);
    };
  }, [aberto]);

  function escolherCliente(id) {
    onCliente(id);
    const c = clientes?.find((x) => String(x.id) === String(id));
    // ao escolher um cliente, já soma todas as lojas dele (dá para desmarcar)
    if (c) onChange(opcoes.filter((o) => c.chaves.includes(o.chave)).map((o) => o.chave));
  }

  const nome = (chave) => opcoes.find((o) => o.chave === chave)?.nome || chave;
  const resumo = selecionadas.length === 0
    ? "Escolha a loja..."
    : selecionadas.length === 1
      ? nome(selecionadas[0])
      : cliente && lista.length === selecionadas.length && lista.every((o) => selecionadas.includes(o.chave))
        ? `${cliente.nome} · todas as ${selecionadas.length} lojas`
        : `${selecionadas.length} lojas somadas`;

  return (
    <div ref={caixaRef} style={{ position: "relative", display: "flex", gap: 8, flexWrap: mobile ? "wrap" : "nowrap", alignItems: "center",
                                 width: mobile ? "100%" : undefined }}>
      {clientes && clientes.length > 0 && (
        <select value={clienteId || ""} onChange={(e) => escolherCliente(e.target.value)} aria-label="Cliente"
                style={{ ...campo, width: mobile ? "100%" : 190 }}>
          <option value="">Todos os clientes</option>
          {clientes.map((c) => <option key={c.id} value={c.id}>{c.nome}</option>)}
        </select>
      )}
      <button type="button" onClick={() => setAberto((a) => !a)} aria-expanded={aberto}
              style={{ ...campo, cursor: "pointer", textAlign: "left", display: "flex", alignItems: "center", gap: 8,
                       width: mobile ? "100%" : 300, color: selecionadas.length ? cor.texto : cor.textoSuave }}>
        <span style={{ flex: 1, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{resumo}</span>
        {selecionadas.length > 1 && (
          <span style={{ fontSize: 11, fontWeight: 700, background: cor.destaque, color: "#fff", borderRadius: 999, padding: "1px 7px" }}>
            {selecionadas.length}
          </span>
        )}
        <span aria-hidden="true" style={{ color: cor.textoSuave }}>▾</span>
      </button>
      {aberto && (
        <div style={{ position: "absolute", top: "calc(100% + 6px)", right: 0, left: mobile ? 0 : undefined, zIndex: 40,
                      width: mobile ? "100%" : 380, background: cor.card, border: `1px solid ${cor.borda}`, borderRadius: 12,
                      boxShadow: "0 12px 32px rgba(0,0,0,0.14)", padding: 12 }}>
          <ListaMarcavel opcoes={lista} marcadas={selecionadas} onChange={onChange} altura={mobile ? 300 : 340} />
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginTop: 10, gap: 8 }}>
            <span style={{ fontSize: 12, color: cor.textoSuave }}>
              {selecionadas.length > 1 ? "As lojas marcadas são somadas no boletim." : "Marque mais de uma para somar."}
            </span>
            <button type="button" onClick={() => setAberto(false)}
                    style={{ background: cor.destaque, color: "#fff", border: "none", borderRadius: 8, padding: "7px 14px", fontWeight: 600, cursor: "pointer" }}>
              Pronto
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

const linkBtn = { background: "none", border: "none", color: cor.destaque, cursor: "pointer", padding: 0, fontSize: 12, fontWeight: 600 };
