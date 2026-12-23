import { useEffect, useState } from "react";
import { painelApi } from "../../services/api";
import { dataHora } from "../monitor/ui";
import { Cartao, Selo } from "./Carteira";
import { botao, caixa, campo, cor, corPlataforma, dataCurta, inteiro, minutos, nomePlataforma, percentual, reais, reaisCurto,
  rotuloPeriodo, seloPlataforma, variacao, COR_ALT_IFOOD, COR_ALT_99 } from "./fmt";
import { GraficoBarras, GraficoLinha, MapaCalor } from "./Graficos";
import { SuperLoja } from "./SeloSuper";
import { BlocoAjustes, LegendaMarcas } from "./AjustesCardapio";
import { marcasDeAjustes, useAjustes } from "./ajustes";

const META_PRONTO = 0.85;
const META_CONVERSAO = 0.15;
const CHAVE_PORTAL_ABERTO = "boletimPortalAberto";

/** Bloco que abre e fecha pela setinha do canto; a escolha fica guardada neste navegador. */
const DIAS_SEMANA = [
  ["Seg", "Segunda"], ["Ter", "Terça"], ["Qua", "Quarta"], ["Qui", "Quinta"],
  ["Sex", "Sexta"], ["Sáb", "Sábado"], ["Dom", "Domingo"],
];

/** Agrupa os dias do período por dia da semana (seg → dom), com a média de faturamento de cada um. */
function porDiaDaSemana(dias) {
  const grupos = DIAS_SEMANA.map(([nome, nomeCompleto]) => ({ nome, nomeCompleto, dias: [] }));
  for (const d of dias || []) {
    const [a, m, dd] = String(d.dia).slice(0, 10).split("-").map(Number);
    const js = new Date(a, m - 1, dd).getDay(); // 0 = domingo
    grupos[(js + 6) % 7].dias.push(d);
  }
  const media = (lista, campo) => {
    const vals = lista.map((d) => d[campo]).filter((v) => v != null);
    return vals.length ? vals.reduce((s, v) => s + Number(v), 0) / lista.length : null;
  };
  return grupos.filter((g) => g.dias.length).map((g) => ({
    ...g,
    media: media(g.dias, "faturamento") || 0,
    mediaIfood: media(g.dias, "faturamentoIfood"),
    media99: media(g.dias, "faturamento99"),
    pedidos: g.dias.reduce((s, d) => s + (Number(d.pedidos) || 0), 0),
  }));
}

const COR_FIXOS = "#734F37"; // marrom da marca (não confundir com o laranja do iFood e o azul da 99 logo abaixo)
const COR_VARIAVEIS = "#F4B83F"; // amarelo da marca
const COR_LOJA = "#2E8B57"; // verde: o que fica com a loja

/** Cartão de um pedaço da barra de custos: valor, % do faturamento, explicação e as linhas que compõem. */
function CartaoCustos({ titulo, corBorda, valor, pct, explicacao, linhas = [], rodape }) {
  return (
    <div style={{ border: `1px solid ${cor.borda}`, borderLeft: `4px solid ${corBorda}`, borderRadius: 10, padding: "10px 14px",
                  display: "grid", gap: 6, alignContent: "start", minWidth: 0 }}>
      <div style={{ display: "flex", alignItems: "baseline", gap: 8, flexWrap: "wrap" }}>
        <b>{titulo}</b>
        <span style={{ marginLeft: "auto", fontSize: 12, color: cor.textoSuave }}>{percentual(pct)} do faturamento</span>
      </div>
      <div style={{ fontSize: 20, fontWeight: 700 }}>{reais(valor)}</div>
      <div style={{ fontSize: 12, color: cor.textoSuave }}>{explicacao}</div>
      {linhas.map((l) => (
        <div key={l.chave} style={{ fontSize: 13, paddingTop: 6, borderTop: `1px solid ${cor.grade}` }}>
          <div style={{ display: "flex", gap: 8 }}>
            <span>{l.nome}</span>
            <span style={{ marginLeft: "auto", fontWeight: 600 }}>{reais(l.valor)}</span>
            <span style={{ color: cor.textoSuave, minWidth: 44, textAlign: "right" }}>{percentual(l.percentual)}</span>
          </div>
          <div style={{ fontSize: 11, color: cor.textoSuave }}>{l.detalhe}</div>
        </div>
      ))}
      {rodape && <div style={{ fontSize: 11, color: cor.textoSuave, paddingTop: 6, borderTop: `1px solid ${cor.grade}` }}>{rodape}</div>}
    </div>
  );
}

/**
 * Custos fixos × custos variáveis (iFood), do relatório de pedidos do Portal.
 * Versão parcial até o módulo Financeiro do iFood (lê o relatório de pedidos do Portal).
 */
