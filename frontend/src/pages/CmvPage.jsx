import { useEffect, useMemo, useState } from "react";
import { cmvApi } from "../services/api";
import { cores, pilula, s, useTelaEstreita } from "../components/monitor/ui";
import Segmentado from "../components/Segmentado";
import { reais, lerPreco } from "../components/cardapio/Controles";
import ImportarIfood from "../components/cmv/ImportarIfood";
import PlanilhaCustos from "../components/cmv/PlanilhaCustos";

// Controle de CMV da loja: CMV editável a qualquer momento (com histórico), CMV % e lucro com o preço do iFood,
// e "não será mais comercializado". Mentorado: só a(s) loja(s) dele.

const FILTROS = [
  { id: "VENDENDO", rotulo: "À venda" },
  { id: "SEM_CMV", rotulo: "Sem CMV" },
  { id: "PARADOS", rotulo: "Fora de venda" },
  { id: "PRECO", rotulo: "Preço mudou" },
];

const FONTES = { CADASTRO: "cadastro", MANUAL: "edição do CMV", PLANILHA: "planilha de custos", IMPORTACAO: "importação", PRECO: "preço do iFood atualizado" };

function normalizar(t) {
  return String(t || "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
}

function num(v) {
  return v == null ? null : Number(v);
}

function pct(v, casas = 1) {
  return v == null ? "—" : `${Number(v).toLocaleString("pt-BR", { minimumFractionDigits: casas, maximumFractionDigits: casas })}%`;
}

function data(v) {
  if (!v) return "—";
  const d = new Date(v);
  const hoje = new Date();
  if (d.toDateString() === hoje.toDateString()) return "hoje";
  return d.toLocaleDateString("pt-BR", { day: "2-digit", month: "2-digit", year: d.getFullYear() === hoje.getFullYear() ? undefined : "2-digit" });
}

function paraTexto(v) {
  return v == null ? "" : Number(v).toFixed(2).replace(".", ",");
}

/** "?" ao lado do título da coluna: explica a coluna ao passar o mouse, focar ou tocar. */
function Ajuda({ texto, rotulo }) {
  const [aberto, setAberto] = useState(false);
  return (
    <span style={{ position: "relative", display: "inline-block", marginLeft: 4 }}
          onMouseEnter={() => setAberto(true)} onMouseLeave={() => setAberto(false)}>
      <button type="button" aria-label={`O que é ${rotulo}?`} aria-expanded={aberto}
              onClick={(e) => { e.stopPropagation(); setAberto((v) => !v); }}
              onFocus={() => setAberto(true)} onBlur={() => setAberto(false)}
              style={{ width: 18, height: 18, borderRadius: "50%", border: `1px solid ${cores.borda}`, background: "transparent",
                       color: "inherit", fontSize: 11, fontWeight: 700, lineHeight: "16px", padding: 0, cursor: "help" }}>?</button>
      {aberto && (
        <span role="tooltip" style={{ position: "absolute", top: 24, right: 0, zIndex: 20, width: 260, padding: "10px 12px",
                                      background: "var(--rz-card, #fff)", color: "var(--rz-texto, #2A2019)", border: `1px solid ${cores.borda}`,
                                      borderRadius: 10, boxShadow: "0 6px 20px rgba(0,0,0,0.12)", fontSize: 12.5, fontWeight: 400,
                                      lineHeight: 1.45, textAlign: "left", whiteSpace: "normal", textTransform: "none" }}>
          {texto}
        </span>
      )}
    </span>
  );
}

function CampoCmv({ item, onSalvar, ocupado }) {
  // a linha remonta (key com o CMV) quando o valor salvo muda, então o texto começa sempre do CMV atual
  const [texto, setTexto] = useState(paraTexto(item.cmv));
  function salvar() {
    const novo = texto.trim() === "" ? null : lerPreco(texto);
    if (texto.trim() !== "" && (novo == null || Number.isNaN(novo))) {
      setTexto(paraTexto(item.cmv));
      return;
    }
    const atual = num(item.cmv);
    if ((novo == null && atual == null) || (novo != null && atual != null && Math.abs(novo - atual) < 0.005)) return;
    onSalvar(item, novo);
  }
  return (
    <input
      value={texto}
      disabled={ocupado}
      inputMode="decimal"
      placeholder="preencher"
      aria-label={`CMV de ${item.nome}`}
      onChange={(e) => setTexto(e.target.value)}
      onBlur={salvar}
      onKeyDown={(e) => { if (e.key === "Enter") e.currentTarget.blur(); }}
      onClick={(e) => e.stopPropagation()}
      style={{ ...s.input, width: 96, textAlign: "right", borderColor: item.cmv == null ? cores.laranja : undefined }}
    />
  );
}

/** Preço, CMV % e lucro do item numa unidade; alerta + Atualizar quando o iFood está com outro preço. */
function CelulaUnidade({ up, mostrarLucro, ocupado, onAtualizar, compacta = false }) {
  if (!up.vende && up.preco == null) {
    return <span style={{ ...s.suave, fontSize: 12.5 }}>não vende aqui</span>;
  }
  const p = num(up.cmvPercentual);
  return (
    <div style={{ display: "flex", flexDirection: "column", alignItems: compacta ? "flex-start" : "flex-end", gap: 2 }}>
      <span style={{ fontWeight: 600 }}>{up.preco != null ? reais(up.preco) : <span style={s.suave}>sem preço</span>}</span>
      {(p != null || (mostrarLucro && up.lucroPercentual != null)) && (
        <span style={{ fontSize: 12, whiteSpace: "nowrap" }}>
          {p != null && <span style={{ color: p >= 40 ? cores.vermelho : undefined, fontWeight: p >= 40 ? 700 : 400 }}>CMV {pct(p)}</span>}
          {mostrarLucro && up.lucroPercentual != null && (
            <span style={{ color: num(up.lucroPercentual) < 0 ? cores.vermelho : cores.textoSuave }}> · lucro {pct(up.lucroPercentual)}</span>
          )}
        </span>
      )}
      {!up.vende && <span style={{ ...s.suave, fontSize: 11.5 }}>saiu do cardápio daqui</span>}
      {up.alerta && (
        <>
          <span style={{ fontSize: 12, fontWeight: 700, color: cores.vermelho, whiteSpace: "nowrap" }}>iFood agora: {reais(up.precoAgora)}</span>
          <button type="button" style={{ ...s.botaoSec, padding: "2px 10px", minHeight: 0, fontSize: 12 }} disabled={ocupado}
                  onClick={(e) => { e.stopPropagation(); onAtualizar(); }}>Atualizar</button>
        </>
      )}
    </div>
  );
}

/** Etiqueta de onde o item é vendido, quando não é em todas as unidades. */
function OndeVende({ item, total }) {
  if (total < 2 || item.vendidoEm === 0 || item.vendidoEm === total) return null;
  const onde = item.unidades.filter((u) => u.vende).map((u) => u.apelido);
  return (
    <span style={{ ...pilula(cores.azul), marginLeft: 6 }} title={`Vendido em: ${onde.join(", ")}`}>
      {item.vendidoEm === 1 ? `só ${onde[0]}` : `em ${item.vendidoEm} de ${total}`}
    </span>
  );
}

/** CMV % de uma linha do histórico: o CMV daquele momento ÷ o preço do iFood daquele momento. */
function pctEpoca(m) {
  return m.cmv != null && m.preco != null && Number(m.preco) > 0 ? (Number(m.cmv) / Number(m.preco)) * 100 : null;
}

function Historico({ item, mudancas }) {
  if (!item) {
    return <div style={s.suave}>Clique num item para ver o histórico do CMV.</div>;
  }
  // barras: um ponto por momento (CMV ou preço que mudou), com o CMV % daquela época embaixo
  const pontos = [...(mudancas || [])].filter((m) => m.cmv != null).reverse().slice(-6);
  const max = Math.max(...pontos.map((m) => Number(m.cmv)), 0.01);
  const comPct = pontos.filter((m) => pctEpoca(m) != null);
  const pctIni = comPct.length ? pctEpoca(comPct[0]) : null;
  const pctFim = comPct.length ? pctEpoca(comPct[comPct.length - 1]) : null;
  return (
    <div style={{ display: "grid", gap: 14 }}>
      <div>
        <div style={{ ...s.suave, textTransform: "uppercase", fontWeight: 600, fontSize: 12 }}>Histórico de CMV</div>
        <div style={{ fontWeight: 800, fontSize: 18, marginTop: 4 }}>{item.nome}</div>
        {item.unidades && item.unidades.length > 1 ? (
          <div style={{ display: "grid", gap: 2, marginTop: 4 }}>
            {item.unidades.filter((u) => u.preco != null || u.vende).map((u) => (
              <div key={u.merchantId} style={{ ...s.suave, fontSize: 13 }}>
                {u.apelido}: {u.preco != null ? reais(u.preco) : "sem preço"}{u.cmvPercentual != null ? ` · CMV ${pct(u.cmvPercentual)}` : ""}
              </div>
            ))}
            <div style={{ ...s.suave, fontSize: 11.5, marginTop: 2 }}>
              O CMV % do histórico usa o preço da {item.unidades.find((u) => u.principal)?.apelido || "unidade principal"} (principal).
            </div>
          </div>
        ) : (
          <div style={s.suave}>Preço no iFood: {item.precoIfood != null ? reais(item.precoIfood) : "não informado"}</div>
        )}
      </div>
      {mudancas == null && <div style={s.suave}>Carregando…</div>}
      {pontos.length > 0 && (
        <div>
          <div style={{ display: "flex", alignItems: "flex-end", gap: 8, height: 120, padding: "8px 2px", borderBottom: `1px solid ${cores.borda}` }}>
            {pontos.map((m, i) => (
              <div key={i} style={{ flex: 1, display: "flex", flexDirection: "column", alignItems: "center", gap: 4 }}>
                <span style={{ fontSize: 12, fontWeight: 700 }}>{paraTexto(m.cmv)}</span>
                <div style={{ width: "100%", height: Math.max(8, (Number(m.cmv) / max) * 82), borderRadius: "6px 6px 0 0",
                              background: i === pontos.length - 1 ? cores.azul : "#9DBFDD" }} />
              </div>
            ))}
          </div>
          <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
            {pontos.map((m, i) => (
              <span key={i} style={{ flex: 1, textAlign: "center", fontSize: 12, lineHeight: 1.3 }}>
                <span style={s.suave}>{data(m.quando)}</span><br />
                <b style={{ color: pctEpoca(m) >= 40 ? cores.vermelho : undefined }}>{pctEpoca(m) != null ? pct(pctEpoca(m)) : "—"}</b>
              </span>
            ))}
          </div>
          <div style={{ ...s.suave, fontSize: 11.5, marginTop: 4 }}>Barras: CMV em R$ · embaixo: CMV % com o preço da época</div>
        </div>
      )}
      <div style={{ display: "grid", gap: 10 }}>
        {(mudancas || []).map((m, i) => {
          const ehPreco = m.fonte === "PRECO";
          const varia = ehPreco
            ? (m.preco != null && m.precoAnterior != null && Number(m.precoAnterior) > 0 ? ((Number(m.preco) - Number(m.precoAnterior)) / Number(m.precoAnterior)) * 100 : null)
            : (m.cmv != null && m.anterior != null && Number(m.anterior) > 0 ? ((Number(m.cmv) - Number(m.anterior)) / Number(m.anterior)) * 100 : null);
          // CMV subir é ruim (vermelho); preço subir melhora o CMV % (verde)
          const ruim = varia != null && (ehPreco ? varia < 0 : varia > 0);
          const p = pctEpoca(m);
          return (
            <div key={i} style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
              <div>
                {ehPreco ? (
                  <><b>Preço iFood {reais(m.preco)}</b> · {data(m.quando)}</>
                ) : (
                  <><b>{m.cmv != null ? reais(m.cmv) : "sem CMV"}</b> · {data(m.quando)}</>
                )}
                <div style={{ fontSize: 12.5 }}>
                  {p != null ? <>CMV {pct(p)} do preço{!ehPreco && m.preco != null ? ` (R$ ${paraTexto(m.preco)})` : ""}</> : <span style={s.suave}>sem preço nessa época</span>}
                  {ehPreco && m.precoAnterior != null && <span style={s.suave}> · era {reais(m.precoAnterior)}</span>}
                </div>
                <div style={{ ...s.suave, fontSize: 12 }}>{FONTES[m.fonte] || m.fonte}{m.usuario ? ` · por ${m.usuario}` : ""}</div>
              </div>
              {varia != null && Math.abs(varia) >= 0.05 && (
                <span style={{ ...pilula(ruim ? cores.vermelho : cores.verde), alignSelf: "center" }}>
                  {varia > 0 ? "▲" : "▼"} {pct(Math.abs(varia))}
                </span>
              )}
            </div>
          );
        })}
      </div>
      {pctIni != null && pctFim != null && Math.abs(pctFim - pctIni) >= 1 && (
        <div style={{ background: pctFim > pctIni ? "rgba(244,184,63,0.18)" : "rgba(30,113,72,0.10)", borderRadius: 12, padding: 12, fontSize: 13 }}>
          O CMV foi de {pct(pctIni)} para {pct(pctFim)} do preço desde {data(comPct[0].quando)}
          {pctFim > pctIni ? ": o custo subiu mais que o preço." : ": a margem melhorou."}
        </div>
      )}
    </div>
  );
}

function NovoItem({ ocupado, onCriar, onCancelar }) {
  const [nome, setNome] = useState("");
  const [cmv, setCmv] = useState("");
  const [preco, setPreco] = useState("");
  return (
    <form
      style={{ ...s.card, display: "flex", flexWrap: "wrap", gap: 10, alignItems: "flex-end" }}
      onSubmit={(e) => { e.preventDefault(); onCriar({ nome, cmv: cmv ? lerPreco(cmv) : null, precoIfood: preco ? lerPreco(preco) : null }); }}
    >
      <label style={{ ...s.label, flex: "2 1 220px" }}>Nome do item
        <input style={s.input} value={nome} onChange={(e) => setNome(e.target.value)} required autoFocus />
      </label>
      <label style={{ ...s.label, flex: "1 1 120px" }}>CMV (R$)
        <input style={s.input} value={cmv} onChange={(e) => setCmv(e.target.value)} inputMode="decimal" placeholder="opcional" />
      </label>
      <label style={{ ...s.label, flex: "1 1 140px" }}>Preço no iFood (R$)
        <input style={s.input} value={preco} onChange={(e) => setPreco(e.target.value)} inputMode="decimal" placeholder="opcional" />
      </label>
      <div style={{ display: "flex", gap: 8 }}>
        <button type="submit" style={s.botao} disabled={ocupado}>Criar item</button>
        <button type="button" style={s.botaoSec} onClick={onCancelar}>Cancelar</button>
      </div>
    </form>
  );
}

export default function CmvPage({ mentorado = false }) {
  const [lojas, setLojas] = useState(null);
  const [lojaId, setLojaId] = useState("");
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  const [aviso, setAviso] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const [filtro, setFiltro] = useState("VENDENDO");
  const [busca, setBusca] = useState("");
  const [selecionado, setSelecionado] = useState(null);
  const [abertos, setAbertos] = useState({});
  const [historico, setHistorico] = useState(null);
  const [novo, setNovo] = useState(false);
  const [planilha, setPlanilha] = useState(false);
  const estreita = useTelaEstreita(1000);
  // mesma grade de 4 colunas para os cartões e para tabela (3) + histórico (1): as bordas se alinham
  const grade = { display: "grid", gap: 16, gridTemplateColumns: estreita ? "repeat(2, minmax(0, 1fr))" : "repeat(4, minmax(0, 1fr))" };

  useEffect(() => {
    cmvApi.lojas().then((l) => {
      setLojas(l);
      const salvo = (() => { try { return localStorage.getItem("cmv.loja"); } catch { return null; } })();
      const escolhida = l.find((x) => String(x.id) === salvo) || l[0];
      if (escolhida) setLojaId(String(escolhida.id));
    }).catch((e) => setErro(e.message));
  }, []);

  useEffect(() => {
    if (!lojaId) return;
    try { localStorage.setItem("cmv.loja", lojaId); } catch { /* sem armazenamento */ }
    setDados(null);
    setSelecionado(null);
    setHistorico(null);
    cmvApi.loja(lojaId).then(setDados).catch((e) => setErro(e.message));
  }, [lojaId]);

  useEffect(() => {
    if (!selecionado) return;
    setHistorico(null);
    cmvApi.historico(selecionado).then(setHistorico).catch(() => setHistorico([]));
  }, [selecionado, dados]);

  async function recarregar() {
    setDados(await cmvApi.loja(lojaId));
  }

  async function salvarCmv(item, valor) {
    setOcupado(true);
    setErro("");
    try {
      await cmvApi.salvarCmv(item.id, valor);
      await recarregar();
      setSelecionado(item.id);
    } catch (e) {
      setErro(e.message);
    } finally {
      setOcupado(false);
    }
  }

  async function marcarVendendo(item, valor) {
    setOcupado(true);
    setErro("");
    try {
      await cmvApi.comercializado(item.id, valor);
      await recarregar();
      setAviso(valor ? `“${item.nome}” voltou para a lista de itens à venda.` : `“${item.nome}” marcado como não será mais comercializado.`);
    } catch (e) {
      setErro(e.message);
    } finally {
      setOcupado(false);
    }
  }

  async function atualizarPrecos(ids, merchantId) {
    setOcupado(true);
    setErro("");
    try {
      const x = await cmvApi.atualizarPrecos(lojaId, ids, merchantId);
      setDados(x.loja);
      setAviso(x.atualizados === 1 ? "1 preço atualizado com o do iFood." : `${x.atualizados} preços atualizados com os do iFood.`);
    } catch (e) {
      setErro(e.message);
    } finally {
      setOcupado(false);
    }
  }

  async function criar(item) {
    setOcupado(true);
    setErro("");
    try {
      setDados(await cmvApi.novoItem(lojaId, item));
      setNovo(false);
      setAviso(`Item “${item.nome}” criado.`);
    } catch (e) {
      setErro(e.message);
    } finally {
      setOcupado(false);
    }
  }

  const itens = useMemo(() => {
    if (!dados) return [];
    const b = normalizar(busca);
    return dados.itens.filter((i) => {
      if (b && !normalizar(i.nome).includes(b)) return false;
      if (filtro === "PARADOS") return !i.comercializado;
      if (!i.comercializado) return false;
      if (filtro === "SEM_CMV") return i.cmv == null;
      if (filtro === "PRECO") return !!i.alertaPreco;
      return true;
    });
  }, [dados, filtro, busca]);

  const itemSel = dados?.itens.find((i) => i.id === selecionado) || null;
  const r = dados?.resumo || {};
  const alertas = (r.precoMudou || 0) + (r.precoNovo || 0);
  // loja com várias unidades: até 3, uma coluna de preço por unidade; mais que isso, uma coluna com a faixa
  const unidadesLoja = dados?.unidades || [];
  const multi = unidadesLoja.length > 1;
  const colunasUnidade = multi && unidadesLoja.length <= 3;
  const contagem = { VENDENDO: r.vendendo, SEM_CMV: r.semCmv, PARADOS: r.naoComercializados, PRECO: alertas };

  return (
    <div style={{ ...s.page, display: "flex", flexDirection: "column", gap: 16 }}>
      <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "flex-end", gap: 16 }}>
        <div style={{ minWidth: 0 }}>
          <div style={{ ...s.suave, textTransform: "uppercase", fontWeight: 600, fontSize: 12, letterSpacing: ".04em" }}>Controle de CMV</div>
          <h2 style={{ ...s.titulo, margin: "4px 0 0" }}>{dados?.nome || "CMV"}</h2>
          {(dados || (lojas && lojas.length > 1)) && (
            <div style={{ display: "flex", flexWrap: "wrap", alignItems: "center", gap: 12, marginTop: 8 }}>
              {lojas && lojas.length > 1 && (
                <select style={{ ...s.input, width: "auto", maxWidth: 320, minHeight: 36, padding: "6px 10px" }} value={lojaId}
                        aria-label="Trocar loja" onChange={(e) => setLojaId(e.target.value)}>
                  {lojas.map((l) => <option key={l.id} value={l.id}>{l.nome}</option>)}
                </select>
              )}
              {dados && (
            <span style={{ ...s.suave, fontSize: 13 }}>
              {dados.unidades.length === 0
                ? (mentorado ? "Loja ainda sem unidade do iFood ligada." : "Loja ainda não ligada ao iFood (ligue na aba Lojas).")
                : `Ligada a ${dados.unidades.length === 1 ? dados.unidades[0].nome : `${dados.unidades.length} unidades do iFood (principal: ${dados.unidades[0].nome})`}`}
            </span>
              )}
            </div>
          )}
        </div>
        {dados && (
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <button type="button" style={s.botaoSec} onClick={() => setPlanilha(true)} disabled={planilha}>Importar planilha de custos</button>
            <button type="button" style={s.botao} onClick={() => setNovo(true)} disabled={novo}>+ Novo item</button>
          </div>
        )}
      </div>

      {erro && <div style={s.erro}>{erro}</div>}
      {aviso && <div style={s.ok}>{aviso}</div>}
      {lojas && lojas.length === 0 && (
        <div style={s.vazio}>
          {mentorado ? "Sua loja ainda não está no controle de CMV. Fale com a consultoria para ligar." : "Nenhuma loja cadastrada."}
        </div>
      )}
      {lojaId && !dados && !erro && <div style={s.suave}>Carregando…</div>}

      {dados && (
        <>
          <div style={grade}>
            {[
              ["Itens à venda", r.vendendo, r.naoComercializados ? `+ ${r.naoComercializados} não serão mais vendidos` : ""],
              ["Sem CMV", r.semCmv, r.semCmv ? "preencha para ver a margem" : "todos preenchidos", r.semCmv ? cores.vermelho : undefined],
              ["CMV médio", r.cmvMedio != null ? pct(r.cmvMedio) : "—", "do preço no iFood"],
              ["CMV sem atualizar há 30+ dias", r.cmvAntigo, "vale revisar"],
            ].map(([t, v, n, c]) => (
              <div key={t} style={{ ...s.card, padding: "16px 18px", display: "flex", flexDirection: "column", gap: 4, minHeight: 104, boxSizing: "border-box" }}>
                <div style={{ ...s.suave, textTransform: "uppercase", fontWeight: 600, fontSize: 12, letterSpacing: ".04em" }}>{t}</div>
                <div style={{ fontSize: 28, fontWeight: 800, lineHeight: 1.15, color: c }}>{v ?? "—"}</div>
                <div style={{ ...s.suave, fontSize: 13, marginTop: "auto" }}>{n || "\u00a0"}</div>
              </div>
            ))}
          </div>

          {alertas > 0 && (
            <div style={{ background: "rgba(244,184,63,0.16)", border: `2px solid ${cores.amareloMarca}`, borderRadius: 16,
                          padding: "14px 18px", display: "flex", flexWrap: "wrap", gap: 12, alignItems: "center", justifyContent: "space-between" }}>
              <div>
                <div style={{ fontWeight: 800, fontSize: 16 }}>
                  {r.precoMudou > 0 && `${r.precoMudou} ${r.precoMudou === 1 ? "preço mudou" : "preços mudaram"} no iFood`}
                  {r.precoMudou > 0 && r.precoNovo > 0 && " · "}
                  {r.precoNovo > 0 && `${r.precoNovo} ${r.precoNovo === 1 ? "item sem preço" : "itens sem preço"} aqui, com preço no iFood`}
                </div>
                {multi && r.alertasPorUnidade && Object.keys(r.alertasPorUnidade).length > 0 && (
                  <div style={{ fontSize: 13, marginTop: 2 }}>
                    {Object.entries(r.alertasPorUnidade).map(([u, n]) => `${n} na ${u}`).join(" · ")}
                  </div>
                )}
                <div style={{ ...s.suave, marginTop: 2 }}>
                  A calculadora só troca o preço quando você manda atualizar. Até lá, CMV % e lucro usam o preço antigo.
                  {dados.cardapioLidoEm && ` Cardápio do iFood lido em ${new Date(dados.cardapioLidoEm).toLocaleString("pt-BR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" })}.`}
                </div>
              </div>
              <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                {filtro !== "PRECO" && <button type="button" style={s.botaoSec} onClick={() => setFiltro("PRECO")}>Ver só esses</button>}
                <button type="button" style={s.botao} disabled={ocupado} onClick={() => atualizarPrecos(null)}>
                  Atualizar {alertas === 1 ? "o preço" : `os ${alertas} preços`}
                </button>
              </div>
            </div>
          )}

          {!mentorado && dados.itens.length === 0 && dados.unidades.length > 0 && (
            <ImportarIfood key={dados.id} lojaId={dados.id}
                           onImportado={(x) => { setDados(x.loja); setAviso(`${x.criados} itens importados do iFood. Agora é preencher o CMV.`); }} />
          )}

          {planilha && (
            <PlanilhaCustos key={dados.id} lojaId={dados.id} nomeLoja={dados.nome} onFechar={() => setPlanilha(false)}
              onSalvo={(x) => {
                setDados(x.loja);
                setPlanilha(false);
                const r2 = x.resultado;
                setAviso(`Planilha salva: ${r2.atualizados} CMVs atualizados${r2.criados ? `, ${r2.criados} itens novos` : ""}${r2.iguais ? `, ${r2.iguais} já estavam iguais` : ""}.`);
              }} />
          )}

          {novo && <NovoItem ocupado={ocupado} onCriar={criar} onCancelar={() => setNovo(false)} />}

          <div style={{ ...grade, gridTemplateColumns: estreita ? "minmax(0, 1fr)" : grade.gridTemplateColumns, alignItems: "start" }}>
            <div style={{ ...s.card, padding: 0, gridColumn: estreita ? "auto" : "span 3", minWidth: 0, overflow: "hidden" }}>
              <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", gap: 12, padding: "16px 18px", alignItems: "center",
                            borderBottom: `1px solid ${cores.borda}` }}>
                <Segmentado rotulo="Filtrar itens" valor={filtro} onChange={setFiltro}
                            opcoes={FILTROS.map((f) => ({ id: f.id, rotulo: f.rotulo, contagem: contagem[f.id] ?? 0 }))} />
                <input style={{ ...s.input, width: 220, maxWidth: "100%", minHeight: 36, padding: "6px 10px", boxSizing: "border-box" }}
                       placeholder="Buscar item" aria-label="Buscar item" value={busca} onChange={(e) => setBusca(e.target.value)} />
              </div>
              <div style={s.tabelaWrap}>
                <table style={s.tabela}>
                  <thead>
                    <tr>
                      <th style={s.th}>Item</th>
                      {!multi && <th style={{ ...s.th, textAlign: "right" }}>Preço iFood</th>}
                      <th style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }}>
                        CMV (R$)
                        {multi && <Ajuda rotulo="CMV" texto="O custo é da loja: um CMV só, que vale para todas as unidades. O preço e o CMV % são de cada unidade." />}
                      </th>
                      {!multi && <th style={{ ...s.th, textAlign: "right" }}>CMV %</th>}
                      {!multi && dados.percentuaisDefinidos && (
                        <th style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }}>
                          Lucro
                          <Ajuda rotulo="Lucro" texto="Lucro estimado de cada venda no iFood: parte do preço no iFood, tira o CMV e os percentuais cadastrados da loja (imposto, taxa do iFood, custo fixo etc.). Só aparece se a loja tiver esses percentuais cadastrados (aba Lojas)." />
                        </th>
                      )}
                      {colunasUnidade && unidadesLoja.map((u) => (
                        <th key={u.merchantId} style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }} title={u.nome}>
                          {u.apelido}
                          {u.principal && <span style={{ ...pilula(cores.azul), marginLeft: 6, textTransform: "none" }}>principal</span>}
                        </th>
                      ))}
                      {multi && !colunasUnidade && (
                        <th style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }}>
                          Preço iFood
                          <Ajuda rotulo="Preço iFood" texto={`Preço da unidade principal e a faixa entre as ${unidadesLoja.length} unidades. Clique em “ver unidades” para ver o preço, o CMV % e o lucro de cada uma.`} />
                        </th>
                      )}
                      <th style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }}>
                        CMV atualizado
                        <Ajuda rotulo="CMV atualizado" texto="Data da última mudança no CMV deste item, seja por edição aqui, pela planilha de custos ou no cadastro. Item sem mudança há 30 dias ou mais conta no aviso “CMV sem atualizar há 30+ dias”." />
                      </th>
                      <th style={{ ...s.th, textAlign: "center" }}>Vendendo</th>
                    </tr>
                  </thead>
                  <tbody>
                    {itens.map((i) => {
                      const ativa = selecionado === i.id;
                      const precosRede = (i.unidades || []).filter((u) => u.preco != null).map((u) => Number(u.preco));
                      const alertasItem = (i.unidades || []).filter((u) => u.alerta).length;
                      const linha = (
                        <tr key={i.id} onClick={() => setSelecionado(i.id)}
                            style={{ cursor: "pointer", background: ativa ? "rgba(80,154,209,0.12)" : undefined,
                                     color: i.comercializado ? undefined : cores.cinza }}>
                          <td style={s.td}>
                            <span style={{ fontWeight: 600, textDecoration: i.comercializado ? "none" : "line-through" }}>{i.nome}</span>{" "}
                            <span style={pilula(i.doIfood ? cores.laranja : cores.cinza)}>{i.doIfood ? "iFood" : "manual"}</span>
                            <OndeVende item={i} total={unidadesLoja.length} />
                          </td>
                          {!multi && (
                            <td style={{ ...s.td, textAlign: "right", whiteSpace: "nowrap" }}>
                              {i.unidades?.length === 1
                                ? <CelulaUnidade up={{ ...i.unidades[0], cmvPercentual: null, lucroPercentual: null }} mostrarLucro={false} ocupado={ocupado}
                                                 onAtualizar={() => atualizarPrecos([i.id], i.unidades[0].merchantId)} />
                                : (i.precoIfood != null ? reais(i.precoIfood) : <span style={s.suave}>—</span>)}
                            </td>
                          )}
                          <td style={{ ...s.td, textAlign: "right" }}>
                            {i.comercializado ? <CampoCmv key={`${i.id}-${i.cmv}`} item={i} ocupado={ocupado} onSalvar={salvarCmv} /> : (i.cmv != null ? reais(i.cmv) : "—")}
                          </td>
                          {!multi && (
                            <td style={{ ...s.td, textAlign: "right", fontWeight: num(i.cmvPercentual) >= 40 ? 700 : 400,
                                         color: num(i.cmvPercentual) >= 40 ? cores.vermelho : undefined }}>{pct(i.cmvPercentual)}</td>
                          )}
                          {!multi && dados.percentuaisDefinidos && (
                            <td style={{ ...s.td, textAlign: "right", color: num(i.lucroPercentual) < 0 ? cores.vermelho : undefined }}>{pct(i.lucroPercentual)}</td>
                          )}
                          {colunasUnidade && i.unidades.map((up) => (
                            <td key={up.merchantId} style={{ ...s.td, textAlign: "right" }}>
                              <CelulaUnidade up={up} mostrarLucro={dados.percentuaisDefinidos} ocupado={ocupado}
                                             onAtualizar={() => atualizarPrecos([i.id], up.merchantId)} />
                            </td>
                          ))}
                          {multi && !colunasUnidade && (
                            <td style={{ ...s.td, textAlign: "right" }}>
                              <div style={{ display: "flex", flexDirection: "column", alignItems: "flex-end", gap: 2 }}>
                                <span style={{ fontWeight: 600 }}>{i.precoIfood != null ? reais(i.precoIfood) : <span style={s.suave}>—</span>}</span>
                                {precosRede.length > 1 && Math.min(...precosRede) !== Math.max(...precosRede) && (
                                  <span style={{ ...s.suave, fontSize: 12, whiteSpace: "nowrap" }}>
                                    {reais(Math.min(...precosRede))} a {reais(Math.max(...precosRede))}
                                  </span>
                                )}
                                {alertasItem > 0 && (
                                  <span style={{ fontSize: 12, fontWeight: 700, color: cores.vermelho, whiteSpace: "nowrap" }}>
                                    preço novo em {alertasItem} {alertasItem === 1 ? "unidade" : "unidades"}
                                  </span>
                                )}
                                <button type="button" onClick={(e) => { e.stopPropagation(); setAbertos((a) => ({ ...a, [i.id]: !a[i.id] })); }}
                                        style={{ background: "none", border: "none", padding: 0, cursor: "pointer", color: cores.destaque, fontWeight: 600, fontSize: 12.5 }}>
                                  {abertos[i.id] ? "fechar" : "ver unidades"}
                                </button>
                              </div>
                            </td>
                          )}
                          <td style={{ ...s.td, textAlign: "right", whiteSpace: "nowrap" }}>{i.cmv != null ? data(i.cmvAtualizadoEm) : "—"}</td>
                          <td style={{ ...s.td, textAlign: "center" }}>
                            <input type="checkbox" checked={i.comercializado} disabled={ocupado}
                                   aria-label={`${i.nome} à venda`}
                                   onClick={(e) => e.stopPropagation()}
                                   onChange={(e) => marcarVendendo(i, e.target.checked)} />
                          </td>
                        </tr>
                      );
                      if (!(multi && !colunasUnidade && abertos[i.id])) return linha;
                      return [
                        linha,
                        <tr key={`${i.id}-unidades`} style={{ background: "rgba(80,154,209,0.05)" }}>
                          <td colSpan={9} style={{ ...s.td, paddingTop: 12, paddingBottom: 14 }}>
                            <div style={{ display: "grid", gap: 10, gridTemplateColumns: "repeat(auto-fill, minmax(170px, 1fr))" }}>
                              {i.unidades.map((up) => (
                                <div key={up.merchantId} style={{ border: `1px solid ${cores.borda}`, borderRadius: 10, padding: "8px 10px", background: cores.card }}>
                                  <div style={{ fontSize: 12.5, fontWeight: 700, marginBottom: 4 }}>
                                    {up.apelido}{up.principal && <span style={{ ...pilula(cores.azul), marginLeft: 6 }}>principal</span>}
                                  </div>
                                  <CelulaUnidade up={up} compacta mostrarLucro={dados.percentuaisDefinidos} ocupado={ocupado}
                                                 onAtualizar={() => atualizarPrecos([i.id], up.merchantId)} />
                                </div>
                              ))}
                            </div>
                          </td>
                        </tr>,
                      ];
                    })}
                    {itens.length === 0 && (
                      <tr><td colSpan={9} style={{ ...s.td, ...s.vazio }}>Nenhum item neste filtro.</td></tr>
                    )}
                  </tbody>
                </table>
              </div>
              <div style={{ ...s.suave, padding: "12px 18px", fontSize: 12.5, borderTop: `1px solid ${cores.borda}` }}>
                O CMV salva ao sair do campo (ou Enter). Desmarcar “Vendendo” = não será mais comercializado: o item sai da lista, o histórico fica.
              </div>
            </div>
            <aside style={{ ...s.card, padding: "16px 18px", minWidth: 0 }}>
              <Historico item={itemSel} mudancas={historico} />
            </aside>
          </div>
        </>
      )}
    </div>
  );
}
