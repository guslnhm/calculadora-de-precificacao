/*import { Link, Route, Routes, useLocation } from "react-router-dom";
import LojasPage from "./pages/LojasPage";
import ItensPage from "./pages/ItensPage";
import SimulacaoPage from "./pages/SimulacaoPage";

function NavLink({ to, children }) {
  const location = useLocation();
  const ativo = location.pathname === to;

  return (
    <Link
      to={to}
      style={{
        ...styles.link,
        ...(ativo ? styles.linkAtivo : {}),
      }}
    >
      {children}
    </Link>
  );
}

export default function App() {
  return (
    <div style={styles.container}>
      <header style={styles.header}>
        <div style={styles.headerInner}>
          <h1 style={styles.titulo}>Calculadora de Precificação</h1>
          <nav style={styles.nav}>
            <NavLink to="/">Lojas</NavLink>
            <NavLink to="/itens">Itens</NavLink>
            <NavLink to="/simulacao">Simulação</NavLink>
          </nav>
        </div>
      </header>

      <main style={styles.main}>
        <div style={styles.mainInner}>
          <Routes>
            <Route path="/" element={<LojasPage />} />
            <Route path="/itens" element={<ItensPage />} />
            <Route path="/simulacao" element={<SimulacaoPage />} />
          </Routes>
        </div>
      </main>
    </div>
  );
}

const styles = {
  container: {
    fontFamily: "Arial, sans-serif",
    minHeight: "100vh",
    backgroundColor: "#F6F3EF",
  },
  header: {
    backgroundColor: "#FFFFFF",
    color: "#fff",
    padding: "16px 24px",
  },
  headerInner: {
    maxWidth: "1100px",
    margin: "0 auto",
  },
  titulo: {
    margin: 0,
    fontSize: "28px",
  },
  nav: {
    display: "flex",
    gap: "12px",
    marginTop: "14px",
    flexWrap: "wrap",
  },
  link: {
    color: "#fff",
    textDecoration: "none",
    padding: "8px 12px",
    borderRadius: "8px",
    backgroundColor: "transparent",
  },
  linkAtivo: {
    backgroundColor: "#E7DFD6",
  },
  main: {
    padding: "24px",
  },
  mainInner: {
    maxWidth: "1100px",
    margin: "0 auto",
  },
};*/

import { useEffect, useState } from "react";
import { Link, Navigate, Route, Routes, useLocation } from "react-router-dom";
import LojasPage from "./pages/LojasPage";
import ItensPage from "./pages/ItensPage";
import SimulacaoPage from "./pages/SimulacaoPage";
import LoginPage from "./pages/LoginPage";
import SimulacaoReversaPage from "./pages/SimulacaoReversaPage";
import Simulacao99Page from "./pages/Simulacao99Page";
import MonitorPage from "./pages/MonitorPage";
import CardapioPage from "./pages/CardapioPage";
import ReajustePage from "./pages/ReajustePage";
import LojaIfoodPage from "./pages/LojaIfoodPage";
import PainelPage from "./pages/PainelPage";
import AcessosPage from "./pages/AcessosPage";
import ConvitePage from "./pages/ConvitePage";
import NovaSenhaPage from "./pages/NovaSenhaPage";
import TrocarSenha from "./components/acesso/TrocarSenha";
import NavMobile from "./components/NavMobile";
import useMobile from "./hooks/useMobile";
import { authApi, limparSessao } from "./services/api";
import logoBranco from "./assets/rizq_logo_branco.png";

function NavLink({ to, children }) {
  const location = useLocation();
  const ativo = location.pathname === to;

  return (
    <Link
      to={to}
      style={{
        ...styles.link,
        ...(ativo ? styles.linkAtivo : {}),
      }}
    >
      {children}
    </Link>
  );
}