function CustosIfood({ chave, inicio, fim }) {
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState("");
  useEffect(() => {
    let vivo = true;
    painelApi.custos(chave, inicio, fim)
      .then((d) => vivo && setDados(d))
      .catch((e) => vivo && setErro(e.message || "Não foi possível carregar os custos."));
    return () => { vivo = false; };
  }, [chave, inicio, fim]);

  if (erro) return <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>;
  if (!dados) return <div style={{ color: cor.textoSuave, fontSize: 13 }}>Carregando…</div>;
  const doFinanceiro = dados.fonte === "FINANCEIRO";
  if (doFinanceiro && !(Number(dados.faturamentoItens) > 0)) {
    return (
      <div style={{ color: cor.textoSuave, fontSize: 13 }}>
        Ainda sem lançamentos do Financeiro do iFood neste período. O iFood fecha os lançamentos da semana alguns dias
        depois; assim que chegarem, os custos aparecem aqui.
      </div>
    );
  }
  if (!(Number(dados.faturamentoItens) > 0)) {
    return (
      <div style={{ color: cor.textoSuave, fontSize: 13 }}>
        Sem pedidos do relatório do Portal neste período{dados.lojasSemId?.length ? " (loja ainda sem o id do Portal ligado)" : ""}.
      </div>
    );
  }
  const itens = Number(dados.faturamentoItens) || 0;
  const fixos = Number(dados.totalPlataforma) || 0;
  const variaveis = Number(dados.totalMarketing) || 0;
  const loja = dados.ficaComALoja != null ? Number(dados.ficaComALoja) : Math.max(0, itens - fixos - variaveis);
  const outros = Number(dados.totalOutros) || 0;
  const totalBarra = fixos + variaveis + Math.max(0, loja);
  const fatias = [
    { nome: "Custos fixos", cor: COR_FIXOS, valor: fixos },
    { nome: "Custos variáveis", cor: COR_VARIAVEIS, valor: variaveis },
    { nome: "Fica com a loja", cor: COR_LOJA, valor: loja },
  ];
  const fracao = (v) => (itens ? v / itens : null);
  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div style={{ fontSize: 13 }}>
        Para onde foram os <b>{reais(itens)}</b> vendidos em itens{dados.pedidos ? ` (${inteiro(dados.pedidos)} pedidos)` : ""}:
      </div>
      <div style={{ display: "flex", height: 14, borderRadius: 7, overflow: "hidden", gap: 2, background: cor.grade }}>
        {fatias.map((f) => (
          <div key={f.nome} title={`${f.nome}: ${reais(f.valor)} (${percentual(fracao(f.valor))})`}
               style={{ width: `${totalBarra ? (Math.max(0, f.valor) / totalBarra) * 100 : 0}%`, background: f.cor }} />
        ))}
      </div>
      <div style={{ display: "flex", gap: 14, flexWrap: "wrap", fontSize: 12, color: cor.textoSuave }}>
        {fatias.map((f) => (
          <span key={f.nome} style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
            <span style={{ width: 10, height: 10, borderRadius: 3, background: f.cor, display: "inline-block" }} />
            {f.nome} <b style={{ color: cor.texto }}>{percentual(fracao(f.valor))}</b>
          </span>
        ))}
      </div>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(240px, 100%), 1fr))", gap: 12 }}>
        <CartaoCustos titulo="Custos fixos" corBorda={COR_FIXOS} valor={fixos} pct={fracao(fixos)}
                      explicacao="taxas do iFood sobre cada venda; a loja não escolhe" linhas={dados.plataforma} />
        <CartaoCustos titulo="Custos variáveis" corBorda={COR_VARIAVEIS} valor={variaveis} pct={fracao(variaveis)}
                      explicacao="promoções e cupons que a loja escolhe bancar" linhas={dados.marketing} />
        <CartaoCustos titulo="Fica com a loja" corBorda={COR_LOJA} valor={loja} pct={fracao(loja)}
                      explicacao={doFinanceiro ? "repasse do iFood + o que a loja recebeu direto (dinheiro, VR)"
                        : "itens vendidos − custos fixos − custos variáveis"}
                      linhas={(dados.outros || []).map((l) => ({ ...l, nome: `Ajuste: ${l.nome}` }))}
                      rodape={doFinanceiro
                        ? <>{outros !== 0 && <>Ajustes do iFood no período (reembolsos, ocorrências): <b>{reais(outros)}</b>. </>}
                            Promoções bancadas pelo iFood, que não custam à loja: <b>{reais(dados.promocoesIfood)}</b>.</>
                        : <>Líquido no relatório do iFood: <b>{reais(dados.valorLiquido)}</b> (a diferença vem dos cancelamentos parciais).
                            Promoções bancadas pelo iFood, que não custam à loja: <b>{reais(dados.promocoesIfood)}</b>.</>} />
      </div>
      <div style={{ fontSize: 12, color: cor.textoSuave, background: cor.campo, borderRadius: 8, padding: "8px 10px" }}>
        {doFinanceiro ? (
          <><b>Fonte: módulo Financeiro do iFood</b> (lançamentos oficiais, pela data do pedido; ocorrências pelo início do
            período de apuração).{dados.lojasSemId?.length ? ` ${dados.lojasSemId.length} loja(s) do grupo ainda sem dados do Financeiro ficaram de fora.` : ""}</>
        ) : (
          <><b>Versão parcial</b> (relatório de pedidos do Portal, só iFood, pedidos concluídos e com cancelamento parcial).
            Ainda não entram: {dados.faltam.join("; ")}. Isso chega quando a loja tiver dados do módulo Financeiro do iFood.</>
        )}
      </div>
    </div>
  );
}

