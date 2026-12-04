import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import logoBranco from "../assets/rizq_logo_branco.png";

// Casca do app no celular: barra de cima compacta, barra de navegação embaixo (como app de banco)
// e uma gaveta "Mais" com o resto das páginas e a conta.

const AZUL = "#509AD1";
const AZUL_ESCURO = "#2D73AC";
const FUNDO = "var(--rz-fundo)";
const TEXTO = "var(--rz-texto)";
const SUAVE = "var(--rz-texto-suave)";
const BORDA = "var(--rz-borda)";
const ALTURA_BARRA = 62;

function Icone({ nome, ativo }) {
  const c = ativo ? AZUL_ESCURO : SUAVE;
  const p = { fill: "none", stroke: c, strokeWidth: 1.9, strokeLinecap: "round", strokeLinejoin: "round" };
  const desenhos = {
    painel: <><rect x="3" y="12" width="4" height="9" rx="1" {...p} /><rect x="10" y="7" width="4" height="14" rx="1" {...p} /><rect x="17" y="3" width="4" height="18" rx="1" {...p} /></>,
    lojas: <><path d="M4 9l1.5-5h13L20 9" {...p} /><path d="M4 9h16v2a2.7 2.7 0 01-5.3 0 2.7 2.7 0 01-5.4 0A2.7 2.7 0 014 11z" {...p} /><path d="M5.5 13.5V20h13v-6.5" {...p} /></>,
    calc: <><rect x="5" y="3" width="14" height="18" rx="2" {...p} /><path d="M8 7h8M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01" {...p} /></>,
    monitor: <><path d="M3 12h4l2.5-6 5 12 2.5-6h4" {...p} /></>,
    mais: <><circle cx="5" cy="12" r="1.6" fill={c} /><circle cx="12" cy="12" r="1.6" fill={c} /><circle cx="19" cy="12" r="1.6" fill={c} /></>,
    conta: <><circle cx="12" cy="8.5" r="3.5" {...p} stroke="#fff" /><path d="M5 20a7 7 0 0114 0" {...p} stroke="#fff" /></>,
  };
  return <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true">{desenhos[nome]}</svg>;
}

export default function NavMobile({ links, area, usuarioNome, onTrocarSenha, onSair, tema, onAlternarTema, children }) {
  const location = useLocation();
  const [gaveta, setGaveta] = useState(false);
  const principais = links.filter((l) => l.principal);
  const outros = links.filter((l) => !l.principal);
  const temBarra = principais.length > 0;
  const ativo = (to) => location.pathname === to;
  const maisAtivo = outros.some((l) => ativo(l.to));

  // a faixa "instalar app" sobe para não ficar atrás da barra de baixo
  useEffect(() => {
    document.documentElement.style.setProperty("--barra-app", temBarra ? `${ALTURA_BARRA}px` : "0px");
    return () => document.documentElement.style.removeProperty("--barra-app");
  }, [temBarra]);

  const titulo = links.find((l) => ativo(l.to))?.rotulo;

  return (
    <>
      <style>{CSS}</style>
      <header style={s.topo}>
        <img src={logoBranco} alt="RIZQ" style={s.logo} />
        <span style={s.area}>{titulo || area}</span>
        <button style={s.conta} onClick={() => setGaveta(true)} aria-label="Conta e mais opções">
          <Icone nome="conta" />
        </button>
      </header>

      <main style={{ ...s.main, paddingBottom: `calc(${temBarra ? ALTURA_BARRA : 0}px + env(safe-area-inset-bottom) + 24px)` }}>
        {children}
      </main>

      {temBarra && (
        <nav style={s.barra} aria-label="Navegação principal">
          {principais.map((l) => (
            <Link key={l.to} to={l.to} style={s.item} aria-current={ativo(l.to) ? "page" : undefined}>
              <Icone nome={l.icone} ativo={ativo(l.to)} />
              <span style={{ ...s.rotulo, color: ativo(l.to) ? AZUL_ESCURO : SUAVE, fontWeight: ativo(l.to) ? 600 : 400 }}>{l.curto}</span>
            </Link>
          ))}
          <button style={s.item} onClick={() => setGaveta(true)}>
            <Icone nome="mais" ativo={maisAtivo} />
            <span style={{ ...s.rotulo, color: maisAtivo ? AZUL_ESCURO : SUAVE, fontWeight: maisAtivo ? 600 : 400 }}>Mais</span>
          </button>
        </nav>
      )}

      {gaveta && (
        <div style={s.fundoGaveta} onClick={() => setGaveta(false)}>
          <div className="rizq-gaveta" style={s.gaveta} onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Mais opções">
            <div style={s.puxador} />
            {outros.length > 0 && (
              <>
                <div style={s.secao}>Mais páginas</div>
                <div style={s.grade}>
                  {outros.map((l) => (
                    <Link key={l.to} to={l.to} onClick={() => setGaveta(false)} style={{ ...s.atalho, ...(ativo(l.to) ? s.atalhoAtivo : {}) }}>{l.rotulo}</Link>
                  ))}
                </div>
              </>
            )}
            <div style={s.secao}>Conta</div>
            <div style={s.usuario}>{usuarioNome}</div>
            <button style={s.acao} onClick={onAlternarTema}>{tema === "escuro" ? "☀️ Modo claro" : "🌙 Modo escuro"}</button>
            <button style={s.acao} onClick={() => { setGaveta(false); onTrocarSenha(); }}>Trocar senha</button>
            <button style={{ ...s.acao, color: "#C9531E" }} onClick={onSair}>Sair</button>
          </div>
        </div>
      )}
    </>
  );
}

