import { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { lojasIfoodApi } from "../../services/api";
import { cores, pilula, s } from "../monitor/ui";
import Segmentado from "../Segmentado";

// Liga as lojas da calculadora às unidades do iFood. Lojas que já existem só são ligadas (nada é importado);
// uma loja pode agrupar várias unidades (rede) e a unidade principal é a que manda no preço.

const FILTROS = [
  { id: "TODAS", rotulo: "Todas" },
  { id: "SUGESTAO", rotulo: "Com sugestão" },
  { id: "SEM", rotulo: "Sem iFood" },
  { id: "LIGADAS", rotulo: "Ligadas" },
];

function normalizar(t) {
  return String(t || "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
}

function pct(n) {
  return `${Math.round(Number(n) * 100)}%`;
}

const VISIVEIS = 4; // rede grande: mostra as primeiras unidades e "ver mais"

function LinhaLoja({ l, livres, ocupado, onVincular }) {
  const [adicionar, setAdicionar] = useState("");
  const [todas, setTodas] = useState(false);
  const unidades = todas ? l.unidades : l.unidades.slice(0, VISIVEIS);
  const escondidas = l.unidades.length - unidades.length;
  const ids = l.unidades.map((u) => u.merchantId);
  const temSug = l.sugestoes.length > 0;
  return (
    <tr style={{ background: temSug ? "rgba(244,184,63,0.10)" : undefined }}>
      <td style={{ ...s.td, verticalAlign: "top", minWidth: 180 }}>
        <div style={{ fontWeight: "bold" }}>{l.nome}</div>
        <div style={s.suave}>{l.itens} {l.itens === 1 ? "item" : "itens"}</div>
      </td>
      <td style={{ ...s.td, verticalAlign: "top", minWidth: 320 }}>
        <div style={{ display: "grid", gap: 6 }}>
          {unidades.map((u) => (
            <div key={u.merchantId} style={{ display: "flex", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
              <label style={{ display: "flex", alignItems: "center", gap: 6, cursor: "pointer" }}
                     title="A unidade principal é a que manda no preço dos itens">
                <input type="radio" name={`principal-${l.id}`} checked={u.principal} disabled={ocupado || l.unidades.length < 2}
                       onChange={() => onVincular(l.id, ids, u.merchantId)} />
                <span>{u.nome}</span>
              </label>
              {u.principal && l.unidades.length > 1 && <span style={pilula(cores.azul)}>principal</span>}
              <span style={{ ...s.suave, fontSize: 12.5 }}>{u.pedidosSemana} pedidos/sem.</span>
              <button type="button" disabled={ocupado}
                      style={{ width: 24, height: 24, padding: 0, borderRadius: 6, border: `1px solid ${cores.borda}`, background: "transparent",
                               color: cores.textoSuave, cursor: "pointer", fontSize: 12, lineHeight: "22px" }}
                      aria-label={`Tirar ${u.nome} desta loja`}
                      onClick={() => onVincular(l.id, ids.filter((m) => m !== u.merchantId), null)}>✕</button>
            </div>
          ))}
          {(escondidas > 0 || (todas && l.unidades.length > VISIVEIS)) && (
            <button type="button" onClick={() => setTodas((v) => !v)}
                    style={{ alignSelf: "flex-start", background: "none", border: "none", padding: 0, cursor: "pointer",
                             color: cores.destaque, fontWeight: 600, fontSize: 13 }}>
              {todas ? "mostrar menos" : `ver mais ${escondidas} ${escondidas === 1 ? "unidade" : "unidades"}`}
            </button>
          )}
          {l.sugestoes.map((g) => (
            <div key={g.merchantId} style={{ display: "flex", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
              <span style={pilula(cores.amarelo)}>sugestão {pct(g.nota)}</span>
              <span>{g.nome}</span>
              <span style={s.suave}>{g.pedidosSemana} pedidos/sem.</span>
            </div>
          ))}
          {l.unidades.length === 0 && !temSug && <span style={s.suave}>Nenhuma unidade do iFood ligada.</span>}
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <select style={{ ...s.input, maxWidth: 300 }} value={adicionar} disabled={ocupado}
                    onChange={(e) => setAdicionar(e.target.value)} aria-label={`Adicionar unidade do iFood em ${l.nome}`}>
              <option value="">+ adicionar unidade…</option>
              {livres.map((m) => <option key={m.merchantId} value={m.merchantId}>{m.nome}</option>)}
            </select>
            {adicionar && (
              <button type="button" style={s.botaoSec} disabled={ocupado}
                      onClick={() => { onVincular(l.id, [...ids, adicionar], null); setAdicionar(""); }}>Adicionar</button>
            )}
          </div>
        </div>
      </td>
      <td style={{ ...s.td, verticalAlign: "top", textAlign: "right", whiteSpace: "nowrap" }}>
        {temSug && (
          <button type="button" style={s.botao} disabled={ocupado}
                  onClick={() => onVincular(l.id, [...ids, ...l.sugestoes.map((g) => g.merchantId)], null)}>
            {l.sugestoes.length === 1 ? "Confirmar sugestão" : `Confirmar as ${l.sugestoes.length}`}
          </button>
        )}
        {!temSug && l.unidades.length > 0 && <span style={pilula(cores.verde)}>Ligada</span>}
      </td>
    </tr>
  );
}

function LinhaSemCadastro({ m, lojas, ocupado, onVincularExistente, onCriar }) {
  const [loja, setLoja] = useState("");
  return (
    <tr>
      <td style={s.td}><div style={{ fontWeight: "bold" }}>{m.nome}</div></td>
      <td style={{ ...s.td, textAlign: "right" }}>{m.pedidosSemana}</td>
      <td style={{ ...s.td, textAlign: "right" }}>
        <div style={{ display: "inline-flex", gap: 6, flexWrap: "wrap", justifyContent: "flex-end" }}>
          <select style={{ ...s.input, maxWidth: 240 }} value={loja} disabled={ocupado}
                  onChange={(e) => setLoja(e.target.value)} aria-label={`Ligar ${m.nome} a uma loja existente`}>
            <option value="">Ligar a uma loja existente…</option>
            {lojas.map((l) => <option key={l.id} value={l.id}>{l.nome}</option>)}
          </select>
          {loja ? (
            <button type="button" style={s.botaoSec} disabled={ocupado}
                    onClick={() => { onVincularExistente(Number(loja), m.merchantId); setLoja(""); }}>Ligar</button>
          ) : (
            <button type="button" style={s.botao} disabled={ocupado} onClick={() => onCriar(m)}>Criar loja</button>
          )}
        </div>
      </td>
    </tr>
  );
}

export default function VinculoIfood({ onLojasMudaram }) {
  const navigate = useNavigate();
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  const [aviso, setAviso] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const [filtro, setFiltro] = useState("TODAS");
  const [busca, setBusca] = useState("");
  const [verSem, setVerSem] = useState(10);

  useEffect(() => {
    lojasIfoodApi.painel().then(setDados).catch((e) => setErro(e.message));
  }, []);

  async function executar(fn, mensagem) {
    setOcupado(true);
    setErro("");
    setAviso("");
    try {
      const r = await fn();
      setDados(r.painel || r);
      if (mensagem) setAviso(typeof mensagem === "function" ? mensagem(r) : mensagem);
      return r;
    } catch (e) {
      setErro(e.message);
      return null;
    } finally {
      setOcupado(false);
    }
  }

  const vincular = (lojaId, merchantIds, principal) =>
    executar(() => lojasIfoodApi.vincular(lojaId, merchantIds, principal));

  const lojasDe = useMemo(() => {
    const m = {};
    (dados?.lojas || []).forEach((l) => { m[l.id] = l; });
    return m;
  }, [dados]);

  if (!dados) {
    return (
      <div style={s.card}>
        <h3 style={s.cardTitulo}>Ligar ao iFood</h3>
        {erro ? <div style={s.erro}>{erro}</div> : <div style={s.suave}>Carregando…</div>}
      </div>
    );
  }

  const r = dados.resumo || {};
  const b = normalizar(busca);
  const lojas = dados.lojas.filter((l) => {
    if (b && !normalizar(l.nome).includes(b)) return false;
    if (filtro === "SUGESTAO") return l.sugestoes.length > 0;
    if (filtro === "SEM") return l.unidades.length === 0 && l.sugestoes.length === 0;
    if (filtro === "LIGADAS") return l.unidades.length > 0;
    return true;
  });
  const contagem = {
    TODAS: dados.lojas.length,
    SUGESTAO: r.comSugestao,
    SEM: dados.lojas.filter((l) => l.unidades.length === 0 && l.sugestoes.length === 0).length,
    LIGADAS: r.ligadas,
  };
  const totalSug = dados.lojas.reduce((n, l) => n + (l.sugestoes.length ? 1 : 0), 0);

  return (
    <div style={{ ...s.card, display: "grid", gap: 14 }}>
      <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", gap: 12, alignItems: "flex-end" }}>
        <div>
          <h3 style={{ ...s.cardTitulo, margin: 0 }}>Ligar ao iFood</h3>
          <p style={{ ...s.suave, margin: "4px 0 0", maxWidth: 720 }}>
            Cada loja aponta para uma ou mais unidades do iFood (rede: várias unidades na mesma loja). Para as lojas que já
            existem é só a ligação: os itens cadastrados não mudam. A unidade principal é a que manda no preço.
          </p>
        </div>
        {totalSug > 0 && (
          <button type="button" style={s.botao} disabled={ocupado}
                  onClick={() => executar(() => lojasIfoodApi.aceitarSugestoes(), (x) => `${x.lojas} lojas ligadas pelas sugestões.`)}>
            Aceitar as sugestões de {totalSug} {totalSug === 1 ? "loja" : "lojas"}
          </button>
        )}
      </div>

      <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
        <span style={pilula(cores.cinza)}>{r.lojas} lojas na calculadora</span>
        <span style={pilula(cores.verde)}>{r.ligadas} ligadas</span>
        <span style={pilula(cores.amarelo)}>{r.comSugestao} com sugestão</span>
        <span style={pilula(cores.azul)}>{r.semCadastro} unidades do iFood sem loja</span>
      </div>

      {erro && <div style={s.erro}>{erro}</div>}
      {aviso && <div style={s.ok}>{aviso}</div>}

      <div style={{ display: "flex", flexWrap: "wrap", gap: 8, justifyContent: "space-between", alignItems: "center" }}>
        <Segmentado rotulo="Filtrar lojas" valor={filtro} onChange={setFiltro}
                    opcoes={FILTROS.map((f) => ({ id: f.id, rotulo: f.rotulo, contagem: contagem[f.id] ?? 0 }))} />
        <input style={{ ...s.input, width: 220, maxWidth: "100%", minHeight: 36, padding: "6px 10px", boxSizing: "border-box" }}
               placeholder="Buscar loja" aria-label="Buscar loja" value={busca} onChange={(e) => setBusca(e.target.value)} />
      </div>

      <div style={s.tabelaWrap}>
        <table style={s.tabela}>
          <thead>
            <tr>
              <th style={s.th}>Loja na calculadora</th>
              <th style={s.th}>Unidades no iFood</th>
              <th style={{ ...s.th, textAlign: "right" }}>Ação</th>
            </tr>
          </thead>
          <tbody>
            {lojas.map((l) => (
              <LinhaLoja key={l.id} l={l} livres={dados.semCadastro} ocupado={ocupado} onVincular={vincular} />
            ))}
            {lojas.length === 0 && (
              <tr><td colSpan={3} style={{ ...s.td, ...s.vazio }}>Nenhuma loja neste filtro.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <div>
        <h4 style={{ margin: "8px 0 4px" }}>Unidades do iFood que ainda não estão na calculadora</h4>
        <p style={{ ...s.suave, margin: "0 0 8px" }}>
          Mais uma unidade de uma rede que já temos? Ligue à loja existente. Loja nova? Crie a loja: ela já sai ligada ao iFood.
        </p>
        <div style={s.tabelaWrap}>
          <table style={s.tabela}>
            <thead>
              <tr>
                <th style={s.th}>Unidade no iFood</th>
                <th style={{ ...s.th, textAlign: "right" }}>Pedidos na última semana</th>
                <th style={{ ...s.th, textAlign: "right" }}>Ação</th>
              </tr>
            </thead>
            <tbody>
              {dados.semCadastro.slice(0, verSem).map((m) => (
                <LinhaSemCadastro key={m.merchantId} m={m} lojas={dados.lojas} ocupado={ocupado}
                  onVincularExistente={(lojaId, merchantId) =>
                    vincular(lojaId, [...(lojasDe[lojaId]?.unidades || []).map((u) => u.merchantId), merchantId], null)}
                  onCriar={async (mm) => {
                    const x = await executar(() => lojasIfoodApi.criar(mm.merchantId),
                      `Loja criada a partir de “${mm.nome}”, já ligada ao iFood.`);
                    if (x && onLojasMudaram) onLojasMudaram();
                    if (x?.lojaId) {
                      try { localStorage.setItem("cmv.loja", String(x.lojaId)); } catch { /* sem armazenamento */ }
                      navigate("/cmv"); // loja nova: lá aparece a importação do cardápio
                    }
                  }} />
              ))}
              {dados.semCadastro.length === 0 && (
                <tr><td colSpan={3} style={{ ...s.td, ...s.vazio }}>Todas as unidades do iFood estão ligadas.</td></tr>
              )}
            </tbody>
          </table>
        </div>
        {dados.semCadastro.length > verSem && (
          <button type="button" style={{ ...s.botaoSec, marginTop: 8 }} onClick={() => setVerSem((n) => n + 20)}>
            Ver mais ({dados.semCadastro.length - verSem} restantes)
          </button>
        )}
      </div>
    </div>
  );
}