export default function App() {
  const location = useLocation();
  const [autenticado, setAutenticado] = useState(!!localStorage.getItem("token"));

  // páginas abertas sem login: cadastro pelo convite e link de nova senha
  if (location.pathname.startsWith("/convite/") || location.pathname.startsWith("/nova-senha/")) {
    return (
      <Routes>
        <Route path="/convite/:token" element={<ConvitePage onEntrar={() => setAutenticado(true)} />} />
        <Route path="/nova-senha/:token" element={<NovaSenhaPage onEntrar={() => setAutenticado(true)} />} />
      </Routes>
    );
  }

  if (!autenticado) {
    return <LoginPage onLogin={() => setAutenticado(true)} />;
  }

  return <AreaLogada onSair={() => setAutenticado(false)} />;
}

function AreaLogada({ onSair }) {
  const [eu, setEu] = useState(null);
  const [trocandoSenha, setTrocandoSenha] = useState(false);
  const usuarioNome = eu?.nome || localStorage.getItem("usuarioNome");
  const mentorado = (eu?.perfil || localStorage.getItem("perfil")) === "MENTORADO";

  useEffect(() => {
    authApi.eu().then((d) => {
      setEu(d);
      localStorage.setItem("perfil", d.perfil || "");
      localStorage.setItem("usuarioNome", d.nome || "");
    }).catch(() => {});
  }, []);

  async function handleLogout() {
    try {
      await authApi.sair();
    } catch {
      // sai mesmo assim
    }
    limparSessao();
    onSair();
  }

  const senhaObrigatoria = !!eu?.trocarSenha;
  const mobile = useMobile();

  if (mobile) {
    return (
      <div style={styles.container}>
        {(trocandoSenha || senhaObrigatoria) && (
          <TrocarSenha obrigatoria={senhaObrigatoria} onFechar={(trocou) => {
            setTrocandoSenha(false);
            if (trocou) setEu((e) => ({ ...e, trocarSenha: false }));
          }} />
        )}
        <NavMobile
          links={mentorado ? [] : LINKS}
          area={mentorado ? "Painel de resultados" : "Consultoria"}
          usuarioNome={usuarioNome}
          onTrocarSenha={() => setTrocandoSenha(true)}
          onSair={handleLogout}
        >
          {rotas(mentorado)}
        </NavMobile>
      </div>
    );
  }

  return (
    <div style={styles.container}>
      {(trocandoSenha || senhaObrigatoria) && (
        <TrocarSenha obrigatoria={senhaObrigatoria} onFechar={(trocou) => {
          setTrocandoSenha(false);
          if (trocou) setEu((e) => ({ ...e, trocarSenha: false }));
        }} />
      )}
      <header style={styles.header}>
        <div style={styles.headerInner}>
          <div style={styles.topoHeader}>
            <div style={styles.marca}>
              <img src={logoBranco} alt="RIZQ" style={styles.logo} />
              <span style={styles.separador} aria-hidden="true" />
              <span style={styles.area}>{mentorado ? "Painel de resultados" : "Consultoria"}</span>
            </div>
            <div style={styles.usuarioBox}>
              <span>{usuarioNome}</span>
              <button style={styles.botaoTopo} onClick={() => setTrocandoSenha(true)}>Trocar senha</button>
              <button style={styles.botaoTopo} onClick={handleLogout}>Sair</button>
            </div>
          </div>

          {!mentorado && (
            <nav style={styles.nav}>
              {LINKS.map((l) => <NavLink key={l.to} to={l.to}>{l.rotulo}</NavLink>)}
            </nav>
          )}
        </div>
      </header>

      <main style={styles.main}>
        <div style={styles.mainInner}>
          {rotas(mentorado)}
        </div>
      </main>
    </div>
  );
}

