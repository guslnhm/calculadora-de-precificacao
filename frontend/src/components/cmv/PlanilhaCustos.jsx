import { useMemo, useState } from "react";
import { cmvApi } from "../../services/api";
import { cores, pilula, s } from "../monitor/ui";
import { reais } from "../cardapio/Controles";

// Planilha de custos: cada linha vem com o item da loja mais parecido. O usuário confirma, troca ou rejeita;
// linha sem par pode virar item novo ou ser ignorada. Nada é gravado até "Salvar".

const FILTROS = [
  { id: "REVISAR", rotulo: "Para revisar" },
  { id: "PRONTAS", rotulo: "Confirmadas" },
  { id: "TODAS", rotulo: "Todas" },
];

function variacao(novo, atual) {
  if (atual == null || Number(atual) === 0) return null;
  return ((Number(novo) - Number(atual)) / Number(atual)) * 100;
}

function inicial(l) {
  // IGUAL: já confirmada; PARECIDO: sugestão esperando ok; SEM: ignorar até decidir
  if (l.situacao === "IGUAL") return { acao: "ITEM", itemId: l.itemId, ok: true };
  if (l.situacao === "PARECIDO") return { acao: "ITEM", itemId: l.itemId, ok: false };
  return { acao: "IGNORAR", itemId: null, ok: false };
}