function BlocoRecolhivel({ titulo, subtitulo, chave, children }) {
  const [aberto, setAberto] = useState(() => {
    try { return localStorage.getItem(chave) === "1"; } catch { return false; }
  });
  function alternar() {
    setAberto((a) => {
      try { localStorage.setItem(chave, a ? "0" : "1"); } catch { /* sem armazenamento */ }
      return !a;
    });
  }
  return (
    <div style={{ ...caixa, minWidth: 0 }}>
      <button type="button" onClick={alternar} aria-expanded={aberto}
              style={{ display: "flex", alignItems: "baseline", gap: "4px 10px", flexWrap: "wrap", width: "100%", background: "none",
                       border: "none", padding: 0, cursor: "pointer", textAlign: "left", color: cor.texto, font: "inherit" }}>
        <span style={{ fontWeight: 700 }}>{titulo}</span>
        {subtitulo && <span style={{ fontSize: 12, color: cor.textoSuave }}>{subtitulo}</span>}
        <span aria-hidden="true" title={aberto ? "Esconder" : "Mostrar"}
              style={{ marginLeft: "auto", alignSelf: "center", width: 28, height: 28, borderRadius: 999, display: "grid", placeItems: "center",
                       background: cor.campo, border: `1px solid ${cor.bordaCampo}`, color: cor.textoSuave, fontSize: 12,
                       transform: aberto ? "rotate(180deg)" : "none", transition: "transform .15s" }}>
          ▾
        </span>
      </button>
      {aberto && <div style={{ marginTop: 12 }}>{children}</div>}
    </div>
  );
}

function Bloco({ titulo, subtitulo, children, direita }) {
  return (
    <div style={{ ...caixa, minWidth: 0 }}>
      <div style={{ display: "flex", alignItems: "baseline", gap: "4px 10px", marginBottom: 10, flexWrap: "wrap" }}>
        <div style={{ fontWeight: 700 }}>{titulo}</div>
        {subtitulo && <div style={{ fontSize: 12, color: cor.textoSuave }}>{subtitulo}</div>}
        <div style={{ marginLeft: "auto" }}>{direita}</div>
      </div>
      {children}
    </div>
  );
}

const CAMPOS_PORTAL = [
  { id: "valorBruto", rotulo: "Valor bruto", dica: "Portal: valor bruto das vendas" },
  { id: "valorLiquido", rotulo: "Valor líquido", dica: "Portal: valor líquido a receber" },
  { id: "recebidoViaLoja", rotulo: "Recebido via loja", dica: "pago direto à loja (dinheiro, maquininha)" },
  { id: "repassadoPlataforma", rotulo: "Repassado ao iFood", dica: "valor que a loja repassou ao iFood" },
];

const paraTexto = (v, casas = 2) => (v == null ? "" : Number(v).toFixed(casas).replace(".", ","));
const lerNumero = (s) => {
  const t = String(s).trim();
  if (t === "") return null;
  const n = Number(t.includes(",") ? t.replace(/\./g, "").replace(",", ".") : t);
  return Number.isFinite(n) ? n : NaN;
};

/** Repasse, taxa de repasse e custo da plataforma a partir dos valores do Portal. */
function calcularRepasse({ valorBruto, valorLiquido, recebidoViaLoja, repassadoPlataforma }) {
  const repasse = valorLiquido == null ? null : valorLiquido + (recebidoViaLoja || 0);
  const base = valorBruto == null ? null : valorBruto - (repassadoPlataforma || 0);
  const taxa = repasse == null || !base || base <= 0 ? null : repasse / base;
  return { repasse, taxa, custo: taxa == null ? null : 1 - taxa };
}