const CSS = `
  @keyframes rizq-sobe { from { transform: translateY(100%); } to { transform: translateY(0); } }
  .rizq-gaveta { animation: rizq-sobe .22s ease-out; }
  html { -webkit-text-size-adjust: 100%; }
  body { -webkit-tap-highlight-color: transparent; overscroll-behavior-y: none; }
  /* iPhone não dá zoom ao tocar num campo com letra de 16px ou mais */
  input, select, textarea { font-size: 16px !important; }
  /* telas feitas para o computador: colunas lado a lado viram uma coluna só, e nada passa da largura da tela */
  main [style*="grid-template-columns: 1fr 1fr"],
  main [style*="grid-template-columns: repeat(2, 1fr)"] { grid-template-columns: minmax(0, 1fr) !important; }
  main input, main select, main textarea { max-width: 100%; min-width: 0; }
  main span[style*="inline-flex"] { max-width: 100%; white-space: normal !important; overflow-wrap: anywhere; }
`;

const s = {
  topo: {
    position: "sticky",
    top: 0,
    zIndex: 50,
    display: "flex",
    alignItems: "center",
    gap: 12,
    background: AZUL,
    color: "#fff",
    padding: "calc(10px + env(safe-area-inset-top)) 14px 10px",
    boxShadow: "0 1px 0 rgba(0,0,0,0.06)",
  },
  logo: { height: 20, width: "auto", display: "block" },
  area: { flex: 1, fontSize: 15, fontWeight: 500, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap", paddingLeft: 12, borderLeft: "1px solid rgba(255,255,255,0.45)" },
  conta: { background: "rgba(255,255,255,0.18)", border: "none", borderRadius: 999, width: 36, height: 36, padding: 0, display: "grid", placeItems: "center", cursor: "pointer" },
  // tabelas largas rolam para o lado dentro da página, sem alargar a tela inteira
  main: { padding: "16px 14px", background: FUNDO, minHeight: "calc(100vh - 56px)", overflowX: "auto", maxWidth: "100vw" },
  barra: {
    position: "fixed",
    left: 0,
    right: 0,
    bottom: 0,
    zIndex: 60,
    display: "flex",
    background: "rgba(255,255,255,0.97)",
    borderTop: `1px solid ${BORDA}`,
    paddingBottom: "env(safe-area-inset-bottom)",
    backdropFilter: "blur(10px)",
    WebkitBackdropFilter: "blur(10px)",
  },
  item: {
    flex: 1,
    height: ALTURA_BARRA,
    display: "flex",
    flexDirection: "column",
    alignItems: "center",
    justifyContent: "center",
    gap: 3,
    background: "none",
    border: "none",
    padding: 0,
    textDecoration: "none",
    cursor: "pointer",
  },
  rotulo: { fontSize: 11, lineHeight: 1 },
  fundoGaveta: { position: "fixed", inset: 0, zIndex: 100, background: "rgba(20,14,10,0.38)", display: "flex", alignItems: "flex-end" },
  gaveta: {
    width: "100%",
    maxHeight: "85vh",
    overflowY: "auto",
    background: "var(--rz-card)",
    borderRadius: "18px 18px 0 0",
    padding: "8px 16px calc(20px + env(safe-area-inset-bottom))",
    color: TEXTO,
  },
  puxador: { width: 40, height: 4, borderRadius: 2, background: BORDA, margin: "4px auto 12px" },
  secao: { fontSize: 12, color: SUAVE, textTransform: "uppercase", letterSpacing: 0.4, margin: "12px 2px 8px" },
  grade: { display: "grid", gridTemplateColumns: "1fr 1fr", gap: 8 },
  atalho: { display: "block", padding: "12px", borderRadius: 12, background: FUNDO, color: TEXTO, fontSize: 14, textDecoration: "none" },
  atalhoAtivo: { background: "rgba(80,154,209,0.14)", color: AZUL_ESCURO, fontWeight: 600 },
  usuario: { fontWeight: 600, padding: "0 2px 6px" },
  acao: { display: "block", width: "100%", textAlign: "left", padding: "13px 12px", borderRadius: 12, border: "none", background: FUNDO, color: TEXTO, fontSize: 15, marginTop: 8, cursor: "pointer" },
};
