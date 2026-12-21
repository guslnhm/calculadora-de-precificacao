import { useCallback, useEffect, useRef, useState } from "react";
import { painelApi } from "../../../services/api";
import Segmentado from "../../Segmentado";
import { BlocoAjustes } from "../AjustesCardapio";
import { hojeIso, useAjustes } from "../ajustes";
import { COR_MARCA, botao, caixa, campo, cor, dataCurta, percentual, reais } from "../fmt";
import { GraficoConversao, GraficoDiaSemana, GraficoFaturamento } from "./GraficosAcomp";
import TabelaAcomp from "./TabelaAcomp";

// Aba "Novos mentorados": as 8 semanas depois da alteração de cardápio, loja a loja (só iFood por enquanto).

const STATUS = {
  POSITIVO: { texto: "Efeito positivo", fundo: cor.bom },
  NEUTRO: { texto: "Sem efeito claro", fundo: "#6B6B6B" },
  NEGATIVO: { texto: "Efeito negativo", fundo: cor.ruim },
  RECUPERANDO: { texto: "Recuperando de queda", fundo: "#2F6FA8" },
  AGUARDANDO: { texto: "Aguardando a semana 1", fundo: "#6B6B6B" },
};
const COR_LEITURA = { BOM: cor.bom, RUIM: cor.ruim, ATENCAO: "#A36A00", INFO: cor.textoSuave };
const DECISOES = [
  { id: "MANTER", rotulo: "Manter" },
  { id: "AJUSTAR", rotulo: "Ajustar cardápio" },
  { id: "ALINHAR", rotulo: "Alinhar com o mentorado" },
];

