import { useCallback, useEffect, useMemo, useState } from "react";
import { superApi } from "../../services/api";
import { botao, caixa, campo, cor, dataCurta, inteiro, percentual } from "./fmt";

// Selo Super do iFood: o selo é o nível 5; o status muda todo dia 10, olhando os últimos 3 meses.
// Como a página do Super do Portal: 3 indicadores (avaliações, cancelamentos, pedidos com chamados); o nível é o pior dos 3.

const FAROIS = {
  VERDE: { cor: "#2E8B57", rotulo: "Dentro da meta", curto: "OK" },
  AMARELO: { cor: "#D69A0B", rotulo: "Perto do limite", curto: "Atenção" },
  VERMELHO: { cor: "#C9531E", rotulo: "Fora da meta", curto: "Fora" },
  SEM_DADO: { cor: "#9C8F85", rotulo: "Sem dado", curto: "Sem dado" },
};

const NIVEL_SUPER = 5;

function valorCriterio(c) {
  if (c.valor == null) return "—";
  if (c.unidade === "pct") return percentual(c.valor, 2);
  if (c.unidade === "nota") return Number(c.valor).toLocaleString("pt-BR", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return inteiro(c.valor);
}

function metaCriterio(c) {
  const v = c.unidade === "pct" ? percentual(c.meta, c.meta < 0.02 ? 0 : 1)
    : c.unidade === "nota" ? Number(c.meta).toLocaleString("pt-BR", { minimumFractionDigits: 1 }) : inteiro(c.meta);
  return c.regra === "MAX" ? `máx. ${v}` : `mín. ${v}`;
}

export function Farol({ farol, comTexto = false, tamanho = 10 }) {
  const f = FAROIS[farol] || FAROIS.SEM_DADO;
  return (
    <span title={f.rotulo} style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
      <span aria-hidden="true" style={{ width: tamanho, height: tamanho, borderRadius: 999, background: f.cor, display: "inline-block",
                                         flex: "none", boxShadow: farol === "SEM_DADO" ? "none" : `0 0 0 3px ${f.cor}26` }} />
      {comTexto ? <span style={{ fontSize: 12, color: cor.textoSuave }}>{f.curto}</span>
        : <span style={{ position: "absolute", width: 1, height: 1, overflow: "hidden", clip: "rect(0 0 0 0)" }}>{f.rotulo}</span>}
    </span>
  );
}

export function Nivel({ nivel, pequeno = false }) {
  const tam = pequeno ? 8 : 12;
  return (
    <span style={{ display: "inline-flex", alignItems: "center", gap: pequeno ? 6 : 10 }}>
      <span aria-hidden="true" style={{ display: "inline-flex", gap: 3 }}>
        {[1, 2, 3, 4, 5].map((n) => (
          <span key={n} style={{ width: tam * (pequeno ? 1.6 : 2), height: tam, borderRadius: 3,
                                 background: nivel != null && n <= nivel ? (nivel === NIVEL_SUPER ? "#EA1D2C" : cor.marca) : cor.grade }} />
        ))}
      </span>
      <span style={{ fontWeight: 700, fontSize: pequeno ? 13 : 15, whiteSpace: "nowrap" }}>
        {nivel == null ? "—" : nivel === NIVEL_SUPER ? "★ Super" : `Nível ${nivel}`}
      </span>
    </span>
  );
}

function resumoSituacao(criterios) {
  const fora = criterios.filter((c) => c.farol === "VERMELHO").map((c) => c.nome.toLowerCase());
  const perto = criterios.filter((c) => c.farol === "AMARELO").map((c) => c.nome.toLowerCase());
  if (fora.length) return { farol: "VERMELHO", texto: `Fora da meta em: ${fora.join(", ")}.` };
  if (perto.length) return { farol: "AMARELO", texto: `Dentro da meta, mas perto do limite em: ${perto.join(", ")}.` };
  if (criterios.some((c) => c.farol === "VERDE")) return { farol: "VERDE", texto: "Todos os critérios com dado estão dentro da meta." };
  return { farol: "SEM_DADO", texto: "Ainda sem dados para os critérios." };
}

function quando(dias) {
  if (dias === 0) return "hoje";
  if (dias === 1) return "amanhã";
  return `em ${dias} dias`;
}

/** Cartão do boletim: nível registrado, previsão do próximo e os 3 indicadores do Super. */
export function SuperLoja({ chave }) {
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  const [verPedidos, setVerPedidos] = useState(false);
  useEffect(() => {
    let vivo = true;
    superApi.loja(chave)
      .then((d) => vivo && setDados(d))
      .catch((e) => vivo && setErro(e.message || "Não foi possível carregar o Super."));
    return () => { vivo = false; };
  }, [chave]);

  if (erro) return <div style={{ ...caixa, color: cor.ruim, fontSize: 13 }}>{erro}</div>;
  if (!dados) return <div style={{ ...caixa, color: cor.textoSuave, fontSize: 13 }}>Carregando o Super…</div>;
  const sit = resumoSituacao(dados.criterios);
  const requisitos = dados.criterios.filter((c) => c.regra === "REQ");
  const indicadores = dados.criterios.filter((c) => c.regra !== "REQ");
  const pedidos = dados.pedidos || [];
  const nCanc = pedidos.filter((p) => p.cancelamento).length;
  return (
    <div style={{ ...caixa, minWidth: 0, display: "grid", gap: 14 }}>
      <div style={{ display: "flex", alignItems: "baseline", gap: "4px 10px", flexWrap: "wrap" }}>
        <span style={{ fontWeight: 700 }}>Selo Super (iFood)</span>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>o selo vem no nível 5; o iFood avalia todo dia 10</span>
      </div>

      <div style={{ display: "flex", gap: "12px 28px", flexWrap: "wrap", alignItems: "center" }}>
        <div style={{ display: "grid", gap: 4 }}>
          <span style={rotuloTopo}>Nível no Portal</span>
          <Nivel nivel={dados.nivel} />
          <span style={{ fontSize: 12, color: cor.textoSuave }}>
            {dados.nivel == null ? "ainda não registrado pela equipe"
              : dados.nivelEmDia ? `avaliação de ${dataCurta(dados.competenciaNivel)}`
                : `de ${dataCurta(dados.competenciaNivel)}; falta registrar o da última avaliação`}
          </span>
        </div>
        <div style={{ display: "grid", gap: 4 }}>
          <span style={rotuloTopo}>Previsão hoje</span>
          {dados.elegivel ? <Nivel nivel={dados.nivelPrevisto} />
            : <span style={{ fontWeight: 700, fontSize: 15 }}>Fora do programa</span>}
          <span style={{ fontSize: 12, color: cor.textoSuave }}>
            {dados.elegivel ? "se os números continuarem assim" : "precisa de 180 pedidos e 40 avaliações nos 3 meses"}
          </span>
        </div>
        <div style={{ display: "grid", gap: 4 }}>
          <span style={rotuloTopo}>Próxima avaliação</span>
          <span style={{ fontWeight: 700, fontSize: 15 }}>{dataCurta(dados.proximaAtualizacao)} <span style={{ fontWeight: 400, color: cor.textoSuave, fontSize: 13 }}>({quando(dados.diasParaAtualizacao)})</span></span>
          <span style={{ fontSize: 12, color: cor.textoSuave }}>conta os 3 últimos meses fechados</span>
        </div>
        <div style={{ display: "flex", gap: 8, alignItems: "flex-start", flex: "1 1 260px", background: cor.campo, borderRadius: 8, padding: "8px 10px", fontSize: 13 }}>
          <span style={{ paddingTop: 3 }}><Farol farol={sit.farol} /></span>
          <span>{sit.texto}</span>
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(200px, 100%), 1fr))", gap: 10 }}>
        {indicadores.map((c) => {
          const f = FAROIS[c.farol] || FAROIS.SEM_DADO;
          return (
            <div key={c.id} style={{ border: `1px solid ${c.farol === "VERMELHO" ? f.cor : cor.borda}`, borderRadius: 10, padding: "10px 12px",
                                     display: "grid", gap: 4, alignContent: "start" }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "center" }}>
                <span style={{ fontSize: 12, color: cor.textoSuave }}>{c.nome}</span>
                <Farol farol={c.farol} comTexto />
              </div>
              <div style={{ display: "flex", alignItems: "baseline", gap: 8, flexWrap: "wrap" }}>
                <span style={{ fontSize: 20, fontWeight: 700 }}>{c.id === "chamados" && c.valor != null ? "até " : ""}{valorCriterio(c)}</span>
                {c.nivel != null && <span style={{ fontSize: 12, color: cor.textoSuave }}>{c.nivel === NIVEL_SUPER ? "nível Super" : `nível ${c.nivel}`}</span>}
              </div>
              <div style={{ fontSize: 12, color: cor.textoSuave }}>Super: {metaCriterio(c)}</div>
              {c.detalhe && <div style={{ fontSize: 11, color: cor.textoSuave, lineHeight: 1.35 }}>{c.detalhe}</div>}
            </div>
          );
        })}
      </div>

      <div style={{ display: "flex", gap: "6px 18px", flexWrap: "wrap", fontSize: 12, color: cor.textoSuave }}>
        <span>Para entrar no programa:</span>
        {requisitos.map((c) => (
          <span key={c.id} style={{ display: "inline-flex", alignItems: "center", gap: 6 }} title={c.detalhe || ""}>
            <Farol farol={c.farol} tamanho={8} /> {c.nome}: <b style={{ color: cor.texto }}>{valorCriterio(c)}</b> ({metaCriterio(c)})
          </span>
        ))}
      </div>

      {pedidos.length > 0 && (
        <div style={{ display: "grid", gap: 8 }}>
          <button type="button" onClick={(e) => { e.preventDefault(); e.stopPropagation(); setVerPedidos((v) => !v); }}
                  style={{ justifySelf: "start", background: "none", border: "none", padding: 0, cursor: "pointer", color: cor.destaque, fontSize: 13, fontWeight: 600 }}>
            {verPedidos ? "esconder pedidos ▴" : `ver os pedidos que contam (${nCanc} cancelamento${nCanc === 1 ? "" : "s"}, até ${pedidos.filter((p) => p.chamado).length} chamado${pedidos.filter((p) => p.chamado).length === 1 ? "" : "s"}) ▾`}
          </button>
          {verPedidos && (
            <div style={{ overflowX: "auto" }}>
              <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12, minWidth: 560 }}>
                <thead>
                  <tr style={{ color: cor.textoSuave, textAlign: "left" }}>
                    <th style={thP}>Pedido</th><th style={thP}>Data</th><th style={thP}>Conta como</th>
                    <th style={thP}>Motivo</th><th style={thP}>Quando</th><th style={{ ...thP, textAlign: "right" }}>Reembolso</th>
                  </tr>
                </thead>
                <tbody>
                  {pedidos.map((p, i) => (
                    <tr key={`${p.pedido}-${i}`} style={{ borderTop: `1px solid ${cor.borda}` }}>
                      <td style={tdP}><b>{p.pedido}</b></td>
                      <td style={tdP}>{p.hora ? new Date(p.hora).toLocaleDateString("pt-BR", { day: "2-digit", month: "2-digit", timeZone: "America/Sao_Paulo" }) : "—"}</td>
                      <td style={tdP}>{[p.cancelamento && "cancelamento", p.chamado && "chamado"].filter(Boolean).join(" + ")}</td>
                      <td style={tdP}>{p.motivo}</td>
                      <td style={tdP}>{p.quando}</td>
                      <td style={{ ...tdP, textAlign: "right", whiteSpace: "nowrap" }}>{p.valor != null ? Number(p.valor).toLocaleString("pt-BR", { style: "currency", currency: "BRL" }) : "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      <div style={{ fontSize: 12, color: cor.textoSuave }}>
        Período: {dataCurta(dados.janelaInicio)} a {dataCurta(dados.janelaFim)}, sobre todos os pedidos (concluídos e cancelados), como a página do Super mostra.
        {" "}Cancelamentos e chamados lidos dos pedidos pela API de vendas do iFood; chamados são um teto (o Portal costuma mostrar menos).
        {dados.classificando > 0 && ` Ainda classificando ${inteiro(dados.classificando)} pedidos; recarregue em alguns minutos.`}
        {" "}O nível oficial é o do Portal do Parceiro.
      </div>
    </div>
  );
}

const rotuloTopo = { fontSize: 11, letterSpacing: ".05em", textTransform: "uppercase", color: cor.textoSuave };
const thP = { padding: "6px 8px", fontWeight: 600, whiteSpace: "nowrap" };
const tdP = { padding: "6px 8px", verticalAlign: "top" };

const ORDEM_FAROL = { VERMELHO: 0, AMARELO: 1, VERDE: 2, SEM_DADO: 3 };
const COLUNAS = [
  { id: "pedidos", rotulo: "Pedidos" },
  { id: "avaliacoes", rotulo: "Avaliações" },
  { id: "nota", rotulo: "Nota" },
  { id: "cancelamento", rotulo: "Cancelam." },
  { id: "chamados", rotulo: "Chamados (teto)" },
];

/** Aba da equipe: todas as lojas iFood, com o nível do dia 10 para registrar e os faróis de cada critério. */
export function AbaSuper({ onAbrirLoja, mobile }) {
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  const [busca, setBusca] = useState("");
  const [filtro, setFiltro] = useState("TODAS");
  const [salvando, setSalvando] = useState({});
  const [aviso, setAviso] = useState("");

  const carregar = useCallback(() => {
    setErro("");
    return superApi.carteira().then(setDados).catch((e) => setErro(e.message || "Não foi possível carregar."));
  }, []);
  useEffect(() => { carregar(); }, [carregar]);

  const lojas = useMemo(() => {
    if (!dados) return [];
    const b = busca.trim().toLowerCase();
    return dados.lojas
      .filter((l) => !b || l.nome.toLowerCase().includes(b))
      .filter((l) => filtro === "TODAS" || (filtro === "SEM_NIVEL" ? !l.nivelEmDia : l.situacao === filtro))
      .sort((a, b2) => (ORDEM_FAROL[a.situacao] - ORDEM_FAROL[b2.situacao]) || a.nome.localeCompare(b2.nome, "pt-BR"));
  }, [dados, busca, filtro]);

  async function salvarNivel(loja, valor) {
    const nivel = valor === "" ? null : Number(valor);
    setSalvando((s) => ({ ...s, [loja.chave]: true }));
    try {
      await superApi.salvarNivel({ chave: loja.chave, competencia: dados.competenciaVigente, nivel });
      setDados((d) => ({
        ...d,
        lojas: d.lojas.map((l) => (l.chave === loja.chave
          ? { ...l, nivel, competenciaNivel: nivel == null ? null : d.competenciaVigente, nivelEmDia: nivel != null } : l)),
      }));
    } catch (e) {
      setErro(e.message || "Não foi possível salvar o nível.");
    } finally {
      setSalvando((s) => ({ ...s, [loja.chave]: false }));
    }
  }

  async function lerAvaliacoes() {
    setAviso("");
    try {
      const r = await superApi.coletarAvaliacoes();
      setAviso(!r.configurado ? "O app de avaliações ainda não está configurado no servidor."
        : r.iniciada ? "Lendo as avaliações de todas as lojas. Leva alguns minutos; depois é só recarregar a aba." : "A leitura já está rodando.");
    } catch (e) {
      setErro(e.message || "Não foi possível iniciar a leitura.");
    }
  }

  if (erro && !dados) return <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>;
  if (!dados) return <div style={{ color: cor.textoSuave, fontSize: 13 }}>Carregando…</div>;

  const total = dados.lojas.length;
  const supers = dados.lojas.filter((l) => l.nivelEmDia && l.nivel === NIVEL_SUPER).length;
  const registradas = dados.lojas.filter((l) => l.nivelEmDia).length;
  const porSit = (s) => dados.lojas.filter((l) => l.situacao === s).length;
  const av = dados.avaliacoes || {};
  const semAcesso = (av.SEM_ACESSO || 0) + (av.ERRO || 0);

  return (
    <div style={{ display: "grid", gap: 14 }}>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(170px, 100%), 1fr))", gap: 10 }}>
        <Resumo titulo="Lojas Super" valor={`${supers} de ${total}`} nota={`nível 5 na atualização de ${dataCurta(dados.competenciaVigente)}`} />
        <Resumo titulo="Níveis registrados" valor={`${registradas} de ${total}`} nota={`atualização de ${dataCurta(dados.competenciaVigente)}`} />
        <Resumo titulo="Próxima atualização" valor={dataCurta(dados.proximaAtualizacao)} nota={quando(dados.diasParaAtualizacao)} />
        <Resumo titulo="Fora da meta hoje" valor={inteiro(porSit("VERMELHO"))} nota={`${inteiro(porSit("AMARELO"))} perto do limite`} />
      </div>

      {semAcesso > 0 && (
        <div style={{ fontSize: 13, background: cor.campo, borderRadius: 8, padding: "8px 12px" }}>
          Avaliações: {av.OK || 0} lojas lidas, {semAcesso} sem acesso. Sem acesso quer dizer que a loja ainda não autorizou o
          app de avaliações (RIZQ Avaliações) no iFood, ou que o app ainda está em homologação.
        </div>
      )}

      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <input value={busca} onChange={(e) => setBusca(e.target.value)} placeholder="Buscar loja" style={{ ...campo, flex: "1 1 200px" }} />
        <select value={filtro} onChange={(e) => setFiltro(e.target.value)} style={campo}>
          <option value="TODAS">Todas as lojas</option>
          <option value="VERMELHO">Fora da meta</option>
          <option value="AMARELO">Perto do limite</option>
          <option value="VERDE">Dentro da meta</option>
          <option value="SEM_NIVEL">Sem nível registrado</option>
        </select>
        <button type="button" onClick={lerAvaliacoes} style={{ ...botao, background: cor.campo, color: cor.texto, border: `1px solid ${cor.bordaCampo}` }}>
          Ler avaliações agora
        </button>
      </div>
      {aviso && <div style={{ fontSize: 13, color: cor.textoSuave }}>{aviso}</div>}
      {erro && <div style={{ fontSize: 13, color: cor.ruim }}>{erro}</div>}

      <div style={{ ...caixa, padding: 0, overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, minWidth: mobile ? 880 : undefined }}>
          <thead>
            <tr style={{ color: cor.textoSuave, fontSize: 12, textAlign: "left" }}>
              <th style={th}>Loja</th>
              <th style={th}>Nível em {dataCurta(dados.competenciaVigente)}</th>
              {COLUNAS.map((c) => <th key={c.id} style={{ ...th, textAlign: "right" }}>{c.rotulo}</th>)}
              <th style={th}>Previsão</th>
              <th style={th}>Situação</th>
            </tr>
          </thead>
          <tbody>
            {lojas.map((l) => {
              const porId = Object.fromEntries(l.criterios.map((c) => [c.id, c]));
              return (
                <tr key={l.chave} style={{ borderTop: `1px solid ${cor.borda}` }}>
                  <td style={td}>
                    <button type="button" onClick={() => onAbrirLoja?.(l.chave)}
                            style={{ background: "none", border: "none", padding: 0, color: cor.texto, cursor: "pointer", font: "inherit", textAlign: "left", fontWeight: 600 }}>
                      {l.nome}
                    </button>
                  </td>
                  <td style={td}>
                    <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                      <select aria-label={`Nível de ${l.nome}`} value={l.nivelEmDia && l.nivel != null ? String(l.nivel) : ""}
                              disabled={salvando[l.chave]} onChange={(e) => salvarNivel(l, e.target.value)}
                              style={{ ...campo, padding: "4px 6px", fontWeight: l.nivelEmDia && l.nivel === NIVEL_SUPER ? 700 : 400 }}>
                        <option value="">—</option>
                        {[1, 2, 3, 4, 5].map((n) => <option key={n} value={n}>{n === NIVEL_SUPER ? "5 ★ Super" : n}</option>)}
                      </select>
                      {!l.nivelEmDia && l.nivel != null && (
                        <span style={{ fontSize: 11, color: cor.textoSuave }}>era {l.nivel} em {dataCurta(l.competenciaNivel)}</span>
                      )}
                    </div>
                  </td>
                  {COLUNAS.map((c) => {
                    const cr = porId[c.id];
                    return (
                      <td key={c.id} style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }} title={cr?.detalhe || ""}>
                        <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
                          {cr ? valorCriterio(cr) : "—"} <Farol farol={cr?.farol} tamanho={8} />
                        </span>
                      </td>
                    );
                  })}
                  <td style={{ ...td, whiteSpace: "nowrap" }}>{l.elegivel ? <Nivel nivel={l.nivelPrevisto} pequeno /> : <span style={{ fontSize: 12, color: cor.textoSuave }}>fora do programa</span>}</td>
                  <td style={td}><Farol farol={l.situacao} comTexto /></td>
                </tr>
              );
            })}
            {!lojas.length && (
              <tr><td colSpan={4 + COLUNAS.length} style={{ ...td, color: cor.textoSuave }}>Nenhuma loja neste filtro.</td></tr>
            )}
          </tbody>
        </table>
      </div>
      <div style={{ fontSize: 12, color: cor.textoSuave }}>
        Período de {dataCurta(dados.janelaInicio)} a {dataCurta(dados.janelaFim)}, como a página do Super mostra. Para entrar no programa:
        180 pedidos e 40 avaliações. Super (nível 5): nota a partir de 4,7, até 1% de cancelamentos e até 2,5% de pedidos com chamados;
        o nível é o pior dos 3. Chamados aqui são um teto. Registre o nível de cada loja depois do dia 10, conferindo no Portal do Parceiro.
      </div>
    </div>
  );
}

function Resumo({ titulo, valor, nota }) {
  return (
    <div style={{ ...caixa, padding: "12px 14px" }}>
      <div style={{ fontSize: 11, letterSpacing: ".05em", textTransform: "uppercase", color: cor.textoSuave }}>{titulo}</div>
      <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{valor}</div>
      {nota && <div style={{ fontSize: 12, color: cor.textoSuave }}>{nota}</div>}
    </div>
  );
}

const th = { padding: "10px 12px", fontWeight: 600, whiteSpace: "nowrap" };
const td = { padding: "8px 12px", verticalAlign: "middle" };
