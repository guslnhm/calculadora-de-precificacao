import { useCallback, useEffect, useRef, useState } from "react";
import { painelApi } from "../services/api";
import BoletimLoja from "../components/painel/BoletimLoja";
import Carteira from "../components/painel/Carteira";
import Coleta from "../components/painel/Coleta";
import Lancamentos from "../components/painel/Lancamentos";
import LancamentosBase from "../components/painel/LancamentosBase";
import ConsultaBase from "../components/painel/ConsultaBase";
import Food99 from "../components/painel/Food99";
import FinanceiroIfood from "../components/painel/FinanceiroIfood";
import Clientes from "../components/painel/Clientes";
import Ontem from "../components/painel/Ontem";
import NovosMentorados from "../components/painel/novos/NovosMentorados";
import RqsPage from "../components/painel/rqs/RqsPage";
import { AbaSuper } from "../components/painel/SeloSuper";
import SeletorLojas from "../components/painel/SeletorLojas";
import { baseApi, clientesApi } from "../services/api";
import { cor, moverPeriodo, PLATAFORMAS, rotuloPeriodo } from "../components/painel/fmt";
import useMobile from "../hooks/useMobile";

const ABAS = [
  { id: "ontem", rotulo: "Ontem" },
  { id: "carteira", rotulo: "Carteira" },
  { id: "loja", rotulo: "Boletim da loja" },
  { id: "novos", rotulo: "Novos mentorados" },
  { id: "lancamentos", rotulo: "Valores do Portal" },
  { id: "coleta", rotulo: "Dados e coleta" },
  { id: "sql", rotulo: "Consultas SQL", precisaBase: true },
  { id: "99food", rotulo: "99Food" },
  { id: "financeiro", rotulo: "Financeiro iFood" },
  { id: "super", rotulo: "Selo Super" },
  { id: "rqs", rotulo: "RQS 99" },
  { id: "clientes", rotulo: "Clientes e lojas" },
];

const ABAS_MENTORADO = ["ontem", "carteira", "loja"];