export default function PlanilhaCustos({ lojaId, nomeLoja, onSalvo, onFechar }) {
  const [previa, setPrevia] = useState(null);
  const [nomeArquivo, setNomeArquivo] = useState("");
  const [decisoes, setDecisoes] = useState({});
  const [filtro, setFiltro] = useState("REVISAR");
  const [erro, setErro] = useState("");
  const [ocupado, setOcupado] = useState(false);

  async function ler(arquivo) {
    if (!arquivo) return;
    setOcupado(true);
    setErro("");
    try {
      const p = await cmvApi.lerPlanilha(lojaId, arquivo);
      setPrevia(p);
      setNomeArquivo(arquivo.name);
      const d = {};
      p.linhas.forEach((l) => { d[l.linha] = inicial(l); });
      setDecisoes(d);
      setFiltro(p.linhas.some((l) => l.situacao !== "IGUAL") ? "REVISAR" : "TODAS");
    } catch (e) {
      setErro(e.message);
    } finally {
      setOcupado(false);
    }
  }

  const itensPorId = useMemo(() => {
    const m = {};
    (previa?.itens || []).forEach((i) => { m[i.id] = i; });
    return m;
  }, [previa]);

  function mudar(linha, mudanca) {
    setDecisoes((d) => ({ ...d, [linha]: { ...d[linha], ...mudanca } }));
  }

  const linhas = previa?.linhas || [];
  const pronta = (l) => {
    const d = decisoes[l.linha];
    return d && ((d.acao === "ITEM" && d.ok && d.itemId) || d.acao === "CRIAR");
  };
  const resolvida = (l) => {
    const d = decisoes[l.linha];
    return pronta(l) || (d && d.acao === "IGNORAR" && d.ok);
  };
  const visiveis = linhas.filter((l) => (filtro === "REVISAR" ? !resolvida(l) : filtro === "PRONTAS" ? pronta(l) : true));
  const prontas = linhas.filter(pronta);
  const sobe = prontas.filter((l) => {
    const d = decisoes[l.linha];
    const atual = d.acao === "ITEM" ? itensPorId[d.itemId]?.cmv : null;
    return atual != null && Number(l.cmv) > Number(atual);
  }).length;
  const desce = prontas.filter((l) => {
    const d = decisoes[l.linha];
    const atual = d.acao === "ITEM" ? itensPorId[d.itemId]?.cmv : null;
    return atual != null && Number(l.cmv) < Number(atual);
  }).length;

  async function salvar() {
    setOcupado(true);
    setErro("");
    try {
      const envio = prontas.map((l) => {
        const d = decisoes[l.linha];
        return { nome: l.nome, cmv: l.cmv, itemId: d.acao === "ITEM" ? d.itemId : null, criar: d.acao === "CRIAR" };
      });
      const r = await cmvApi.salvarPlanilha(lojaId, envio);
      onSalvo(r);
    } catch (e) {
      setErro(e.message);
      setOcupado(false);
    }
  }

  return (
    <div style={{ ...s.card, display: "grid", gap: 14 }}>
      <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", gap: 12, alignItems: "flex-start" }}>
        <div>
          <h3 style={{ ...s.cardTitulo, margin: 0 }}>Planilha de custos{nomeArquivo ? ` · ${nomeArquivo}` : ""}</h3>
          <p style={{ ...s.suave, margin: "4px 0 0", maxWidth: 760 }}>
            Coluna A = nome do item, B = CMV. Para cada linha procuramos o item da loja com o nome mais parecido: confirme,
            troque ou rejeite. Nada é gravado até você salvar, e as associações confirmadas ficam guardadas para a próxima planilha.
          </p>
        </div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
          <button type="button" style={s.botaoSec} onClick={() => cmvApi.baixarModelo(lojaId, `custos-${nomeLoja || lojaId}.xlsx`).catch((e) => setErro(e.message))}>
            Baixar planilha com os itens
          </button>
          <button type="button" style={s.botaoSec} onClick={onFechar}>Fechar</button>
        </div>
      </div>

      {erro && <div style={s.erro}>{erro}</div>}

      {!previa && (
        <label style={{ ...s.label, maxWidth: 420 }}>Escolha a planilha (.xlsx)
          <input type="file" accept=".xlsx" disabled={ocupado} onChange={(e) => ler(e.target.files?.[0])} style={s.input} />
        </label>
      )}
      {ocupado && !previa && <div style={s.suave}>Lendo a planilha…</div>}

      {previa && (
        <>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <span style={pilula(cores.cinza)}>{previa.resumo.linhas} linhas</span>
            <span style={pilula(cores.verde)}>{previa.resumo.iguais} com nome igual</span>
            <span style={pilula(cores.amarelo)}>{previa.resumo.parecidas} parecidas</span>
            <span style={pilula(cores.azul)}>{previa.resumo.semPar} sem par</span>
            {previa.ignoradas > 0 && <span style={pilula(cores.cinza)}>{previa.ignoradas} sem CMV (ignoradas)</span>}
          </div>

          <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", gap: 8, alignItems: "center" }}>
            <div style={s.abas}>
              {FILTROS.map((f) => (
                <button key={f.id} type="button" style={filtro === f.id ? s.abaAtiva : s.aba} onClick={() => setFiltro(f.id)}>
                  {f.rotulo} · {f.id === "REVISAR" ? linhas.filter((l) => !resolvida(l)).length : f.id === "PRONTAS" ? prontas.length : linhas.length}
                </button>
              ))}
            </div>
            <button type="button" style={s.botaoSec}
                    onClick={() => linhas.forEach((l) => {
                      if (l.situacao === "PARECIDO" && Number(l.nota) >= 0.85 && !decisoes[l.linha]?.ok) mudar(l.linha, { ok: true });
                    })}>
              Confirmar todas acima de 85%
            </button>
          </div>

          <div style={s.tabelaWrap}>
            <table style={s.tabela}>
              <thead>
                <tr>
                  <th style={s.th}>Na planilha</th>
                  <th style={s.th}>CMV novo</th>
                  <th style={s.th}>Item da loja</th>
                  <th style={s.th}>Semelhança</th>
                  <th style={{ ...s.th, textAlign: "right" }}>Decisão</th>
                </tr>
              </thead>
              <tbody>
                {visiveis.map((l) => {
                  const d = decisoes[l.linha] || {};
                  const item = d.itemId ? itensPorId[d.itemId] : null;
                  const v = d.acao === "ITEM" && item ? variacao(l.cmv, item.cmv) : null;
                  return (
                    <tr key={l.linha} style={{ background: !resolvida(l) ? "rgba(244,184,63,0.10)" : undefined }}>
                      <td style={s.td}><b>{l.nome}</b><div style={{ ...s.suave, fontSize: 12 }}>linha {l.linha}</div></td>
                      <td style={{ ...s.td, whiteSpace: "nowrap" }}>
                        {reais(l.cmv)}
                        {d.acao === "ITEM" && item && (
                          <div style={{ fontSize: 12, color: v > 0 ? cores.vermelho : v < 0 ? cores.verde : undefined, ...(v == null || v === 0 ? s.suave : {}) }}>
                            {item.cmv == null ? "item sem CMV hoje" : v === 0 ? "igual ao atual" : `era ${reais(item.cmv)} (${v > 0 ? "▲" : "▼"} ${Math.abs(v).toFixed(1).replace(".", ",")}%)`}
                          </div>
                        )}
                      </td>
                      <td style={s.td}>
                        {d.acao === "CRIAR" ? <span style={pilula(cores.azul)}>item novo</span>
                          : d.acao === "IGNORAR" ? <span style={s.suave}>{l.situacao === "SEM" ? "nenhum item parecido" : "rejeitada"}</span>
                          : (
                            <select style={{ ...s.input, maxWidth: 280 }} value={d.itemId || ""} aria-label={`Item da loja para ${l.nome}`}
                                    onChange={(e) => mudar(l.linha, { itemId: e.target.value ? Number(e.target.value) : null, ok: !!e.target.value })}>
                              <option value="">Escolha o item…</option>
                              {previa.itens.map((i) => <option key={i.id} value={i.id}>{i.nome}</option>)}
                            </select>
                          )}
                      </td>
                      <td style={s.td}>
                        {l.origem === "CODIGO" ? <span style={pilula(cores.verde)}>código</span>
                          : l.origem === "MEMORIA" ? <span style={pilula(cores.verde)}>já associado antes</span>
                          : l.situacao === "SEM" ? <span style={s.suave}>—</span>
                          : <span style={pilula(l.situacao === "IGUAL" ? cores.verde : cores.amarelo)}>{l.situacao === "IGUAL" ? "nome igual" : `${Math.round(Number(l.nota) * 100)}%`}</span>}
                      </td>
                      <td style={{ ...s.td, textAlign: "right" }}>
                        <div style={{ display: "inline-flex", gap: 6, flexWrap: "wrap", justifyContent: "flex-end" }}>
                          {d.acao === "ITEM" && !d.ok && (
                            <button type="button" style={{ ...s.botao, background: cores.verde }} disabled={!d.itemId} onClick={() => mudar(l.linha, { ok: true })}>Confirmar</button>
                          )}
                          {d.acao === "ITEM" && d.ok && <span style={{ fontWeight: 700, color: cores.verde, alignSelf: "center" }}>Confirmada</span>}
                          {d.acao !== "ITEM" && (
                            <button type="button" style={s.botaoSec} onClick={() => mudar(l.linha, { acao: "ITEM", itemId: l.itemId, ok: false })}>Escolher item</button>
                          )}
                          {d.acao !== "CRIAR" && (
                            <button type="button" style={s.botaoSec} onClick={() => mudar(l.linha, { acao: "CRIAR", ok: true })}>Criar item novo</button>
                          )}
                          {!(d.acao === "IGNORAR" && d.ok) && (
                            <button type="button" style={s.botaoSec} onClick={() => mudar(l.linha, { acao: "IGNORAR", ok: true })}>
                              {d.acao === "ITEM" ? "Rejeitar" : "Ignorar linha"}
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
                {visiveis.length === 0 && (
                  <tr><td colSpan={5} style={{ ...s.td, ...s.vazio }}>{filtro === "REVISAR" ? "Nada para revisar." : "Nenhuma linha."}</td></tr>
                )}
              </tbody>
            </table>
          </div>

          <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
            <span style={s.suave}>
              <b>{prontas.length} de {linhas.length}</b> prontas · {linhas.filter((l) => !resolvida(l)).length} para revisar
              {sobe + desce > 0 && ` · ${sobe} CMVs vão subir, ${desce} vão cair`}
            </span>
            <div style={{ display: "flex", gap: 8 }}>
              <button type="button" style={s.botaoSec} onClick={() => { setPrevia(null); setDecisoes({}); }}>Outra planilha</button>
              <button type="button" style={s.botao} disabled={ocupado || prontas.length === 0} onClick={salvar}>
                {ocupado ? "Salvando…" : `Salvar CMV de ${prontas.length} ${prontas.length === 1 ? "item" : "itens"}`}
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
