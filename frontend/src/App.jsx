/*import { Link, Route, Routes, useLocation } from "react-router-dom";
import LojasPage from "./pages/LojasPage";
import ItensPage from "./pages/ItensPage";
import CmvPage from "./pages/CmvPage";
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
    fontFamily: "inherit",
    minHeight: "100vh",
    backgroundColor: "var(--rz-fundo)",
  },
  header: {
    backgroundColor: "var(--rz-card)",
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
    backgroundColor: "var(--rz-borda)",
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
import { Navigate, Route, Routes, useLocation } from "react-router-dom";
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
import AvaliacoesPage from "./pages/AvaliacoesPage";
import ConvitePage from "./pages/ConvitePage";
import NovaSenhaPage from "./pages/NovaSenhaPage";
import TrocarSenha from "./components/acesso/TrocarSenha";
import NavMobile from "./components/NavMobile";
import NavWeb from "./components/NavWeb";
import useMobile from "./hooks/useMobile";
import { useTema } from "./hooks/tema";
import { authApi, limparSessao } from "./services/api";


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
  const [tema, alternarTema] = useTema();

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
          links={mentorado ? LINKS_MENTORADO : LINKS}
          area={mentorado ? "Painel de resultados" : "Consultoria"}
          usuarioNome={usuarioNome}
          onTrocarSenha={() => setTrocandoSenha(true)}
          onSair={handleLogout}
          tema={tema}
          onAlternarTema={alternarTema}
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
      <NavWeb
        links={mentorado ? LINKS_MENTORADO : LINKS}
        area={mentorado ? "Painel de resultados" : "Consultoria"}
        usuarioNome={usuarioNome}
        onTrocarSenha={() => setTrocandoSenha(true)}
        onSair={handleLogout}
        tema={tema}
        onAlternarTema={alternarTema}
      />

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
  { to: "/", rotulo: "Lojas", curto: "Lojas", icone: "lojas", principal: true, grupo: "Lojas" },
  { to: "/itens", rotulo: "Itens", grupo: "Lojas" },
  { to: "/cmv", rotulo: "CMV", grupo: "Lojas" },
  { to: "/simulacao", rotulo: "Calculadora iFood", curto: "Calcular", icone: "calc", principal: true, grupo: "Calculadoras" },
  { to: "/simulacao-reversa", rotulo: "Calculadora Reversa iFood", grupo: "Calculadoras" },
  { to: "/simulacao-99", rotulo: "Calculadora 99Food", grupo: "Calculadoras" },
  { to: "/loja-ifood", rotulo: "Loja iFood", grupo: "iFood" },
  { to: "/monitor", rotulo: "Monitor iFood", curto: "Monitor", icone: "monitor", principal: true, grupo: "iFood" },
  { to: "/cardapio", rotulo: "Cardápio iFood", grupo: "iFood" },
  { to: "/reajuste", rotulo: "Reajuste iFood", grupo: "iFood" },
  { to: "/avaliacoes", rotulo: "Avaliações iFood", grupo: "iFood" },
  { to: "/acessos", rotulo: "Acessos" },
]

/** Links do mentorado: o painel de resultados e o controle de CMV da loja dele. */
const LINKS_MENTORADO = [
  { to: "/painel", rotulo: "Painel", curto: "Painel", icone: "painel", principal: true },
  { to: "/cmv", rotulo: "CMV dos itens", curto: "CMV", icone: "lojas", principal: true },
];

function rotas(mentorado) {
  if (mentorado) {
    return (
      <Routes>
        <Route path="/painel" element={<PainelPage mentorado />} />
        <Route path="/cmv" element={<CmvPage mentorado />} />
        <Route path="*" element={<Navigate to="/painel" replace />} />
      </Routes>
    );
  }
  return (
    <Routes>
      <Route path="/" element={<LojasPage />} />
      <Route path="/itens" element={<ItensPage />} />
      <Route path="/cmv" element={<CmvPage />} />
      <Route path="/simulacao" element={<SimulacaoPage />} />
      <Route path="/simulacao-reversa" element={<SimulacaoReversaPage />} />
      <Route path="/simulacao-99" element={<Simulacao99Page />} />
      <Route path="/painel" element={<PainelPage />} />
      <Route path="/monitor" element={<MonitorPage />} />
      <Route path="/loja-ifood" element={<LojaIfoodPage />} />
      <Route path="/cardapio" element={<CardapioPage />} />
      <Route path="/reajuste" element={<ReajustePage />} />
      <Route path="/avaliacoes" element={<AvaliacoesPage />} />
      <Route path="/acessos" element={<AcessosPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

const styles = {
  container: {
    minHeight: "100vh",
    backgroundColor: "var(--rz-fundo)",
  },
  main: {
    padding: "24px",
    backgroundColor: "var(--rz-fundo)",
  },
  mainInner: {
    maxWidth: "1100px",
    margin: "0 auto",
  },
};