export default function PainelPage({ mentorado = false }) {
  const abas = mentorado
    ? ABAS.filter((a) => ABAS_MENTORADO.includes(a.id)).map((a) => (a.id === "carteira" ? { ...a, rotulo: "Minhas lojas" } : a))
    : ABAS;
  const [aba, setAba] = useState("ontem");
  const [tipo, setTipo] = useState("SEMANAL");
  const [inicio, setInicio] = useState(null); // null = último período fechado
  const [plataforma, setPlataforma] = useState("TODAS");
  const [carteira, setCarteira] = useState(null);
  const [lojaChave, setLojaChave] = useState(null);
  const [loja, setLoja] = useState(null);
  const [carregando, setCarregando] = useState(false);
  const [erro, setErro] = useState("");
  const jaAbriuSozinho = useRef(false);
  const [baseConfigurada, setBaseConfigurada] = useState(false);
  const mobile = useMobile();
  const [clientes, setClientes] = useState(null);
  const [clienteId, setClienteId] = useState("");

  const carregarClientes = useCallback(() => {
    if (mentorado) return;
    clientesApi.listar().then((r) => setClientes(r.clientes || [])).catch(() => setClientes([]));
  }, [mentorado]);

  useEffect(() => {
    carregarClientes();
  }, [carregarClientes]);

  useEffect(() => {
    if (mentorado) return;
    baseApi.status().then((s) => setBaseConfigurada(!!s.configurada)).catch(() => {});
  }, [mentorado]);

  const carregarCarteira = useCallback(async () => {
    setCarregando(true);
    setErro("");
    try {
      // Valores do Portal são lançados por plataforma (iFood): ali a carteira vem só com o iFood
      const c = await painelApi.carteira(tipo, inicio, aba === "lancamentos" ? "IFOOD" : plataforma);
      setCarteira(c);
      // mentorado com uma loja só: abre direto o boletim dela
      if (mentorado && c?.linhas?.length === 1 && !jaAbriuSozinho.current) {
        jaAbriuSozinho.current = true;
        setLojaChave((atual) => atual || c.linhas[0].chave);
        setAba("loja");
      }
    } catch (e) {
      setErro(e.message);
    } finally {
      setCarregando(false);
    }
  }, [tipo, inicio, plataforma, aba, mentorado]);

  const carregarLoja = useCallback(async () => {
    if (!lojaChave) return;
    setCarregando(true);
    setErro("");
    try {
      setLoja(await painelApi.loja(lojaChave, tipo, inicio, 12, plataforma));
    } catch (e) {
      setErro(e.message);
    } finally {
      setCarregando(false);
    }
  }, [lojaChave, tipo, inicio, plataforma]);

  useEffect(() => {
    if (aba === "carteira" || aba === "lancamentos") carregarCarteira();
  }, [aba, carregarCarteira]);

  useEffect(() => {
    if (aba === "loja") carregarLoja();
  }, [aba, carregarLoja]);

  useEffect(() => {
    if ((aba === "loja" || aba === "clientes") && !carteira) carregarCarteira();
  }, [aba, carteira, carregarCarteira]);

  const periodo = (aba === "loja" ? loja?.periodo : carteira?.periodo) || null;

  function trocarTipo(t) {
    setTipo(t);
    setInicio(null);
  }

  function abrirLoja(l) {
    setLojaChave(l.chave);
    setLoja(null);
    setAba("loja");
  }

  const opcoesLoja = (carteira?.linhas || []).slice().sort((a, b) => (a.nome || "").localeCompare(b.nome || ""));
  // várias lojas somadas: a chave vira "a,b,c"
  const selecionadas = lojaChave ? lojaChave.split(",").filter(Boolean) : [];
  function trocarLojas(lista) {
    setLojaChave(lista.length ? lista.join(",") : null);
    setLoja(null);
  }

  // várias lojas: o título do boletim vira o nome do cliente (todas as lojas dele) ou "N lojas somadas"
  const clienteSel = clientes?.find((c) => String(c.id) === String(clienteId));
  const lojasDoCliente = clienteSel ? opcoesLoja.filter((l) => clienteSel.chaves.includes(l.chave)).map((l) => l.chave) : [];
  const tituloSoma = clienteSel && selecionadas.length > 1 && lojasDoCliente.length === selecionadas.length
    && lojasDoCliente.every((c) => selecionadas.includes(c))
    ? `${clienteSel.nome} · todas as lojas`
    : clienteSel && selecionadas.length > 1 && selecionadas.every((c) => clienteSel.chaves.includes(c))
      ? `${clienteSel.nome} · ${selecionadas.length} lojas`
      : undefined;

  const seletorLoja = (
    <SeletorLojas opcoes={opcoesLoja} selecionadas={selecionadas} onChange={trocarLojas} mobile={mobile}
                  clientes={clientes} clienteId={clienteId} onCliente={setClienteId} />
  );

  return (
    <div className="painel" style={{ color: cor.texto, display: "grid", gap: 16, minWidth: 0, gridTemplateColumns: "minmax(0, 1fr)" }}>
      <style>{".painel table, .painel th, .painel td { border: none; background: transparent; } .painel-abas::-webkit-scrollbar { display: none; } .painel-abas { scrollbar-width: none; }"}</style>
      <div style={{ display: "flex", alignItems: "center", gap: mobile ? 10 : 12, flexWrap: "wrap" }}>
        <div style={{ minWidth: 0 }}>
          <h1 style={{ margin: 0, fontSize: mobile ? 20 : 24 }}>Painel</h1>
          <div style={{ fontSize: 12, color: cor.textoSuave, display: mobile && !mentorado ? "none" : undefined }}>
            {mentorado ? "Resultados da sua operação · atualizado todo dia com os números de ontem" : "Resultados das lojas · iFood (Analytics, D-1) + 99Food (API) + histórico do BI"}
          </div>
        </div>
        {aba !== "ontem" && aba !== "coleta" && aba !== "sql" && aba !== "99food" && aba !== "clientes" && aba !== "super" && aba !== "novos" && aba !== "rqs" && (
          <div style={mobile ? filtrosMobile : { marginLeft: "auto", display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            {aba !== "lancamentos" && (
              <div style={{ display: "flex", border: `1px solid ${cor.bordaCampo}`, borderRadius: 8, overflow: "hidden", flex: mobile ? "1 1 auto" : undefined }} title="Plataforma">
                {PLATAFORMAS.map((p) => (
                  <button key={p.id} onClick={() => setPlataforma(p.id)}
                          style={{ padding: mobile ? "9px 6px" : "8px 12px", flex: mobile ? 1 : undefined, whiteSpace: "nowrap", border: "none", cursor: "pointer", fontSize: 13,
                            background: plataforma === p.id ? cor.destaque : cor.campo, color: plataforma === p.id ? "#fff" : cor.texto,
                            fontWeight: plataforma === p.id ? 700 : 400 }}>
                    {p.rotulo}
                  </button>
                ))}
              </div>
            )}
            <div style={{ display: "flex", border: `1px solid ${cor.bordaCampo}`, borderRadius: 8, overflow: "hidden", flex: mobile ? "1 1 auto" : undefined }}>
              {["SEMANAL", "MENSAL"].map((t) => (
                <button key={t} onClick={() => trocarTipo(t)}
                        style={{ padding: mobile ? "9px 6px" : "8px 12px", flex: mobile ? 1 : undefined, border: "none", cursor: "pointer", fontSize: 13,
                          background: tipo === t ? cor.destaque : cor.campo, color: tipo === t ? "#fff" : cor.texto, fontWeight: tipo === t ? 700 : 400 }}>
                  {t === "SEMANAL" ? "Semanal" : "Mensal"}
                </button>
              ))}
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: 8, flexBasis: mobile ? "100%" : undefined }}>
              <button style={navBtn} disabled={!periodo} onClick={() => setInicio(moverPeriodo(periodo, -1))} aria-label="Período anterior">◀</button>
              <div style={{ minWidth: mobile ? 0 : 150, flex: mobile ? 1 : undefined, textAlign: "center", fontWeight: 600 }}>
                {periodo ? rotuloPeriodo(periodo) : "—"}
              </div>
              <button style={navBtn} disabled={!periodo} onClick={() => setInicio(moverPeriodo(periodo, 1))} aria-label="Próximo período">▶</button>
              {inicio && <button style={{ ...navBtn, fontSize: 12, whiteSpace: "nowrap" }} onClick={() => setInicio(null)}>{mobile ? "Último" : "Último fechado"}</button>}
            </div>
          </div>
        )}
      </div>

      <div className="painel-abas" style={{ display: "flex", gap: 4, borderBottom: `1px solid ${cor.borda}`, flexWrap: mobile ? "nowrap" : "wrap",
                    overflowX: mobile ? "auto" : undefined, margin: mobile ? "0 -14px" : undefined, padding: mobile ? "0 10px" : undefined }}>
        {abas.filter((a) => !a.precisaBase || baseConfigurada).map((a) => (
          <button key={a.id} onClick={() => setAba(a.id)}
                  style={{ background: "none", border: "none", cursor: "pointer", padding: mobile ? "10px 10px" : "10px 14px", fontSize: 14, whiteSpace: "nowrap", flexShrink: 0,
                    color: aba === a.id ? cor.texto : cor.textoSuave, fontWeight: aba === a.id ? 700 : 400,
                    borderBottom: `2px solid ${aba === a.id ? cor.destaque : "transparent"}` }}>
            {a.rotulo}
          </button>
        ))}
        {aba === "loja" && !mobile && seletorLoja}
      </div>

      {aba === "loja" && mobile && seletorLoja}
      {erro && <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>}
      {carregando && <div style={{ color: cor.textoSuave, fontSize: 13 }}>Carregando...</div>}

      {aba === "ontem" && <Ontem mobile={mobile} mentorado={mentorado} />}
      {aba === "carteira" && <Carteira dados={carteira} onAbrirLoja={abrirLoja} mobile={mobile}
                                       clientes={clientes} clienteId={clienteId} onCliente={setClienteId} />}
      {aba === "loja" && (lojaChave
        ? <BoletimLoja dados={loja} onAtualizar={carregarLoja} somenteLeitura={mentorado} titulo={tituloSoma}
                       lojasSomadas={selecionadas.map((c) => opcoesLoja.find((l) => l.chave === c)?.nome || c)} />
        : <div style={{ color: cor.textoSuave }}>Escolha uma loja acima, ou clique numa loja na aba Carteira.</div>)}
      {aba === "lancamentos" && !mentorado && baseConfigurada && <LancamentosBase periodo={carteira?.periodo} onSalvo={carregarCarteira} />}
      {aba === "lancamentos" && !mentorado && !baseConfigurada && <Lancamentos dados={carteira} onSalvo={carregarCarteira} />}
      {aba === "novos" && !mentorado && <NovosMentorados mobile={mobile} />}
      {aba === "rqs" && !mentorado && <RqsPage />}
      {aba === "coleta" && !mentorado && <Coleta />}
      {aba === "sql" && !mentorado && baseConfigurada && <ConsultaBase />}
      {aba === "99food" && !mentorado && <Food99 />}
      {aba === "financeiro" && !mentorado && <FinanceiroIfood mobile={mobile} />}
      {aba === "super" && !mentorado && <AbaSuper onAbrirLoja={(chave) => abrirLoja({ chave })} mobile={mobile} />}
      {aba === "clientes" && !mentorado && <Clientes clientes={clientes} lojas={opcoesLoja} onMudou={() => { carregarClientes(); carregarCarteira(); }} />}
    </div>
  );
}

const navBtn = {
  background: cor.campo,
  border: `1px solid ${cor.bordaCampo}`,
  color: cor.texto,
  borderRadius: 8,
  padding: "7px 10px",
  cursor: "pointer",
};

const filtrosMobile = { display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", width: "100%" };