/** Links do menu da equipe (no celular: barra de baixo + "Mais"). */
const LINKS = [
  { to: "/painel", rotulo: "Painel", curto: "Painel", icone: "painel", principal: true },
  { to: "/", rotulo: "Lojas", curto: "Lojas", icone: "lojas", principal: true },
  { to: "/itens", rotulo: "Itens" },
  { to: "/simulacao", rotulo: "Calculadora iFood", curto: "Calcular", icone: "calc", principal: true },
  { to: "/simulacao-reversa", rotulo: "Calculadora Reversa iFood" },
  { to: "/simulacao-99", rotulo: "Calculadora 99Food" },
  { to: "/loja-ifood", rotulo: "Loja iFood" },
  { to: "/monitor", rotulo: "Monitor iFood", curto: "Monitor", icone: "monitor", principal: true },
  { to: "/cardapio", rotulo: "Cardápio iFood" },
  { to: "/reajuste", rotulo: "Reajuste iFood" },
  { to: "/acessos", rotulo: "Acessos" },
];

function rotas(mentorado) {
  if (mentorado) {
    return (
      <Routes>
        <Route path="/painel" element={<PainelPage mentorado />} />
        <Route path="*" element={<Navigate to="/painel" replace />} />
      </Routes>
    );
  }
  return (
    <Routes>
      <Route path="/" element={<LojasPage />} />
      <Route path="/itens" element={<ItensPage />} />
      <Route path="/simulacao" element={<SimulacaoPage />} />
      <Route path="/simulacao-reversa" element={<SimulacaoReversaPage />} />
      <Route path="/simulacao-99" element={<Simulacao99Page />} />
      <Route path="/painel" element={<PainelPage />} />
      <Route path="/monitor" element={<MonitorPage />} />
      <Route path="/loja-ifood" element={<LojaIfoodPage />} />
      <Route path="/cardapio" element={<CardapioPage />} />
      <Route path="/reajuste" element={<ReajustePage />} />
      <Route path="/acessos" element={<AcessosPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

const styles = {
  container: {
    minHeight: "100vh",
    backgroundColor: "#F6F3EF",
  },
  header: {
    backgroundColor: "#509AD1",
    color: "#FFFFFF",
    padding: "14px 24px 0",
  },
  headerInner: {
    maxWidth: "1100px",
    margin: "0 auto",
  },
  topoHeader: {
    display: "flex",
    justifyContent: "space-between",
    alignItems: "center",
    gap: "14px",
    flexWrap: "wrap",
    paddingBottom: "12px",
  },
  marca: {
    display: "flex",
    alignItems: "center",
    gap: "14px",
  },
  logo: {
    height: "26px",
    width: "auto",
    display: "block",
  },
  separador: {
    width: "1px",
    height: "22px",
    background: "rgba(255, 255, 255, 0.45)",
  },
  area: {
    fontSize: "15px",
    fontWeight: 300,
  },
  usuarioBox: {
    display: "flex",
    alignItems: "center",
    gap: "8px",
    flexWrap: "wrap",
    fontSize: "14px",
  },
  botaoTopo: {
    background: "rgba(255, 255, 255, 0.16)",
    border: "1px solid rgba(255, 255, 255, 0.45)",
    color: "#FFFFFF",
    borderRadius: "8px",
    padding: "6px 10px",
    cursor: "pointer",
    fontSize: "13px",
  },
  nav: {
    display: "flex",
    gap: "2px",
    flexWrap: "wrap",
  },
  link: {
    color: "rgba(255, 255, 255, 0.9)",
    textDecoration: "none",
    padding: "10px 12px 12px",
    borderRadius: "10px 10px 0 0",
    backgroundColor: "transparent",
    fontSize: "14px",
    whiteSpace: "nowrap",
  },
  linkAtivo: {
    backgroundColor: "#F6F3EF",
    color: "#2D73AC",
    fontWeight: 600,
  },
  main: {
    padding: "24px",
    backgroundColor: "#F6F3EF",
  },
  mainInner: {
    maxWidth: "1100px",
    margin: "0 auto",
  },
};