/** Lançamento dos valores do Portal no período: conversão, bruto, líquido, recebido via loja e repassado. */
function Lancamento({ dados, onSalvo }) {
  // os valores do Portal são do iFood: com iFood + 99 somados, o formulário mostra só a parte do iFood
  const a = dados.porPlataforma?.IFOOD || (dados.filtro === "TODAS" ? {} : dados.atual) || {};
  const [conv, setConv] = useState(a.conversao != null ? paraTexto(a.conversao * 100) : "");
  const [valores, setValores] = useState(() =>
    Object.fromEntries(CAMPOS_PORTAL.map((c) => [c.id, paraTexto(a[c.id])])));
  const [msg, setMsg] = useState("");

  const numeros = Object.fromEntries(CAMPOS_PORTAL.map((c) => [c.id, lerNumero(valores[c.id])]));
  const invalido = Object.values(numeros).some((n) => Number.isNaN(n)) || Number.isNaN(lerNumero(conv));
  const previa = invalido ? {} : calcularRepasse(numeros);

  async function salvar() {
    if (invalido) {
      setMsg("Confira os números (use vírgula para os centavos).");
      return;
    }
    setMsg("Salvando...");
    try {
      const c = lerNumero(conv);
      const r = await painelApi.salvarManual({
        chave: dados.chave,
        periodoTipo: dados.periodo.tipo,
        inicio: dados.periodo.inicio,
        conversao: c == null ? null : c / 100,
        ...numeros,
      });
      setMsg(r?.base === "gravado" ? "Salvo no painel e na base histórica" : "Salvo");
      onSalvo();
    } catch (e) {
      setMsg(e.message);
    }
  }

  const rotulo = { display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave };
  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <label style={rotulo}>Conversão (%)
          <input value={conv} onChange={(e) => setConv(e.target.value)} style={{ ...campo, width: 80 }} placeholder="19,2" />
        </label>
        {CAMPOS_PORTAL.map((c) => (
          <label key={c.id} style={rotulo} title={c.dica}>{c.rotulo} (R$)
            <input value={valores[c.id]} onChange={(e) => setValores({ ...valores, [c.id]: e.target.value })}
                   style={{ ...campo, width: 120 }} placeholder="0,00" />
          </label>
        ))}
        <button onClick={salvar} style={botao}>Salvar</button>
      </div>
      <div style={{ display: "flex", gap: 18, flexWrap: "wrap", fontSize: 13, alignItems: "baseline" }}>
        <span>Repasse: <b>{previa.repasse == null ? "—" : reais(previa.repasse)}</b></span>
        <span>Taxa de repasse: <b>{previa.taxa == null ? "—" : percentual(previa.taxa)}</b></span>
        <span>Custo da plataforma: <b>{previa.custo == null ? "—" : percentual(previa.custo)}</b></span>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>
          repasse = líquido + recebido via loja · taxa = repasse ÷ (bruto − repassado ao iFood)
        </span>
        {msg && <span style={{ color: cor.textoSuave, marginLeft: "auto" }}>{msg}</span>}
      </div>
    </div>
  );
}

/**
 * Marca rápida: houve alteração de cardápio (preço, item novo/removido, nome, descrição ou foto) no período,
 * separada por plataforma: a do iFood (vermelha) e a da 99 (amarela) são marcadas à parte.
 */
function AlteracaoCardapio({ dados, plataforma, onSalvo }) {
  const ponto = (dados.serie || []).find((s) => s.periodo?.inicio === dados.periodo.inicio);
  const ifood = plataforma === "IFOOD";
  const atual = !!(ifood ? ponto?.alteracaoIfood : ponto?.alteracao99);
  const corMarca = ifood ? COR_ALT_IFOOD : COR_ALT_99;
  const [marcado, setMarcado] = useState(atual);
  const [msg, setMsg] = useState("");

  async function trocar() {
    const novo = !marcado;
    setMarcado(novo);
    setMsg("salvando…");
    try {
      await painelApi.alteracaoCardapio({ chave: dados.chave, periodoTipo: dados.periodo.tipo, inicio: dados.periodo.inicio, valor: novo, plataforma });
      setMsg("salvo");
      setTimeout(() => onSalvo?.(), 2500);
    } catch (e) {
      setMarcado(!novo);
      setMsg(e.message);
    }
  }

  return (
    <label title={ifood
             ? "Preço, item novo ou removido, nome, descrição ou foto no iFood. Os recordes e o acompanhamento de novos mentorados contam a partir desta semana."
             : "Preço, item novo ou removido, nome, descrição ou foto na 99."}
           style={{ display: "inline-flex", alignItems: "center", gap: 6, fontSize: 13, cursor: "pointer",
                    padding: "3px 10px", borderRadius: 999, border: `1px solid ${marcado ? corMarca : cor.borda}`,
                    background: marcado ? cor.campo : "transparent" }}>
      <input type="checkbox" checked={marcado} onChange={trocar} style={{ margin: 0, accentColor: corMarca }} />
      <span aria-hidden="true" style={{ width: 9, height: 9, borderRadius: 5, background: corMarca, display: "inline-block" }} />
      Alteração de cardápio {ifood ? "iFood" : "99"} {dados.periodo.tipo === "MENSAL" ? "neste mês" : "nesta semana"}
      {msg && <span style={{ fontSize: 11, color: cor.textoSuave }}>{msg}</span>}
    </label>
  );
}

