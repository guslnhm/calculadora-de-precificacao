import { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import logoBranco from "../assets/rizq_logo_branco.png";

// Topo do site no computador: uma linha só, com logo, menu agrupado (Lojas, Calculadoras, iFood) e menu da conta.

const AZUL = "#509AD1";
const AZUL_ESCURO = "#2D73AC";
const TEXTO = "var(--rz-texto)";
const BORDA = "var(--rz-borda)";

/** Junta os links pelo campo "grupo": links sem grupo ficam soltos, os outros viram um menu. */
function agrupar(links) {
  const itens = [];
  for (const l of links) {
    if (!l.grupo) {
      itens.push({ tipo: "link", link: l });
      continue;
    }
    let g = itens.find((i) => i.tipo === "grupo" && i.nome === l.grupo);
    if (!g) {
      g = { tipo: "grupo", nome: l.grupo, links: [] };
      itens.push(g);
    }
    g.links.push(l);
  }
  return itens;
}

function useFecharFora(aberto, fechar) {
  const ref = useRef(null);
  useEffect(() => {
    if (!aberto) return undefined;
    const fora = (e) => ref.current && !ref.current.contains(e.target) && fechar();
    const esc = (e) => e.key === "Escape" && fechar();
    document.addEventListener("mousedown", fora);
    document.addEventListener("keydown", esc);
    return () => {
      document.removeEventListener("mousedown", fora);
      document.removeEventListener("keydown", esc);
    };
  }, [aberto, fechar]);
  return ref;
}

function Menu({ rotulo, ativo, children, alinharDireita, botao }) {
  const [aberto, setAberto] = useState(false);
  const ref = useFecharFora(aberto, () => setAberto(false));
  return (
    <div ref={ref} style={{ position: "relative" }} onMouseLeave={() => setAberto(false)}>
      {botao ? botao({ aberto, alternar: () => setAberto((a) => !a) }) : (
        <button type="button" onClick={() => setAberto((a) => !a)} onMouseEnter={() => setAberto(true)} aria-expanded={aberto}
                style={{ ...s.item, ...(ativo ? s.itemAtivo : {}) }}>
          {rotulo} <span style={{ fontSize: 10, opacity: 0.8 }}>▾</span>
        </button>
      )}
      {aberto && (
        <div style={{ ...s.menu, [alinharDireita ? "right" : "left"]: 0 }} onClick={() => setAberto(false)}>
          {children}
        </div>
      )}
    </div>
  );
}

export default function NavWeb({ links, area, usuarioNome, onTrocarSenha, onSair, tema, onAlternarTema }) {
  const location = useLocation();
  const ativo = (to) => location.pathname === to;
  const iniciais = (usuarioNome || "?").split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toUpperCase()).join("");

  return (
    <header style={s.topo}>
      <div style={s.linha}>
        <Link to={links.length ? "/painel" : "/"} style={{ display: "flex", alignItems: "center", gap: 12, textDecoration: "none" }}>
          <img src={logoBranco} alt="RIZQ" style={{ height: 24, display: "block" }} />
          {!links.length && <span style={{ color: "#fff", fontSize: 15, fontWeight: 300, paddingLeft: 12, borderLeft: "1px solid rgba(255,255,255,0.45)" }}>{area}</span>}
        </Link>

        {links.length > 0 && (
          <nav style={s.nav} aria-label="Menu principal">
            {agrupar(links).map((i) => (i.tipo === "link" ? (
              <Link key={i.link.to} to={i.link.to} style={{ ...s.item, ...(ativo(i.link.to) ? s.itemAtivo : {}) }}
                    aria-current={ativo(i.link.to) ? "page" : undefined}>
                {i.link.rotulo}
              </Link>
            ) : (
              <Menu key={i.nome} rotulo={i.nome} ativo={i.links.some((l) => ativo(l.to))}>
                {i.links.map((l) => (
                  <Link key={l.to} to={l.to} style={{ ...s.opcao, ...(ativo(l.to) ? s.opcaoAtiva : {}) }}>{l.rotulo}</Link>
                ))}
              </Menu>
            )))}
          </nav>
        )}

        <div style={{ marginLeft: "auto" }}>
          <Menu alinharDireita botao={({ aberto, alternar }) => (
            <button type="button" onClick={alternar} aria-expanded={aberto} aria-label="Conta" style={s.conta}>
              <span style={s.avatar}>{iniciais}</span>
              <span style={{ maxWidth: 160, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{usuarioNome}</span>
              <span style={{ fontSize: 10, opacity: 0.8 }}>▾</span>
            </button>
          )}>
            <button type="button" style={s.opcao} onClick={onAlternarTema}>{tema === "escuro" ? "☀️ Modo claro" : "🌙 Modo escuro"}</button>
            <button type="button" style={s.opcao} onClick={onTrocarSenha}>Trocar senha</button>
            <button type="button" style={{ ...s.opcao, color: "#C9531E" }} onClick={onSair}>Sair</button>
          </Menu>
        </div>
      </div>
    </header>
  );
}

const s = {
  topo: { background: AZUL, color: "#fff", position: "sticky", top: 0, zIndex: 50, boxShadow: "0 1px 0 rgba(0,0,0,0.06)" },
  linha: { maxWidth: 1100, margin: "0 auto", padding: "0 24px", height: 60, display: "flex", alignItems: "center", gap: 28 },
  nav: { display: "flex", alignItems: "center", gap: 4, height: "100%" },
  item: {
    display: "inline-flex", alignItems: "center", gap: 6, height: 60, padding: "0 12px", color: "rgba(255,255,255,0.88)",
    textDecoration: "none", fontSize: 14, background: "none", border: "none", borderBottom: "3px solid transparent",
    borderTop: "3px solid transparent", cursor: "pointer", whiteSpace: "nowrap", fontFamily: "inherit",
  },
  itemAtivo: { color: "#fff", fontWeight: 600, borderBottomColor: "#fff" },
  menu: {
    position: "absolute", top: "100%", minWidth: 220, background: "var(--rz-card)", borderRadius: 12, padding: 6, zIndex: 60,
    boxShadow: "0 12px 32px rgba(0,0,0,0.16)", border: `1px solid ${BORDA}`, display: "grid",
  },
  opcao: {
    display: "block", width: "100%", textAlign: "left", padding: "10px 12px", borderRadius: 8, color: TEXTO, fontSize: 14,
    textDecoration: "none", background: "none", border: "none", cursor: "pointer", whiteSpace: "nowrap", fontFamily: "inherit",
  },
  opcaoAtiva: { background: "rgba(80,154,209,0.12)", color: AZUL_ESCURO, fontWeight: 600 },
  conta: {
    display: "inline-flex", alignItems: "center", gap: 8, background: "rgba(255,255,255,0.14)", border: "none", color: "#fff",
    borderRadius: 999, padding: "4px 12px 4px 4px", cursor: "pointer", fontSize: 14, fontFamily: "inherit",
  },
  avatar: {
    width: 30, height: 30, borderRadius: 999, background: "var(--rz-card)", color: AZUL_ESCURO, display: "grid", placeItems: "center",
    fontWeight: 700, fontSize: 12,
  },
};