function addDias(iso, n) {
  const [a, m, d] = iso.split("-").map(Number);
  const x = new Date(a, m - 1, d + n);
  return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, "0")}-${String(x.getDate()).padStart(2, "0")}`;
}

function dataLonga(iso) {
  const [a, m, d] = iso.split("-");
  return `${d}/${m}/${a}`;
}

function variacaoTxt(v) {
  if (v == null) return "—";
  const n = Number(v);
  return `${n > 0 ? "▲" : n < 0 ? "▼" : ""} ${Math.abs(n).toLocaleString("pt-BR", { maximumFractionDigits: 1 })}%`;
}

function Pilula({ children, fundo, texto = "#fff" }) {
  return <span style={{ background: fundo, color: texto, fontWeight: 700, fontSize: 12, borderRadius: 12, padding: "3px 10px", whiteSpace: "nowrap" }}>{children}</span>;
}

function Alertas({ alertas, max = 9 }) {
  return alertas.slice(0, max).map((a) => (
    <span key={a.texto} style={{ fontSize: 12, fontWeight: 600, borderRadius: 10, padding: "3px 9px",
                                 background: a.tipo === "INFO" ? cor.campo : "rgba(163,106,0,0.12)", color: a.tipo === "INFO" ? cor.textoSuave : "#8A5300" }}>
      {a.texto}
    </span>
  ));
}

function Cartao({ r, ativo, onClick }) {
  const v = r.variacaoFaturamento;
  return (
    <button type="button" onClick={onClick} aria-pressed={ativo}
            style={{ all: "unset", cursor: "pointer", boxSizing: "border-box", background: cor.card, borderRadius: 14, padding: "14px 16px",
                     border: ativo ? `2px solid ${cor.destaque}` : `1px solid ${cor.borda}`, display: "flex", flexDirection: "column", gap: 8, minWidth: 0 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "baseline" }}>
        <b style={{ fontSize: 15, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{r.nome}</b>
        <span style={{ fontSize: 12, color: cor.textoSuave, whiteSpace: "nowrap" }}>alterado {dataCurta(r.dia)}</span>
      </div>
      <div style={{ display: "flex", gap: 4 }} aria-label={`semana ${Math.min(r.semanaAtual, 8)} de 8`}>
        {Array.from({ length: 8 }, (_, i) => (
          <span key={i} style={{ flex: 1, height: 6, borderRadius: 3,
                                 background: i < r.semanaAtual - 1 ? cor.destaque : i === r.semanaAtual - 1 ? "#9DC0E0" : cor.borda }} />
        ))}
      </div>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
        {v != null && (
          <span style={{ fontSize: 12, fontWeight: 600, borderRadius: 10, padding: "3px 9px",
                         background: Number(v) >= 0 ? "rgba(46,139,87,0.12)" : "rgba(201,83,30,0.12)", color: Number(v) >= 0 ? cor.bom : cor.ruim }}>
            {variacaoTxt(v)} faturamento
          </span>
        )}
        <Alertas alertas={r.alertas.filter((a) => a.tipo !== "INFO")} max={2} />
      </div>
      <div style={{ fontSize: 12, color: cor.textoSuave }}>
        {r.encerrado ? "8 semanas concluídas" : `semana ${r.semanaAtual} de 8`} · {STATUS[r.status]?.texto.toLowerCase()}
      </div>
    </button>
  );
}

function Kpi({ titulo, agora, antes, fmt, inverso, destaque }) {
  const a = agora == null ? null : Number(agora);
  const b = antes == null ? null : Number(antes);
  const v = a != null && b ? ((a - b) / b) * 100 : null;
  const bom = v == null ? null : inverso ? v <= 0 : v >= 0;
  return (
    <div style={{ border: `1px solid ${destaque ? "#F0D9B5" : cor.borda}`, background: destaque ? "rgba(163,106,0,0.06)" : undefined,
                  borderRadius: 12, padding: "12px 14px", minWidth: 0 }}>
      <div style={{ fontSize: 11.5, fontWeight: 600, color: cor.textoSuave, letterSpacing: 0.3, textTransform: "uppercase" }}>{titulo}</div>
      <div style={{ fontSize: 21, fontWeight: 800, marginTop: 4 }}>{a == null ? "—" : fmt(a)}</div>
      <div style={{ fontSize: 12.5, color: cor.textoSuave }}>
        antes {b == null ? "—" : fmt(b)}
        {v != null && <> · <b style={{ color: bom ? cor.bom : cor.ruim }}>{variacaoTxt(v)}</b></>}
      </div>
    </div>
  );
}

function Bloco({ titulo, sub, children, direita }) {
  return (
    <div style={{ border: `1px solid ${cor.borda}`, borderRadius: 14, padding: "14px 16px", minWidth: 0 }}>
      <div style={{ display: "flex", gap: "4px 10px", alignItems: "baseline", flexWrap: "wrap", marginBottom: 8 }}>
        <b>{titulo}</b>
        {sub && <span style={{ fontSize: 12, color: cor.textoSuave }}>{sub}</span>}
        {direita && <span style={{ marginLeft: "auto" }}>{direita}</span>}
      </div>
      {children}
    </div>
  );
}

function DiaAlteracao({ resumo, onSalvo }) {
  const [editando, setEditando] = useState(!resumo.diaInformado);
  const [dia, setDia] = useState(resumo.dia);
  const [erro, setErro] = useState("");
  async function salvar() {
    try {
      await painelApi.salvarDiaAlteracao(resumo.chave, { semana: resumo.semanaMarcada, dia });
      setEditando(false);
      onSalvo();
    } catch (e) {
      setErro(e.message);
    }
  }
  if (!editando) {
    return (
      <button type="button" onClick={() => setEditando(true)}
              style={{ all: "unset", cursor: "pointer", color: cor.destaque, fontWeight: 600, fontSize: 12.5 }}>mudar dia</button>
    );
  }
  return (
    <span style={{ display: "inline-flex", gap: 6, alignItems: "center", flexWrap: "wrap", fontSize: 12.5 }}>
      {!resumo.diaInformado && <span style={{ color: "#8A5300" }}>A marcação do boletim é da semana: qual foi o dia exato?</span>}
      <input type="date" value={dia} min={resumo.semanaMarcada} max={addDias(resumo.semanaMarcada, 6)} onChange={(e) => setDia(e.target.value)}
             aria-label="Dia da alteração" style={{ ...campo, padding: "5px 8px" }} />
      <button type="button" onClick={salvar} style={{ ...botao, padding: "6px 10px" }}>Salvar dia</button>
      {resumo.diaInformado && <button type="button" onClick={() => setEditando(false)}
                                      style={{ ...botao, padding: "6px 10px", background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>Cancelar</button>}
      {erro && <span style={{ color: cor.ruim }}>{erro}</span>}
    </span>
  );
}

function Decisao({ dados, onSalvo }) {
  const fechadas = dados.semanas.filter((s) => s.completa);
  const alvo = fechadas[fechadas.length - 1] || dados.semanas[dados.semanas.length - 1];
  const [decisao, setDecisao] = useState(alvo?.decisao || null);
  const [nota, setNota] = useState(alvo?.anotacao || "");
  const [msg, setMsg] = useState("");
  const anteriores = dados.semanas.filter((s) => s !== alvo && (s.decisao || s.anotacao));
  if (!alvo) return <div style={{ fontSize: 13, color: cor.textoSuave }}>A decisão da semana aparece quando a semana 1 começar.</div>;
  async function salvar() {
    try {
      await painelApi.salvarSemanaAcomp(dados.resumo.chave, alvo.inicio, { decisao, anotacao: nota, registro: true });
      setMsg("Salvo");
      onSalvo();
    } catch (e) {
      setMsg(e.message);
    }
  }
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }} role="radiogroup" aria-label={`Decisão da ${alvo.rotulo.toLowerCase()}`}>
        {DECISOES.map((d) => (
          <button key={d.id} type="button" role="radio" aria-checked={decisao === d.id} onClick={() => setDecisao(decisao === d.id ? null : d.id)}
                  style={{ font: "inherit", fontSize: 13, fontWeight: 600, borderRadius: 10, padding: "6px 12px", cursor: "pointer",
                           border: decisao === d.id ? `2px solid ${cor.destaque}` : `1px solid ${cor.borda}`,
                           background: decisao === d.id ? "rgba(80,154,209,0.10)" : "transparent", color: cor.texto }}>
            {d.rotulo}
          </button>
        ))}
      </div>
      <label style={{ display: "flex", flexDirection: "column", gap: 4, fontSize: 12, color: cor.textoSuave }}>
        Anotação da {alvo.rotulo.toLowerCase()} ({dataCurta(alvo.inicio)} a {dataCurta(alvo.fim)})
        <textarea rows={2} maxLength={1000} value={nota} onChange={(e) => setNota(e.target.value)}
                  placeholder="O que a equipe decidiu e por quê"
                  style={{ ...campo, fontFamily: "inherit", fontSize: 13.5, resize: "vertical" }} />
      </label>
      <div style={{ display: "flex", gap: 10, alignItems: "center" }}>
        <button type="button" onClick={salvar} style={botao}>Salvar decisão</button>
        {msg && <span style={{ fontSize: 12, color: msg === "Salvo" ? cor.bom : cor.ruim }}>{msg}</span>}
      </div>
      {anteriores.length > 0 && (
        <div style={{ display: "grid", gap: 4, borderTop: `1px solid ${cor.borda}`, paddingTop: 8 }}>
          {anteriores.map((s) => (
            <div key={s.inicio} style={{ fontSize: 12.5 }}>
              <b>{s.rotulo}</b> · {DECISOES.find((d) => d.id === s.decisao)?.rotulo || "sem decisão"}
              {s.anotacao && <span style={{ color: cor.textoSuave }}> · {s.anotacao}</span>}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function Detalhe({ dados, onRecarregar, mobile }) {
  const r = dados.resumo;
  const [base, setBase] = useState("4");
  const [exportando, setExportando] = useState(false);
  const imagemRef = useRef(null);
  const deAjustes = addDias(r.dia, -28);
  const ateAjustes = addDias(r.dia, 55);
  const [ajustes, recarregarAjustes] = useAjustes(r.chave, deAjustes, ateAjustes, true);
  const antes = base === "4" ? dados.antes : dados.semanaAntes;
  const st = STATUS[r.status] || STATUS.NEUTRO;
  const convDepois = dados.depois?.conversao;
  const convAntes = base === "4" ? dados.antes.conversao : dados.semanaAntes.conversao;

  useEffect(() => {
    if (!exportando) return undefined;
    let vivo = true;
    (async () => {
      try {
        const { toPng } = await import("html-to-image");
        const url = await toPng(imagemRef.current, { pixelRatio: 2, backgroundColor: "#ffffff" });
        const a = document.createElement("a");
        a.href = url;
        a.download = `${r.nome} - antes e depois.png`;
        a.click();
      } finally {
        if (vivo) setExportando(false);
      }
    })();
    return () => { vivo = false; };
  }, [exportando, r.nome]);

  const pontosConv = [
    { ...dados.semanaAntes, rotulo: "antes" },
    ...dados.semanas.map((s, i) => ({ ...s, rotulo: `S${i + 1}` })),
  ];
  const doisCol = mobile ? "1fr" : "minmax(0,1.15fr) minmax(0,1fr)";

  return (
    <div style={{ ...caixa, padding: mobile ? 14 : "22px 24px", display: "flex", flexDirection: "column", gap: 18 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 14, flexWrap: "wrap", alignItems: "flex-start" }}>
        <div style={{ display: "flex", flexDirection: "column", gap: 4, minWidth: 0 }}>
          <div style={{ fontSize: mobile ? 19 : 22, fontWeight: 800 }}>{r.nome} <span style={{ color: cor.textoSuave, fontWeight: 600 }}>| Antes e depois</span></div>
          <div style={{ fontSize: 13.5, color: cor.textoSuave, display: "flex", gap: "4px 8px", flexWrap: "wrap", alignItems: "center" }}>
            <span>Alteração de cardápio em <b style={{ color: cor.texto }}>{dataLonga(r.dia)}</b></span>
            <DiaAlteracao key={`${r.semanaMarcada}-${r.dia}`} resumo={r} onSalvo={onRecarregar} />
            <span>· semanas de 7 dias a partir dela · {r.encerrado ? "8 semanas concluídas" : <>hoje: <b style={{ color: cor.texto }}>semana {r.semanaAtual} de 8</b>{r.diasNaSemana > 0 && ` (${r.diasNaSemana} de 7 dias)`}</>}</span>
            <span>· só iFood · dados até {dataCurta(dados.ultimoDia)}</span>
          </div>
        </div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <Segmentado rotulo="Comparar com" valor={base} onChange={setBase}
                      opcoes={[{ id: "4", rotulo: "vs 4 semanas antes" }, { id: "1", rotulo: "vs semana antes" }]} />
          <button type="button" onClick={() => setExportando(true)} disabled={exportando}
                  style={{ ...botao, background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>
            {exportando ? "Gerando…" : "Baixar imagem p/ o cliente"}
          </button>
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: doisCol, gap: 18 }}>
        <div style={{ borderRadius: 14, padding: "16px 18px", display: "flex", flexDirection: "column", gap: 12,
                      background: r.status === "POSITIVO" ? "rgba(46,139,87,0.07)" : r.status === "NEGATIVO" ? "rgba(201,83,30,0.07)" : cor.campo,
                      border: `1px solid ${r.status === "POSITIVO" ? "rgba(46,139,87,0.3)" : r.status === "NEGATIVO" ? "rgba(201,83,30,0.3)" : cor.borda}` }}>
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <Pilula fundo={st.fundo}>{st.texto}</Pilula>
            <Alertas alertas={r.alertas} />
          </div>
          <div style={{ display: "flex", flexDirection: "column", gap: 9, fontSize: 14, lineHeight: 1.45 }}>
            {dados.leituras.map((l) => (
              <div key={l.titulo} style={{ color: l.tipo === "INFO" && l.titulo === "Operação." ? cor.textoSuave : cor.texto }}>
                <b style={{ color: COR_LEITURA[l.tipo] === cor.textoSuave ? cor.texto : COR_LEITURA[l.tipo] }}>{l.titulo}</b> {l.texto}
              </div>
            ))}
          </div>
          <div style={{ fontSize: 11.5, color: cor.textoSuave }}>
            Positivo/negativo: faturamento por semana depois × 4 semanas antes, descontando o que a carteira inteira variou nas mesmas datas (±5 p.p.).
            Se a loja já vinha caindo antes (semana antes 30% ou mais abaixo do começo das 4 semanas) e depois vende mais que na semana antes, a leitura é “recuperando de queda”.
          </div>
        </div>
        <div style={{ display: "grid", gridTemplateColumns: "repeat(2, minmax(0,1fr))", gap: 10, alignContent: "start" }}>
          <Kpi titulo="Faturamento / semana" agora={dados.depois?.faturamento} antes={antes.faturamento} fmt={(v) => reais(v, true)} />
          <Kpi titulo="Pedidos / semana" agora={dados.depois?.pedidos} antes={antes.pedidos} fmt={(v) => Math.round(v).toLocaleString("pt-BR")} />
          <Kpi titulo="Ticket médio" agora={dados.depois?.ticket} antes={antes.ticket} fmt={(v) => reais(v)} />
          <Kpi titulo="Conversão (Portal)" agora={convDepois} antes={convAntes} fmt={(v) => percentual(v)}
               destaque={convDepois != null && Number(convDepois) < 0.15} />
          <Kpi titulo="Novos clientes / semana" agora={dados.depois?.novosClientes} antes={antes.novosClientes} fmt={(v) => Math.round(v).toLocaleString("pt-BR")} />
          <Kpi titulo="Cancelamentos / semana" agora={dados.depois?.cancelamentos} antes={antes.cancelamentos}
               fmt={(v) => Number(v).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} inverso />
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: mobile ? "1fr" : "minmax(0,1.25fr) minmax(0,1fr)", gap: 18 }}>
        <Bloco titulo="Faturamento por semana" sub="passe o mouse numa coluna">
          <GraficoFaturamento antes={dados.semanasAntes} depois={dados.semanas} mediaAntes={dados.antes.faturamento}
                              mediaDepois={dados.depois?.faturamento} ajustes={ajustes} />
          <div style={{ display: "flex", gap: 16, flexWrap: "wrap", fontSize: 12, color: cor.textoSuave, marginTop: 4 }}>
            <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span style={{ width: 10, height: 10, borderRadius: 5, background: COR_MARCA }} />alteração {dataCurta(r.dia)}</span>
            <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span style={{ width: 9, height: 9, transform: "rotate(45deg)", background: "#7B5EA7" }} />ajustes no cardápio</span>
            {dados.carteira && <span>carteira no mesmo período: {variacaoTxt(dados.carteira.variacao)}</span>}
          </div>
        </Bloco>
        <div style={{ display: "flex", flexDirection: "column", gap: 18, minWidth: 0 }}>
          <Bloco titulo="Conversão" sub="lançada do Portal · meta 15%"><GraficoConversao pontos={pontosConv} /></Bloco>
          <Bloco titulo="Dia da semana" sub="venda média por dia"><GraficoDiaSemana dias={dados.diaSemana} /></Bloco>
        </div>
      </div>

      <div ref={imagemRef} style={{ display: "flex", flexDirection: "column", gap: 8, background: exportando ? "#fff" : undefined,
                                    padding: exportando ? 24 : 0, color: exportando ? "#1E2524" : undefined }}>
        {exportando ? (
          <div>
            <div style={{ fontSize: 24, fontWeight: 800 }}>{r.nome} | Antes e depois</div>
            <div style={{ fontSize: 14, color: "#5E5A55" }}>Alteração de cardápio: {dataLonga(r.dia)} · iFood</div>
            <div style={{ display: "flex", gap: 40, fontSize: 13, fontWeight: 700, marginTop: 6 }}>
              <span style={{ color: cor.bom }}>CONVERSÃO BOA: 15% OU MAIS</span><span style={{ color: cor.ruim }}>ABAIXO DO MÍNIMO: MENOS DE 15%</span>
            </div>
          </div>
        ) : (
          <div style={{ display: "flex", gap: 10, alignItems: "baseline", flexWrap: "wrap", justifyContent: "space-between" }}>
            <div><b>Semana a semana</b> <span style={{ fontSize: 12, color: cor.textoSuave }}>setas: mês contra o mês anterior; semana contra a semana anterior</span></div>
            <div style={{ fontSize: 12, color: cor.textoSuave }}>Clique na conversão para lançar ou corrigir as visitas do Portal</div>
          </div>
        )}
        <TabelaAcomp dados={dados} chave={r.chave} exportando={exportando} onSalvo={onRecarregar} />
        <div style={{ fontSize: 12, color: exportando ? "#5E5A55" : cor.textoSuave, lineHeight: 1.5 }}>
          Vendas, faturamento, ticket e clientes: iFood (API). Visitas e conversão: Portal do Parceiro.
          {!exportando && " Nos meses, a conversão é a lançada em Valores do Portal e as visitas (≈) são calculadas por ela."}
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: mobile ? "1fr" : "repeat(2, minmax(0,1fr))", gap: 18 }}>
        <BlocoAjustes key={`aj-${r.chave}`} chave={r.chave} periodo={{ inicio: r.dia, fim: dados.ultimoDia }} de={deAjustes}
                      ajustes={ajustes} onMudou={recarregarAjustes} podeLancar />
        <Bloco titulo="Decisão da equipe" sub="fica registrada por semana">
          <Decisao key={`${r.chave}-${r.dia}-${dados.semanas.length}`} dados={dados} onSalvo={onRecarregar} />
        </Bloco>
      </div>
    </div>
  );
}

export default function NovosMentorados({ mobile }) {
  const [encerradas, setEncerradas] = useState(false);
  const [lista, setLista] = useState(null);
  const [sel, setSel] = useState(null);
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  const [versao, setVersao] = useState(0);

  useEffect(() => {
    let vivo = true;
    painelApi.novosMentorados(encerradas)
      .then((l) => { if (vivo) { setLista(l); setErro(""); } })
      .catch((e) => { if (vivo) setErro(e.message); });
    return () => { vivo = false; };
  }, [encerradas, versao]);

  const escolhida = sel && lista?.some((r) => r.chave === sel.chave) ? sel : lista?.[0] ? { chave: lista[0].chave, semana: lista[0].semanaMarcada } : null;

  useEffect(() => {
    if (!escolhida) return undefined;
    let vivo = true;
    painelApi.novoMentorado(escolhida.chave, escolhida.semana)
      .then((d) => { if (vivo) setDados(d); })
      .catch((e) => { if (vivo) setErro(e.message); });
    return () => { vivo = false; };
  }, [escolhida?.chave, escolhida?.semana, versao]); // eslint-disable-line react-hooks/exhaustive-deps

  const recarregar = useCallback(() => setVersao((v) => v + 1), []);

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div>
          <h2 style={{ margin: 0, fontSize: 20 }}>Novos mentorados</h2>
          <div style={{ fontSize: 13.5, color: cor.textoSuave, maxWidth: 760 }}>
            Cada loja com <b>alteração de cardápio</b> marcada no boletim fica aqui por 8 semanas: o antes e o depois, semana a semana,
            para saber se a mudança está funcionando.
          </div>
        </div>
        <Segmentado rotulo="Lojas" valor={encerradas ? "fim" : "ativas"} onChange={(v) => { setEncerradas(v === "fim"); setSel(null); setDados(null); }}
                    opcoes={[{ id: "ativas", rotulo: "Em acompanhamento", contagem: encerradas ? undefined : lista?.length },
                             { id: "fim", rotulo: "Encerradas", contagem: encerradas ? lista?.length : undefined }]} />
      </div>
      {erro && <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>}
      {lista && lista.length === 0 && (
        <div style={{ ...caixa, color: cor.textoSuave, fontSize: 14 }}>
          {encerradas ? "Nenhuma loja terminou as 8 semanas nos últimos 6 meses."
            : <>Nenhuma loja em acompanhamento. Marque <b>Alteração de cardápio nesta semana</b> no boletim da loja (iFood) e ela aparece aqui.</>}
        </div>
      )}
      {lista && lista.length > 0 && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(min(280px, 100%), 1fr))", gap: 12 }}>
          {lista.map((r) => (
            <Cartao key={`${r.chave}-${r.semanaMarcada}`} r={r} ativo={escolhida?.chave === r.chave}
                    onClick={() => setSel({ chave: r.chave, semana: r.semanaMarcada })} />
          ))}
        </div>
      )}
      {dados && escolhida && dados.resumo.chave === escolhida.chave && (
        <Detalhe key={`${dados.resumo.chave}-${dados.resumo.semanaMarcada}`} dados={dados} onRecarregar={recarregar} mobile={mobile} />
      )}
      <div style={{ fontSize: 11.5, color: cor.textoSuave }}>Hoje: {dataCurta(hojeIso())}. Os números do iFood chegam no dia seguinte.</div>
    </div>
  );
}