/** Conversão, novos clientes e tempo de entrega da 99 no período (Portal 99Food). */
function Lancamento99({ dados, onSalvo }) {
  const m = dados.porPlataforma?.["99FOOD"] || {};
  const [conv, setConv] = useState(m.conversao != null ? paraTexto(m.conversao * 100) : "");
  const [novos, setNovos] = useState(m.novosClientes != null ? String(m.novosClientes) : "");
  const [tempo, setTempo] = useState(m.tempoEntrega != null ? paraTexto(m.tempoEntrega) : "");
  const [msg, setMsg] = useState("");

  async function salvar() {
    const c = lerNumero(conv);
    const n = lerNumero(novos);
    const t = lerNumero(tempo);
    if (Number.isNaN(c) || Number.isNaN(n) || Number.isNaN(t)) {
      setMsg("Confira os números (use vírgula para os decimais).");
      return;
    }
    setMsg("Salvando...");
    try {
      await painelApi.salvarManual99({
        chave: dados.chave, periodoTipo: dados.periodo.tipo, inicio: dados.periodo.inicio,
        conversao: c == null ? null : c / 100, novosClientes: n == null ? null : Math.round(n),
        tempoEntrega: t,
      });
      setMsg("Salvo");
      onSalvo();
    } catch (e) {
      setMsg(e.message);
    }
  }

  const rotulo = { display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave };
  return (
    <div style={{ display: "flex", gap: 12, alignItems: "flex-end", flexWrap: "wrap" }}>
      <label style={rotulo}>Conversão 99 (%)
        <input value={conv} onChange={(e) => setConv(e.target.value)} style={{ ...campo, width: 80 }} placeholder="12,5" />
      </label>
      <label style={rotulo}>Novos clientes 99
        <input value={novos} onChange={(e) => setNovos(e.target.value)} style={{ ...campo, width: 90 }} placeholder="0" />
      </label>
      <label style={rotulo}>Tempo de entrega 99 (min)
        <input value={tempo} onChange={(e) => setTempo(e.target.value)} style={{ ...campo, width: 90 }} placeholder="35" />
      </label>
      <button onClick={salvar} style={botao}>Salvar</button>
      {msg && <span style={{ fontSize: 12, color: cor.textoSuave }}>{msg}</span>}
    </div>
  );
}

