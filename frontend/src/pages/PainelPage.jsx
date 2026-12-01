import { useCallback, useEffect, useRef, useState } from "react";
import { painelApi } from "../services/api";
import BoletimLoja from "../components/painel/BoletimLoja";
import Carteira from "../components/painel/Carteira";
import Coleta from "../components/painel/Coleta";
import Lancamentos from "../components/painel/Lancamentos";
import LancamentosBase from "../components/painel/LancamentosBase";
import ConsultaBase from "../components/painel/ConsultaBase";
import Food99 from "../components/painel/Food99";
import { baseApi } from "../services/api";
import { campo, cor, moverPeriodo, PLATAFORMAS, rotuloPeriodo } from "../components/painel/fmt";

const ABAS = [
  { id: "carteira", rotulo: "Carteira" },
  { id: "loja", rotulo: "Boletim da loja" },
  { id: "lancamentos", rotulo: "Valores do Portal" },
  { id: "coleta", rotulo: "Dados e coleta" },
  { id: "sql", rotulo: "Consultas SQL", precisaBase: true },
  { id: "99food", rotulo: "99Food" },
];

const ABAS_MENTORADO = ["carteira", "loja"];

export default function PainelPage({ mentorado = false }) {
  const abas = mentorado
    ? ABAS.filter((a) => ABAS_MENTORADO.includes(a.id)).map((a) => (a.id === "carteira" ? { ...a, rotulo: "Minhas lojas" } : a))
    : ABAS;
  const [aba, setAba] = useState("carteira");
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
    if (aba === "loja" && !carteira) carregarCarteira();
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
  const nomeLoja = (c) => opcoesLoja.find((l) => l.chave === c)?.nome || c;
  function trocarLojas(lista) {
    setLojaChave(lista.length ? lista.join(",") : null);
    setLoja(null);
  }

  return (
    <div className="painel" style={{ color: cor.texto, display: "grid", gap: 16, minWidth: 0, gridTemplateColumns: "minmax(0, 1fr)" }}>
      <style>{".painel table, .painel th, .painel td { border: none; background: transparent; }"}</style>
      <div style={{ display: "flex", alignItems: "center", gap: 12, flexWrap: "wrap" }}>
        <div>
          <h1 style={{ margin: 0, fontSize: 24 }}>Painel</h1>
          <div style={{ fontSize: 12, color: cor.textoSuave }}>
            {mentorado ? "Resultados da sua operação · atualizado todo dia com os números de ontem" : "Resultados das lojas · iFood (Analytics, D-1) + 99Food (API) + histórico do BI"}
          </div>
        </div>
        {aba !== "coleta" && aba !== "sql" && aba !== "99food" && (
          <div style={{ marginLeft: "auto", display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            {aba !== "lancamentos" && (
              <div style={{ display: "flex", border: `1px solid ${cor.bordaCampo}`, borderRadius: 8, overflow: "hidden" }} title="Plataforma">
                {PLATAFORMAS.map((p) => (
                  <button key={p.id} onClick={() => setPlataforma(p.id)}
                          style={{ padding: "8px 12px", border: "none", cursor: "pointer", fontSize: 13,
                            background: plataforma === p.id ? cor.destaque : cor.campo, color: plataforma === p.id ? "#fff" : cor.texto,
                            fontWeight: plataforma === p.id ? 700 : 400 }}>
                    {p.rotulo}
                  </button>
                ))}
              </div>
            )}
            <div style={{ display: "flex", border: `1px solid ${cor.bordaCampo}`, borderRadius: 8, overflow: "hidden" }}>
              {["SEMANAL", "MENSAL"].map((t) => (
                <button key={t} onClick={() => trocarTipo(t)}
                        style={{ padding: "8px 12px", border: "none", cursor: "pointer", fontSize: 13,
                          background: tipo === t ? cor.destaque : cor.campo, color: tipo === t ? "#fff" : cor.texto, fontWeight: tipo === t ? 700 : 400 }}>
                  {t === "SEMANAL" ? "Semanal" : "Mensal"}
                </button>
              ))}
            </div>
            <button style={navBtn} disabled={!periodo} onClick={() => setInicio(moverPeriodo(periodo, -1))}>◀</button>
            <div style={{ minWidth: 150, textAlign: "center", fontWeight: 600 }}>
              {periodo ? rotuloPeriodo(periodo) : "—"}
            </div>
            <button style={navBtn} disabled={!periodo} onClick={() => setInicio(moverPeriodo(periodo, 1))}>▶</button>
            {inicio && <button style={{ ...navBtn, fontSize: 12 }} onClick={() => setInicio(null)}>Último fechado</button>}
          </div>
        )}
      </div>

      <div style={{ display: "flex", gap: 4, borderBottom: `1px solid ${cor.borda}`, flexWrap: "wrap" }}>
        {abas.filter((a) => !a.precisaBase || baseConfigurada).map((a) => (
          <button key={a.id} onClick={() => setAba(a.id)}
                  style={{ background: "none", border: "none", cursor: "pointer", padding: "10px 14px", fontSize: 14,
                    color: aba === a.id ? cor.texto : cor.textoSuave, fontWeight: aba === a.id ? 700 : 400,
                    borderBottom: `2px solid ${aba === a.id ? cor.destaque : "transparent"}` }}>
            {a.rotulo}
          </button>
        ))}
        {aba === "loja" && (
          <div style={{ marginLeft: "auto", display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap", alignSelf: "center" }}>
            {selecionadas.length > 1 && selecionadas.map((c) => (
              <span key={c} style={{ display: "inline-flex", alignItems: "center", gap: 4, fontSize: 12, padding: "3px 8px",
                                     borderRadius: 999, border: `1px solid ${cor.bordaCampo}`, background: cor.campo }}>
                {nomeLoja(c)}
                <button title="Tirar da soma" onClick={() => trocarLojas(selecionadas.filter((x) => x !== c))}
                        style={{ border: "none", background: "none", cursor: "pointer", color: cor.textoSuave, padding: 0 }}>✕</button>
              </span>
            ))}
            {selecionadas.length <= 1 && (
              <select value={lojaChave || ""} onChange={(e) => trocarLojas(e.target.value ? [e.target.value] : [])}
                      style={{ ...campo, maxWidth: 320 }}>
                <option value="">Escolha a loja...</option>
                {opcoesLoja.map((l) => <option key={l.chave} value={l.chave}>{l.nome}</option>)}
              </select>
            )}
            {selecionadas.length >= 1 && (
              <select value="" onChange={(e) => e.target.value && trocarLojas([...selecionadas, e.target.value])}
                      style={{ ...campo, maxWidth: 220 }} title="Somar outra loja a esta">
                <option value="">+ somar loja...</option>
                {opcoesLoja.filter((l) => !selecionadas.includes(l.chave)).map((l) => <option key={l.chave} value={l.chave}>{l.nome}</option>)}
              </select>
            )}
          </div>
        )}
      </div>

      {erro && <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>}
      {carregando && <div style={{ color: cor.textoSuave, fontSize: 13 }}>Carregando...</div>}

      {aba === "carteira" && <Carteira dados={carteira} onAbrirLoja={abrirLoja} />}
      {aba === "loja" && (lojaChave
        ? <BoletimLoja dados={loja} onAtualizar={carregarLoja} somenteLeitura={mentorado} />
        : <div style={{ color: cor.textoSuave }}>Escolha uma loja acima, ou clique numa loja na aba Carteira.</div>)}
      {aba === "lancamentos" && !mentorado && baseConfigurada && <LancamentosBase periodo={carteira?.periodo} onSalvo={carregarCarteira} />}
      {aba === "lancamentos" && !mentorado && !baseConfigurada && <Lancamentos dados={carteira} onSalvo={carregarCarteira} />}
      {aba === "coleta" && !mentorado && <Coleta />}
      {aba === "sql" && !mentorado && baseConfigurada && <ConsultaBase />}
      {aba === "99food" && !mentorado && <Food99 />}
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