/** iFood × 99 no período: faturamento, pedidos, ticket e custo de cada plataforma e a fatia de cada uma. */
function PorPlataforma({ porPlataforma }) {
  const lista = Object.entries(porPlataforma || {});
  const total = lista.reduce((s, [, m]) => s + (Number(m.faturamento) || 0), 0);
  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div style={{ display: "flex", height: 10, borderRadius: 5, overflow: "hidden", gap: 2, background: cor.grade }}>
        {lista.map(([p, m]) => (
          <div key={p} title={`${nomePlataforma(p)}: ${reais(m.faturamento)}`}
               style={{ width: `${total ? ((Number(m.faturamento) || 0) / total) * 100 : 0}%`, background: corPlataforma(p) }} />
        ))}
      </div>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(260px, 100%), 1fr))", gap: 12 }}>
        {lista.map(([p, m]) => (
          <div key={p} style={{ border: `1px solid ${cor.borda}`, borderLeft: `4px solid ${corPlataforma(p)}`, borderRadius: 10, padding: "10px 14px", display: "grid", gap: 6 }}>
            <div style={{ display: "flex", alignItems: "baseline", gap: 8 }}>
              <b>{nomePlataforma(p)}</b>
              <Selo fonte={m.fonte} />
              <span style={{ marginLeft: "auto", fontSize: 12, color: cor.textoSuave }}>
                {total ? percentual((Number(m.faturamento) || 0) / total) : "—"} do faturamento
              </span>
            </div>
            <div style={{ display: "flex", gap: 16, flexWrap: "wrap", fontSize: 13 }}>
              <span>Faturamento <b>{reais(m.faturamento, true)}</b></span>
              <span>Pedidos <b>{inteiro(m.pedidos)}</b></span>
              <span>Ticket <b>{reais(m.ticket)}</b></span>
              <span>Custo <b>{percentual(m.custoPlataforma)}</b></span>
              {m.conversao != null && <span>Conversão <b>{percentual(m.conversao)}</b></span>}
              {m.novosClientes != null && <span>Novos clientes <b>{inteiro(m.novosClientes)}</b></span>}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

export default function BoletimLoja({ dados, onAtualizar, somenteLeitura = false, titulo, lojasSomadas }) {
  const [verLojas, setVerLojas] = useState(false);
  const serieH = dados?.serie || [];
  const deAjustes = serieH[0]?.periodo?.inicio;
  const ateAjustes = serieH[serieH.length - 1]?.periodo?.fim;
  const [ajustes, recarregarAjustes] = useAjustes(dados?.chave, deAjustes, ateAjustes, !somenteLeitura);
  if (!dados) return null;
  const a = dados.atual || {};
  const v = dados.variacao || {};
  const serie = dados.serie || [];
  const rotulos = serie.map((s) => rotuloPeriodo(s.periodo, true));
  const val = (f) => serie.map((s) => (s.metricas ? s.metricas[f] ?? null : null));
  // alteração de cardápio por plataforma: vermelha (iFood) e amarela (99)
  const marcasCardapio = serie.flatMap((s, i) => [
    s.alteracaoIfood ? { indice: i, rotulo: "Alteração de cardápio no iFood", cor: COR_ALT_IFOOD, plataforma: "IFOOD" } : null,
    s.alteracao99 ? { indice: i, rotulo: "Alteração de cardápio na 99", cor: COR_ALT_99, plataforma: "99FOOD" } : null,
  ]).filter(Boolean);
  // ajustes no cardápio (só equipe): marcas menores, várias por período, com a descrição no tooltip
  const marcasAjuste = marcasDeAjustes(serie, ajustes);
  const marcas = [...marcasCardapio, ...marcasAjuste];
  const conversaoBoa = a.conversao != null && a.conversao >= META_CONVERSAO;
  // % de conclusão (iFood): pedidos concluídos marcados como pronto ÷ concluídos; o último ponto da série é o período
  const prontoAtual = serie.length ? serie[serie.length - 1].pronto : null;
  const prontoAnterior = serie.length > 1 ? serie[serie.length - 2].pronto : null;
  const deltaPronto = prontoAtual && prontoAnterior ? (prontoAtual.taxa - prontoAnterior.taxa) * 100 : null;
  const temPronto = serie.some((s) => s.pronto);
  const filtro = dados.filtro || "TODAS";
  const plats = dados.plataformas || [];
  const duas = plats.length > 1;
  const so99 = filtro === "99FOOD" || (plats.length === 1 && plats[0] === "99FOOD");
  const grupo = (dados.chave || "").includes(",");
  const n99 = dados.porPlataforma?.["99FOOD"];
  // conversão, novos clientes, tempo de entrega e perdas vêm só do iFood
  const notaIfood = filtro === "TODAS" && duas ? "só iFood" : so99 ? "a 99 não informa" : undefined;
  // conversão e novos clientes da 99 vêm do lançamento manual (Portal 99Food)
  const nota99 = (tem) => (filtro === "TODAS" && duas ? (tem ? "iFood + 99" : "só iFood") : so99 ? (tem ? undefined : "lance abaixo") : undefined);
  const juntar = (...n) => n.filter(Boolean).join(" · ") || undefined;
  const mostrarSplit = filtro === "TODAS" && duas;
  const seriesFat = mostrarSplit
    ? [{ nome: "Total", cor: cor.total, valores: val("faturamento") },
       { nome: "iFood", cor: cor.ifood, valores: serie.map((s) => s.faturamentoIfood ?? null) },
       { nome: "99", cor: cor.n99, valores: serie.map((s) => s.faturamento99 ?? null) }]
    : [{ nome: "Faturamento", cor: cor.serie1, valores: val("faturamento") },
       { nome: "Repasse", cor: cor.serie2, valores: val("repasse") }];
  const rec = dados.recordes || {};

  return (
    <div style={{ display: "grid", gap: 16, minWidth: 0, gridTemplateColumns: "minmax(0, 1fr)" }}>
      <div style={{ display: "flex", alignItems: "center", gap: 10, flexWrap: "wrap" }}>
        <h2 style={{ margin: 0, fontSize: 22, overflowWrap: "anywhere" }}>
          {grupo ? titulo || `${dados.chave.split(",").length} lojas somadas` : dados.nome}
        </h2>
        {grupo && (
          <button type="button" onClick={() => setVerLojas((v) => !v)}
                  style={{ fontSize: 12, color: cor.destaque, background: "none", border: "none", padding: 0, cursor: "pointer", fontWeight: 600 }}>
            {verLojas ? "esconder lojas ▴" : `ver as ${dados.chave.split(",").length} lojas ▾`}
          </button>
        )}
        {grupo && <span style={{ fontSize: 12, color: cor.textoSuave }}>ticket, repasse e custo recalculados sobre as somas</span>}
        {plats.map((p) => <span key={p} style={seloPlataforma(p)}>{nomePlataforma(p)}</span>)}
        {filtro !== "TODAS" && <span style={{ fontSize: 12, color: cor.textoSuave }}>mostrando só {nomePlataforma(filtro)}</span>}
        <Selo fonte={a.fonte} />
        <span style={{ color: cor.textoSuave, fontSize: 13 }}>Período: {rotuloPeriodo(dados.periodo)}</span>
        {!somenteLeitura && !grupo && dados.periodo?.inicio && (
          <span style={{ display: "inline-flex", gap: 8, flexWrap: "wrap", marginLeft: "auto" }}>
            {(plats.length ? plats : ["IFOOD"]).filter((p) => p === "IFOOD" || p === "99FOOD").map((p) => (
              <AlteracaoCardapio key={`${dados.chave}-${dados.periodo.tipo}-${dados.periodo.inicio}-${p}`} dados={dados}
                                 plataforma={p} onSalvo={onAtualizar} />
            ))}
          </span>
        )}
      </div>
      {grupo && verLojas && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: -6 }}>
          {(lojasSomadas?.length ? lojasSomadas : String(dados.nome || "").split(" + ")).map((n, i) => (
            <span key={i} style={{ fontSize: 12, padding: "3px 10px", borderRadius: 999, border: `1px solid ${cor.borda}`, background: cor.campo }}>{n}</span>
          ))}
        </div>
      )}

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(140px, 100%), 1fr))", gap: 12 }}>
        <Cartao titulo="Faturamento" valor={reaisCurto(a.faturamento)} delta={variacao(v.faturamento)} nota="vs anterior" />
        <Cartao titulo="Pedidos" valor={inteiro(a.pedidos)} delta={variacao(v.pedidos)} nota="vs anterior" />
        <Cartao titulo="Ticket médio" valor={reais(a.ticket)} delta={variacao(v.ticket)} />
        <Cartao
          titulo="Conversão"
          valor={percentual(a.conversao)}
          delta={variacao(v.conversao, { pontos: true })}
          nota={juntar(a.conversao == null ? (somenteLeitura || so99 ? "ainda não lançada" : "lance abaixo") : conversaoBoa ? "✓ boa (meta 15%)" : "✕ abaixo da meta de 15%", nota99(n99?.conversao != null))}
          destaque={a.conversao == null ? undefined : conversaoBoa ? "#9FD3B5" : "#F2B79B"}
        />
        <Cartao titulo="Cancelamentos" valor={inteiro(a.cancelamentos)} delta={variacao(v.cancelamentos, { inverso: true })} nota="pedidos cancelados" />
        <Cartao titulo="% de cancelamento" valor={percentual(a.taxaCancelamento)}
                delta={variacao(v.taxaCancelamento, { pontos: true, inverso: true })}
                nota={a.taxaCancelamento == null ? undefined : "cancelados ÷ total de pedidos"} />
        {temPronto && (
          <Cartao titulo="% de conclusão" valor={percentual(prontoAtual?.taxa)}
                  delta={variacao(deltaPronto, { pontos: true })}
                  nota={!prontoAtual ? "sem pedidos do iFood no período" : prontoAtual.taxa >= META_PRONTO ? "✓ dentro da meta (85%)" : "✕ abaixo da meta de 85%"}
                  destaque={!prontoAtual ? undefined : prontoAtual.taxa >= META_PRONTO ? "#9FD3B5" : "#F2B79B"} />
        )}
        <Cartao titulo="Novos clientes" valor={inteiro(a.novosClientes)} delta={variacao(v.novosClientes)} nota={nota99(n99?.novosClientes != null)} />
        <Cartao titulo="Repasse" valor={reaisCurto(a.repasse)} delta={variacao(v.repasse)}
                nota={a.repasse == null ? (so99 ? undefined : duas && filtro === "TODAS" ? "falta o repasse do iFood" : somenteLeitura ? "ainda não lançado" : "lance abaixo") : "líquido + recebido via loja"} />
        <Cartao titulo="Taxa de repasse" valor={percentual(a.taxaRepasse)} delta={variacao(v.taxaRepasse, { pontos: true })}
                nota={a.taxaRepasse == null ? (a.repasse == null ? "lance o bruto e o líquido" : "falta o valor bruto") : "repasse ÷ bruto"} />
        <Cartao titulo="Custo da plataforma" valor={percentual(a.custoPlataforma)}
                delta={variacao(v.custoPlataforma, { pontos: true, inverso: true })}
                nota={a.custoPlataforma == null ? undefined : "1 − taxa de repasse"} />
        <Cartao titulo="Tempo de entrega" valor={a.tempoEntrega != null ? `${Math.round(a.tempoEntrega)} min` : "—"} nota={notaIfood} />
        <Cartao titulo="Perda estimada" valor={reaisCurto(a.perdaEstimada)}
                nota={so99 ? notaIfood : juntar(a.minutosFechada ? `${minutos(a.minutosFechada)} fechada` : "sem fechamentos", notaIfood)}
                destaque={Number(a.perdaEstimada) > 0 ? "#F2B79B" : undefined} />
      </div>

      {!so99 && !grupo && plats.includes("IFOOD") && <SuperLoja key={`super-${dados.chave}`} chave={dados.chave} />}

      {!so99 && dados.periodo?.inicio && dados.periodo?.fim && (filtro === "TODAS" || filtro === "IFOOD") && (
        <BlocoRecolhivel titulo="Custos fixos × variáveis (iFood)" chave="boletimCustosAberto"
                         subtitulo="o que é taxa do iFood e o que a loja escolhe gastar">
          <CustosIfood key={`${dados.chave}-${dados.periodo.inicio}-${dados.periodo.fim}`} chave={dados.chave} inicio={dados.periodo.inicio} fim={dados.periodo.fim} />
        </BlocoRecolhivel>
      )}

      {mostrarSplit && (
        <Bloco titulo="iFood × 99" subtitulo={rotuloPeriodo(dados.periodo)}>
          <PorPlataforma porPlataforma={dados.porPlataforma} />
        </Bloco>
      )}

      {!somenteLeitura && !grupo && n99 && (
        <Bloco titulo="Conversão e novos clientes da 99" subtitulo="do Portal 99Food — a API da 99 não traz esses números">
          <Lancamento99 key={`99-${dados.chave}-${dados.periodo.inicio}`} dados={dados} onSalvo={onAtualizar} />
        </Bloco>
      )}

      {!somenteLeitura && dados.periodo?.inicio && (
        <BlocoAjustes key={`aj-${dados.chave}`} chave={dados.chave} periodo={dados.periodo} de={deAjustes}
                      ajustes={ajustes} onMudou={recarregarAjustes} podeLancar={!grupo} />
      )}
      <LegendaMarcas ifood={marcasCardapio.some((m) => m.plataforma === "IFOOD")}
                     n99={marcasCardapio.some((m) => m.plataforma === "99FOOD")} ajustes={marcasAjuste.length > 0} />
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(380px, 100%), 1fr))", gap: 16 }}>
        <Bloco titulo="Faturamento" subtitulo={`últimos ${serie.length} períodos`}
               direita={<span style={{ fontSize: 12, color: cor.textoSuave }}>média {reaisCurto(rec.mediaFaturamento)} · recorde {reaisCurto(rec.recordeFaturamento)}</span>}>
          <GraficoLinha rotulos={rotulos} formato={(n, eixo) => (eixo ? reaisCurto(n) : reais(n, true))}
                        series={seriesFat}
                        marcas={marcas}
                        extras={(i) => {
                          const t = serie[i]?.metricas?.taxaRepasse;
                          return t == null ? [] : [{ rotulo: "Taxa de repasse", valor: percentual(t) }];
                        }} />
        </Bloco>
        <Bloco titulo="Pedidos e novos clientes" subtitulo={`média ${inteiro(rec.mediaPedidos)} · recorde ${inteiro(rec.recordePedidos)} pedidos`}>
          <GraficoLinha rotulos={rotulos} formato={(n) => inteiro(n)} marcas={marcas}
                        series={[{ nome: "Pedidos", cor: cor.serie1, valores: val("pedidos") }, { nome: "Novos clientes", cor: cor.serie2, valores: val("novosClientes") }]} />
        </Bloco>
        <Bloco titulo="Conversão" subtitulo="meta mínima 15%">
          <GraficoLinha rotulos={rotulos} formato={(n) => percentual(n)} marcas={marcas}
                        series={[{ nome: "Conversão", cor: cor.serie1, valores: val("conversao") }]} />
        </Bloco>
        {temPronto && (
          <Bloco titulo="% de conclusão" subtitulo='meta mínima 85% · pedidos do iFood marcados como "pronto" ÷ concluídos'>
            <GraficoLinha rotulos={rotulos} formato={(n) => percentual(n)} marcas={marcas}
                          series={[{ nome: "% de conclusão", cor: cor.serie1, valores: serie.map((s) => s.pronto?.taxa ?? null) }]} />
          </Bloco>
        )}
        <Bloco titulo="Ticket médio">
          <GraficoLinha rotulos={rotulos} formato={(n, eixo) => (eixo ? `R$ ${Math.round(n)}` : reais(n))} marcas={marcas}
                        series={[{ nome: "Ticket médio", cor: cor.serie1, valores: val("ticket") }]} />
        </Bloco>
      </div>

      {dados.dias?.length > 0 && (
        <Bloco titulo="Faturamento por dia da semana"
               subtitulo={`${rotuloPeriodo(dados.periodo)} · média dos dias; passe o mouse para ver cada data`}>
          <GraficoBarras formato={(n, eixo) => (eixo ? reaisCurto(n) : reais(n))}
                         partes={mostrarSplit ? [{ nome: "iFood", cor: cor.ifood }, { nome: "99", cor: cor.n99 }] : undefined}
                         itens={porDiaDaSemana(dados.dias).map((g) => ({
                           rotulo: g.nome, valor: g.media,
                           dica: `${g.nomeCompleto} · ${g.dias.length === 1 ? "1 dia" : `média de ${g.dias.length} dias`} · ${inteiro(g.pedidos)} pedidos`,
                           partes: [{ nome: "iFood", cor: cor.ifood, valor: g.mediaIfood }, { nome: "99", cor: cor.n99, valor: g.media99 }],
                           detalhes: g.dias.map((d) => ({ rotulo: dataCurta(d.dia), valor: reais(d.faturamento) })),
                         }))} />
        </Bloco>
      )}

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(380px, 100%), 1fr))", gap: 16 }}>
        {dados.curva?.length > 0 && (
          <Bloco titulo="Quando a loja vende" subtitulo="venda média no iFood por dia e hora (últimas semanas) — base do cálculo de perdas">
            <MapaCalor dados={dados.curva} formato={(n) => reais(n, true)} />
          </Bloco>
        )}
        <Bloco titulo="Fechamentos no período" subtitulo="loja fechada ou pausada no iFood (monitor) × venda média daquela hora">
          {(dados.incidentes || []).length === 0 && <div style={{ color: cor.textoSuave, fontSize: 13 }}>Nenhum fechamento registrado.</div>}
          {(dados.incidentes || []).map((i, k) => (
            <div key={k} style={{ display: "flex", gap: 10, fontSize: 13, padding: "6px 0", borderTop: `1px solid ${cor.grade}` }}>
              <span>{dataHora(i.inicio)} → {dataHora(i.fim)}</span>
              <span style={{ color: cor.textoSuave }}>{minutos(i.minutos)}</span>
              <span style={{ marginLeft: "auto", color: Number(i.perda) > 0 ? cor.ruim : cor.textoSuave, fontWeight: 600 }}>
                {Number(i.perda) > 0 ? `≈ ${reais(i.perda, true)}` : "fora do horário de venda"}
              </span>
            </div>
          ))}
        </Bloco>
      </div>

      {!somenteLeitura && !so99 && !grupo && (
        <BlocoRecolhivel titulo="Valores do Portal no período (iFood)" chave={CHAVE_PORTAL_ABERTO}
                         subtitulo="do Portal do Parceiro (Financeiro) — ficam salvos para este período">
          <Lancamento key={`${dados.chave}-${dados.periodo.inicio}`} dados={dados} onSalvo={onAtualizar} />
        </BlocoRecolhivel>
      )}
    </div>
  );
}
