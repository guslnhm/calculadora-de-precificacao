import { useCallback, useEffect, useState } from "react";
import { diaApi } from "../../services/api";
import { cor, inteiro, minutos, percentual, reais, vazio } from "./fmt";

// Visão do dia (ontem por padrão): a carteira do dia e o dia de uma loja. Recordes sempre em dourado com troféu.

const OURO = { fundo: "var(--rz-tint-amarelo)", borda: "#E3A72A", selo: "#F4B83F", texto: "#3D2A05", suave: "#6E4C07" };
const VERDE = "#1E7148";
const VERMELHO = "#B4471A";

const DIAS = ["domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado"];
const MESES = ["janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"];

function data(iso) {
  const [a, m, d] = iso.split("-").map(Number);
  return new Date(a, m - 1, d);
}
function iso(dt) {
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`;
}
function somarDias(s, n) {
  const d = data(s);
  d.setDate(d.getDate() + n);
  return iso(d);
}
function diaSemana(s) {
  return DIAS[data(s).getDay()];
}
function rotuloDia(s) {
  const d = data(s);
  const ds = DIAS[d.getDay()];
  return `${ds.charAt(0).toUpperCase()}${ds.slice(1)}, ${d.getDate()} de ${MESES[d.getMonth()]}`;
}
const ddmm = (s) => (s ? `${s.slice(8, 10)}/${s.slice(5, 7)}` : "");

const NOMES = { FATURAMENTO: "faturamento", PEDIDOS: "pedidos", TICKET: "ticket médio", REPASSE: "repasse", MENOR_CUSTO: "custo do iFood" };

function tituloRecorde(r, dia) {
  const menor = r.indicador === "MENOR_CUSTO";
  const base = `${menor ? "Menor" : r.indicador === "PEDIDOS" ? "Mais" : "Maior"} ${NOMES[r.indicador]}`;
  if (r.tipo === "HISTORICO") return `${base} da história`;
  if (r.tipo === "DIA_SEMANA") return `${base} ${["sábado", "domingo"].includes(diaSemana(dia)) ? "num" : "numa"} ${diaSemana(dia)}`;
  return `${base} desde a alteração de cardápio`;
}
function seloRecorde(r, dia) {
  if (r.tipo === "HISTORICO") return "Histórico";
  if (r.tipo === "DIA_SEMANA") return diaSemana(dia).charAt(0).toUpperCase() + diaSemana(dia).slice(1);
  return "Cardápio novo";
}
function valorRecorde(r) {
  if (r.indicador === "PEDIDOS") return inteiro(r.valor);
  if (r.indicador === "MENOR_CUSTO") return percentual(r.valor);
  return reais(r.valor);
}
function anteriorRecorde(r) {
  const v = r.indicador === "PEDIDOS" ? inteiro(r.anterior) : r.indicador === "MENOR_CUSTO" ? percentual(r.anterior)
    : reais(r.anterior);
  return `antes: ${v} em ${ddmm(r.dataAnterior)}${r.tipo === "CARDAPIO" && r.alteracao ? ` · cardápio de ${ddmm(r.alteracao)}` : ""}`;
}

function Trofeu({ tamanho = 18, cor: c = OURO.texto }) {
  return (
    <svg width={tamanho} height={tamanho} viewBox="0 0 24 24" fill="none" stroke={c} strokeWidth="2.2" strokeLinecap="round"
         strokeLinejoin="round" aria-hidden="true" style={{ flex: "none" }}>
      <path d="M8 21h8M12 17v4M7 4h10v4a5 5 0 0 1-10 0V4z" />
      <path d="M17 5h3v2a3 3 0 0 1-3 3M7 5H4v2a3 3 0 0 0 3 3" />
    </svg>
  );
}

function SeloOuro({ children }) {
  return (
    <span style={{ display: "inline-flex", alignItems: "center", gap: 4, background: OURO.selo, color: OURO.texto, borderRadius: 999,
                   padding: "3px 9px", fontSize: 11, fontWeight: 800, letterSpacing: ".03em", textTransform: "uppercase", whiteSpace: "nowrap" }}>
      {children}
    </span>
  );
}

function Variacao({ v, inverso = false }) {
  if (vazio(v)) return <span style={{ fontSize: 12, color: cor.textoSuave }}>sem comparação</span>;
  const n = Number(v);
  const bom = inverso ? n < 0 : n > 0;
  const zero = Math.abs(n) < 0.0005;
  return (
    <span style={{ background: zero ? "var(--rz-campo)" : bom ? "var(--rz-tint-verde)" : "#FBE7DD", color: zero ? cor.textoSuave : bom ? VERDE : VERMELHO,
                   borderRadius: 999, padding: "2px 8px", fontSize: 12, fontWeight: 700, whiteSpace: "nowrap" }}>
      {zero ? "=" : n > 0 ? "▲" : "▼"} {percentual(Math.abs(n))}
    </span>
  );
}

const card = { background: cor.card, border: `1px solid ${cor.borda}`, borderRadius: 16, padding: 16 };
const rotulo = { fontSize: 12, fontWeight: 600, color: cor.textoSuave, textTransform: "uppercase", letterSpacing: ".04em", margin: 0 };
const h2 = { margin: 0, fontSize: 17, fontWeight: 700 };

function Mini({ valores }) {
  const vs = valores.map((v) => (vazio(v) ? null : Number(v)));
  const ok = vs.filter((v) => v !== null);
  if (ok.length < 2) return null;
  const min = Math.min(...ok), max = Math.max(...ok);
  const y = (v) => 26 - ((v - min) / (max - min || 1)) * 22;
  const pts = vs.map((v, i) => (v === null ? null : `${(i * 140) / (vs.length - 1)},${y(v)}`)).filter(Boolean).join(" ");
  const ult = vs[vs.length - 1];
  return (
    <svg width="100%" height="30" viewBox="0 0 140 30" preserveAspectRatio="none" style={{ marginTop: 8 }} aria-hidden="true">
      <polyline fill="none" stroke={cor.marca} strokeWidth="2.5" points={pts} />
      {ult !== null && <circle cx="140" cy={y(ult)} r="3" fill={cor.destaque} />}
    </svg>
  );
}

// ------------------------------------------------------------------ uma loja

/** O iFood ainda está liberando os números do dia: avisa para não ler os números como definitivos. */
function AvisoChegando({ lojas }) {
  return (
    <section style={{ background: "#FFF6E0", border: "1px solid #F0D48A", borderRadius: 12, padding: "10px 14px",
                      fontSize: 13, color: "#6B4E00", lineHeight: 1.45 }}>
      <b>O iFood ainda está liberando os números deste dia.</b>{" "}
      {lojas
        ? `${lojas.length} ${lojas.length === 1 ? "loja ainda está" : "lojas ainda estão"} com pedidos faltando (${lojas.slice(0, 6).join(", ")}${lojas.length > 6 ? "…" : ""}). `
        : "Alguns pedidos ainda não apareceram. "}
      O site busca de novo de hora em hora até completar.
    </section>
  );
}

function DiaLoja({ d, mobile }) {
  const a = d.atual || {};
  const sem = (d.comparacoes || []).find((c) => c.id === "SEMANA");
  const recs = d.recordes || [];
  const recPor = Object.fromEntries(recs.map((r) => [r.indicador, r]));
  const serie = d.serie || [];
  const cartoes = [
    { id: "FATURAMENTO", rot: "Faturamento", valor: reais(a.faturamento), v: sem?.varFaturamento, s: serie.map((x) => x.faturamento) },
    { id: "PEDIDOS", rot: "Pedidos", valor: inteiro(a.pedidos), v: sem?.varPedidos, s: serie.map((x) => x.pedidos) },
    { id: "TICKET", rot: "Ticket médio", valor: reais(a.ticket), v: sem?.varTicket, s: serie.map((x) => x.ticket) },
    { id: "REPASSE", rot: "Repasse", valor: reais(a.repasse), v: sem?.varRepasse, s: serie.map((x) => x.repasse) },
  ];
  const ds = diaSemana(d.dia);

  return (
    <div style={{ display: "grid", gap: 14, gridTemplateColumns: "minmax(0, 1fr)" }}>
      {d.aindaChegando && <AvisoChegando />}
      {d.resumo && (
        <section style={{ background: cor.destaque, color: "#fff", borderRadius: 16, padding: "16px 18px" }}>
          <p style={{ margin: 0, fontSize: 16, lineHeight: 1.45, fontWeight: 500 }}>{d.resumo}</p>
        </section>
      )}

      {recs.length > 0 && (
        <section style={{ background: OURO.fundo, border: `2px solid ${OURO.borda}`, borderRadius: 16, padding: 16 }}>
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <div style={{ width: 44, height: 44, borderRadius: 12, background: OURO.selo, display: "flex", alignItems: "center", justifyContent: "center", flex: "none" }}>
              <Trofeu tamanho={26} />
            </div>
            <div>
              <h2 style={{ ...h2, fontSize: 18, fontWeight: 800 }}>{recs.length === 1 ? "1 recorde" : `${recs.length} recordes`} {d.dia === d.ontem ? "ontem" : "neste dia"}!</h2>
              <p style={{ margin: "1px 0 0", fontSize: 13 }}>Nunca a loja tinha chegado tão longe nesses números</p>
            </div>
          </div>
          <div style={{ display: "grid", gap: 8, marginTop: 12 }}>
            {recs.map((r) => (
              <div key={r.indicador} style={{ background: cor.card, borderRadius: 12, padding: "10px 12px", display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                <div>
                  <p style={{ margin: 0, fontSize: 14, fontWeight: 700 }}>{tituloRecorde(r, d.dia)}</p>
                  <p style={{ margin: "1px 0 0", fontSize: 12, color: cor.textoSuave }}>{valorRecorde(r)} · {anteriorRecorde(r)}</p>
                </div>
                <SeloOuro>{seloRecorde(r, d.dia)}</SeloOuro>
              </div>
            ))}
          </div>
        </section>
      )}

      <section style={{ display: "grid", gridTemplateColumns: `repeat(${mobile ? 2 : 4}, minmax(0, 1fr))`, gap: 10 }}>
        {cartoes.map((c) => {
          const r = recPor[c.id];
          return (
            <div key={c.id} style={{ ...card, padding: 14, ...(r ? { border: `2px solid ${OURO.borda}`, boxShadow: "0 0 0 4px #FDF0CC" } : {}) }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 4 }}>
                <p style={rotulo}>{c.rot}</p>
                {r && <Trofeu tamanho={18} cor="#B07A0A" />}
              </div>
              <p style={{ margin: "6px 0 4px", fontSize: 24, fontWeight: 800 }}>{c.valor}</p>
              {r ? <SeloOuro>Recorde {seloRecorde(r, d.dia) === "Histórico" ? "histórico" : seloRecorde(r, d.dia) === "Cardápio novo" ? "do cardápio" : `de ${ds}`}</SeloOuro>
                 : <Variacao v={c.v} />}
              <Mini valores={c.s} />
            </div>
          );
        })}
      </section>
      <p style={{ margin: "-4px 2px 0", fontSize: 12, color: cor.textoSuave }}>
        % contra {["sábado", "domingo"].includes(ds) ? "o" : "a"} {ds} anterior{sem?.data ? ` (${ddmm(sem.data)})` : ""}. Linha: as últimas 8 vezes. Contorno dourado = recorde.
      </p>

      {(d.comparacoes || []).length > 0 && (
        <section style={card}>
          <h2 style={{ ...h2, marginBottom: 12 }}>Faturamento comparado</h2>
          <div style={{ display: "grid", gap: 12 }}>
            {d.comparacoes.map((c) => (
              <div key={c.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                <div>
                  <p style={{ margin: 0, fontSize: 14, fontWeight: 600 }}>{c.id === "MEDIA4" ? `${c.rotulo} (${ds}s)` : `${c.rotulo} (mesmo dia da semana)`}</p>
                  <p style={{ margin: 0, fontSize: 12, color: cor.textoSuave }}>{c.data ? `${ddmm(c.data)}${c.id === "ANO" ? `/${c.data.slice(0, 4)}` : ""} · ` : ""}{reais(c.faturamento)}</p>
                </div>
                <Variacao v={c.varFaturamento} />
              </div>
            ))}
          </div>
        </section>
      )}

      {d.custo ? <CustoDia c={d.custo} mes={d.custoMes} recorde={recPor.MENOR_CUSTO} detalhe={d.detalheCusto} /> : (
        <section style={card}>
          <h2 style={h2}>Custo do iFood</h2>
          <p style={{ margin: "6px 0 0", fontSize: 13, color: cor.textoSuave }}>As vendas deste dia ainda não chegaram da API financeira do iFood (a coleta roda às 07:15).</p>
        </section>
      )}

      {(d.porHora || []).length > 0 && <PorHora horas={d.porHora} ds={ds} />}

      <section style={card}>
        <h2 style={{ ...h2, marginBottom: 12 }}>Operação</h2>
        <div style={{ display: "grid", gridTemplateColumns: `repeat(${mobile ? 2 : 4}, minmax(0, 1fr))`, gap: 10 }}>
          <Indicador rot="Cancelamentos" valor={inteiro(a.cancelados)}
                     extra={a.pedidos ? percentual((a.cancelados || 0) / (a.pedidos + (a.cancelados || 0))) : null}
                     ok={!a.pedidos || (a.cancelados || 0) / (a.pedidos + (a.cancelados || 0)) <= 0.05} />
          <Indicador rot="Loja fechada" valor={minutos(d.minutosFechada || 0)} ok={(d.minutosFechada || 0) < 30}
                     aviso="no horário de funcionamento" />
          <Indicador rot="Tempo de entrega" valor={vazio(a.tempoEntrega) ? "—" : `${Math.round(a.tempoEntrega)} min`}
                     ok={vazio(a.tempoEntrega) || a.tempoEntrega <= 35} aviso="acima de 35 min" />
          <Indicador rot="Clientes novos" valor={inteiro(a.novosClientes)}
                     extra={a.pedidos && !vazio(a.novosClientes) ? percentual(a.novosClientes / a.pedidos, 0) : null} ok />
        </div>
      </section>

      {d.mes && <MesAteAgora m={d.mes} dia={d.dia} />}
    </div>
  );
}

function Indicador({ rot, valor, extra, ok, aviso }) {
  return (
    <div style={{ background: ok ? "var(--rz-tint-verde)" : "var(--rz-tint-amarelo)", borderRadius: 12, padding: 12 }}>
      <p style={{ margin: 0, fontSize: 12, fontWeight: 600 }}>{rot}</p>
      <p style={{ margin: "4px 0 0", fontSize: 20, fontWeight: 800 }}>{valor}{extra && <span style={{ fontSize: 13, fontWeight: 600 }}> · {extra}</span>}</p>
      {!ok && aviso && <p style={{ margin: "2px 0 0", fontSize: 11 }}>{aviso}</p>}
    </div>
  );
}

function CustoDia({ c, mes, recorde, detalhe }) {
  const dt = detalhe || {};
  const pct = (v) => percentual(Math.abs(Number(v) || 0) / (Number(c.bruto) || 1));
  const n = (v) => Number(v) || 0;
  const linhas = [
    { rot: "Cupom bancado pela loja", v: c.descontoLoja, cor: cor.amareloMarca,
      nota: "Cupons e promoções que a própria loja pagou (no item ou no frete). O cliente pagou menos e a loja deixou de receber essa diferença." },
    { rot: "Comissão do iFood", v: c.comissao, cor: cor.laranja, nota: "Percentual que o iFood cobra sobre cada pedido." },
    { rot: "Taxa de pagamento", v: c.taxaPagamento, cor: cor.laranja, nota: "Taxa da transação quando o cliente paga online pelo iFood." },
    { rot: "Outros e ajustes", v: c.outros, cor: cor.laranja, nota: "Pequenos créditos ou débitos do iFood nos pedidos (estorno de taxa, ajustes)." },
  ];
  const bruto = n(c.bruto) || 1;
  const alto = Number(c.custo) > 0.35;
  const recebido = n(dt.recebidoNaLoja);
  const cancPagos = n(dt.canceladosPagos);
  const foraDoCusto = [
    { rot: "Cupom bancado pelo iFood", v: dt.descontoIfood, nota: "O cliente pagou menos, mas o iFood cobre a diferença: a loja recebe como se fosse preço cheio." },
    { rot: "Taxa de entrega (entrega do iFood)", v: dt.entregaIfood, nota: "O cliente paga ao iFood pela entrega; não é receita nem custo da loja." },
    { rot: "Taxa de serviço", v: dt.taxaServico, nota: "Paga pelo cliente ao iFood." },
  ].filter((x) => n(x.v) >= 0.005);
  let acumulado = 0;
  return (
    <section style={{ ...card, ...(recorde ? { border: `2px solid ${OURO.borda}` } : {}) }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 10 }}>
        <div>
          <h2 style={h2}>Custo do iFood</h2>
          <p style={{ margin: "2px 0 0", fontSize: 13, color: cor.textoSuave }}>Do valor dos itens vendidos, quanto não ficou com a loja</p>
          {recorde && <div style={{ marginTop: 6 }}><SeloOuro><Trofeu tamanho={12} /> Menor custo {recorde.tipo === "HISTORICO" ? "da história" : "recorde"}</SeloOuro></div>}
        </div>
        <div style={{ textAlign: "right" }}>
          <p style={{ margin: 0, fontSize: 28, fontWeight: 800, color: alto ? VERMELHO : VERDE }}>{percentual(c.custo)}</p>
          {!vazio(mes) && <p style={{ margin: 0, fontSize: 12, color: cor.textoSuave }}>média do mês: {percentual(mes)}</p>}
        </div>
      </div>
      <div style={{ position: "relative", height: 10, background: "var(--rz-campo)", border: `1px solid ${cor.borda}`, borderRadius: 999, margin: "14px 0 4px" }}>
        <div style={{ width: `${Math.min(100, (Number(c.custo) / 0.5) * 100)}%`, height: "100%", background: alto ? cor.laranja : cor.marca, borderRadius: 999 }} />
        <div style={{ position: "absolute", left: "70%", top: -5, width: 2, height: 18, background: VERMELHO }} title="limite de 35%" />
      </div>
      <div style={{ position: "relative", height: 14, fontSize: 11, color: cor.textoSuave }}>
        <span style={{ position: "absolute", left: 0 }}>0%</span>
        <span style={{ position: "absolute", left: "70%", transform: "translateX(-50%)" }}>limite 35%</span>
        <span style={{ position: "absolute", right: 0 }}>50%</span>
      </div>

      <h3 style={{ margin: "18px 0 8px", fontSize: 14, fontWeight: 700 }}>Como chegamos no repasse</h3>
      <div style={{ display: "grid", gap: 10, fontSize: 13 }}>
        <LinhaCascata rot="Valor dos itens" valor={reais(c.bruto)} largura={100} esquerda={0} corBarra={cor.marrom} forte
                      nota={`Preço cheio dos itens vendidos, sem nenhum desconto (${inteiro(c.comValor)} pedidos)${n(dt.entregaPropria) >= 0.005 ? `, mais ${reais(dt.entregaPropria)} de taxa de entrega dos pedidos com entrega própria` : ""}. É a base do custo.`} />
        {linhas.map((l) => {
          const v = n(l.v);
          const larg = (Math.abs(v) / bruto) * 100;
          const esq = v < 0 ? 100 - acumulado - larg : 100 - acumulado;
          acumulado += v < 0 ? larg : -larg;
          if (Math.abs(v) < 0.005) return null;
          return <LinhaCascata key={l.rot} rot={l.rot} valor={`${v < 0 ? "−" : "+"} ${reais(Math.abs(v))}`} pct={pct(v)} nota={l.nota}
                               largura={larg} esquerda={Math.max(0, esq)} corBarra={v < 0 ? l.cor : VERDE} />;
        })}
        <div style={{ borderTop: `1px solid ${cor.borda}`, paddingTop: 10 }}>
          <LinhaCascata rot="Repasse" valor={reais(c.repasse)} largura={(n(c.repasse) / bruto) * 100} esquerda={0} corBarra={cor.destaque} forte
                        pct={percentual(n(c.repasse) / bruto)}
                        nota={`O que fica com a loja: o depósito do iFood${recebido >= 0.005 ? ` mais ${reais(recebido)} que o cliente pagou direto à loja (${inteiro(dt.pedidosPagosNaLoja)} ${n(dt.pedidosPagosNaLoja) === 1 ? "pedido" : "pedidos"} de vale-refeição, dinheiro ou maquininha; nesses o iFood cobra as taxas do saldo)` : ""}${cancPagos >= 0.005 ? `, e ${reais(cancPagos)} de ${inteiro(dt.pedidosCanceladosPagos)} pedido(s) cancelado(s) que o iFood pagou` : ""}.`} />
        </div>
      </div>
      <p style={{ margin: "12px 0 0", fontSize: 12.5, background: cor.campo, borderRadius: 8, padding: "8px 10px" }}>
        <b>Custo = 1 − repasse ÷ valor dos itens</b> = 1 − {reais(c.repasse)} ÷ {reais(c.bruto)} = <b>{percentual(c.custo)}</b>.
        A base é o valor dos itens, não o faturamento: o faturamento soma a entrega paga pelo cliente e já desconta o cupom da loja.
      </p>

      {foraDoCusto.length > 0 && (
        <>
          <h3 style={{ margin: "18px 0 8px", fontSize: 14, fontWeight: 700 }}>Passou pelos pedidos, mas não é custo da loja</h3>
          <div style={{ display: "grid", gap: 8, fontSize: 13 }}>
            {foraDoCusto.map((x) => (
              <div key={x.rot} style={{ display: "grid", gridTemplateColumns: "minmax(0, 1fr) auto", gap: 8 }}>
                <div><span>{x.rot}</span><p style={{ margin: "1px 0 0", fontSize: 11.5, color: cor.textoSuave }}>{x.nota}</p></div>
                <span style={{ whiteSpace: "nowrap" }}>{reais(x.v)}</span>
              </div>
            ))}
          </div>
        </>
      )}

      <PedidoAPedido pedidos={dt.pedidos || []} />

      <p style={{ margin: "12px 0 0", fontSize: 12, color: cor.textoSuave }}>
        Fonte: API financeira do iFood, {Number(c.comValor) < Number(c.pedidos) ? `${inteiro(c.comValor)} de ${inteiro(c.pedidos)}` : inteiro(c.comValor)} pedidos
        {Number(c.comValor) < Number(c.pedidos) ? " (os outros o iFood ainda não fechou e ficam fora da conta)" : ""}.
        Não entram no custo do dia: anúncios, mensalidade do plano e taxa de antecipação (estão nos custos da semana e do mês).
      </p>
    </section>
  );
}

/** Percentual da cobrança: o do iFood (sobre a base dele) ou, sem ele, sobre o valor dos itens. */
function Base({ pct, base, valor, itens }) {
  const v = Math.abs(Number(valor) || 0);
  if (v < 0.005) return null;
  const txt = !vazio(pct) && !vazio(base)
    ? `${percentual(pct)} de ${reais(base)}`
    : Number(itens) > 0 ? `${percentual(v / Number(itens))} dos itens` : null;
  return txt ? <div style={{ fontSize: 11, color: cor.textoSuave, fontWeight: 400 }}>{txt}</div> : null;
}

/** Lista dos pedidos do dia com a conta de cada um. */
function PedidoAPedido({ pedidos }) {
  const [aberto, setAberto] = useState(false);
  if (!pedidos.length) return null;
  const n = (v) => Number(v) || 0;
  const neg = (v) => (n(v) === 0 ? "—" : `− ${reais(Math.abs(n(v)))}`);
  return (
    <div style={{ marginTop: 16 }}>
      <button type="button" onClick={() => setAberto(!aberto)}
              style={{ background: "none", border: `1px solid ${cor.borda}`, borderRadius: 8, padding: "6px 10px", cursor: "pointer", fontSize: 13, color: cor.texto }}>
        {aberto ? "▾" : "▸"} Ver pedido a pedido ({pedidos.length})
      </button>
      {aberto && (
        <div style={{ overflowX: "auto", marginTop: 10 }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead>
              <tr>{["Pedido", "Hora", "Pagamento", "Itens", "Cupom loja", "Comissão", "Taxa pag.", "Ajustes", "Repasse", "Custo"].map((h, i) => (
                <th key={h} style={{ ...th, textAlign: i < 3 ? "left" : "right", padding: "8px 8px" }}>{h}</th>))}</tr>
            </thead>
            <tbody>
              {pedidos.map((p, i) => (
                <tr key={i} style={{ color: p.cancelado ? cor.textoSuave : undefined }}>
                  <td style={{ ...td, textAlign: "left", padding: "8px" }}>#{p.pedido}</td>
                  <td style={{ ...td, textAlign: "left", padding: "8px" }}>{p.hora || "—"}</td>
                  <td style={{ ...td, textAlign: "left", padding: "8px" }}>
                    {p.cancelado ? "Cancelado" : p.pagoNaLoja ? "Pago à loja" : "Pago ao iFood"}
                    {!p.cancelado && !p.entregaIfood ? " · entrega própria" : ""}
                  </td>
                  {p.cancelado || !p.comValor ? (
                    <td colSpan={7} style={{ ...td, padding: "8px", textAlign: "left" }}>
                      {p.cancelado ? (n(p.repasse) > 0 ? `O iFood pagou ${reais(p.repasse)} por este cancelado (entra só no repasse)` : "Não entra na conta")
                        : "O iFood ainda não fechou este pedido (fica fora da conta)"}
                    </td>
                  ) : (
                    <>
                      <td style={{ ...td, padding: "8px" }}>{reais(n(p.itens) + n(p.entregaPropria))}</td>
                      <td style={{ ...td, padding: "8px" }}>{neg(p.descontoLoja)}</td>
                      <td style={{ ...td, padding: "8px" }}>{neg(p.comissao)}<Base pct={p.comissaoPct} base={p.comissaoBase} valor={p.comissao} itens={p.itens} /></td>
                      <td style={{ ...td, padding: "8px" }}>{neg(p.taxaPagamento)}<Base pct={p.taxaPagamentoPct} base={p.taxaPagamentoBase} valor={p.taxaPagamento} itens={p.itens} /></td>
                      <td style={{ ...td, padding: "8px" }}>{Math.abs(n(p.ajustes)) < 0.005 ? "—" : `${n(p.ajustes) < 0 ? "−" : "+"} ${reais(Math.abs(n(p.ajustes)))}`}</td>
                      <td style={{ ...td, padding: "8px", fontWeight: 700 }}>{reais(p.repasse)}</td>
                      <td style={{ ...td, padding: "8px" }}>{percentual(p.custo)}</td>
                    </>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
          <p style={{ margin: "6px 0 0", fontSize: 11.5, color: cor.textoSuave }}>
            Em cada pedido: repasse = itens − cupom da loja − comissão − taxa de pagamento ± ajustes. O percentual embaixo da
            comissão e da taxa é o que o iFood cobrou, sobre a base dele (itens − cupom da loja no item). "Pago à loja" é vale-refeição,
            dinheiro ou maquininha: o cliente pagou direto à loja e o iFood cobrou as taxas do saldo; a conta dá o mesmo resultado.
          </p>
        </div>
      )}
    </div>
  );
}

function LinhaCascata({ rot, valor, largura, esquerda, corBarra, forte, pct, nota }) {
  return (
    <div>
      <div style={{ display: "grid", gridTemplateColumns: "150px minmax(0, 1fr) 110px", alignItems: "center", gap: 8 }}>
        <span style={{ fontWeight: forte ? 700 : 400 }}>{rot}</span>
        <div style={{ position: "relative", height: 16 }}>
          <div style={{ position: "absolute", left: `${esquerda}%`, width: `${Math.max(0.8, Math.min(100, largura))}%`, height: 16, background: corBarra, borderRadius: 4 }} />
        </div>
        <span style={{ textAlign: "right", fontWeight: forte ? 800 : 400, whiteSpace: "nowrap" }}>
          {valor}{pct ? <span style={{ fontWeight: 400, fontSize: 11.5, color: cor.textoSuave }}> · {pct}</span> : null}
        </span>
      </div>
      {nota && <p style={{ margin: "2px 0 0", fontSize: 11.5, color: cor.textoSuave, lineHeight: 1.4 }}>{nota}</p>}
    </div>
  );
}

function PorHora({ horas, ds }) {
  const max = Math.max(1, ...horas.flatMap((h) => [h.pedidos, h.semanaPassada]));
  const larg = 330 / horas.length;
  const pico = horas.reduce((m, h) => (h.pedidos > m.pedidos ? h : m), horas[0]);
  return (
    <section style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", flexWrap: "wrap", gap: 6 }}>
        <h2 style={h2}>Pedidos por hora</h2>
        <div style={{ display: "flex", gap: 10, fontSize: 12, color: cor.textoSuave }}>
          <span style={{ display: "flex", alignItems: "center", gap: 4 }}><i style={{ width: 10, height: 10, borderRadius: 3, background: cor.destaque, display: "inline-block" }} />este dia</span>
          <span style={{ display: "flex", alignItems: "center", gap: 4 }}><i style={{ width: 10, height: 10, borderRadius: 3, background: "#D8CEC4", display: "inline-block" }} />{ds} anterior</span>
        </div>
      </div>
      <svg width="100%" height="160" viewBox="0 0 330 160" style={{ marginTop: 12 }} role="img"
           aria-label={`Pedidos por hora; pico às ${pico.hora}h com ${pico.pedidos} pedidos`}>
        {horas.map((h, i) => {
          const x = i * larg;
          const w = Math.max(2, larg / 2 - 1.5);
          const hs = (h.semanaPassada / max) * 110;
          const hp = (h.pedidos / max) * 110;
          return (
            <g key={h.hora}>
              <rect x={x + 1} y={130 - hs} width={w} height={hs} fill="#D8CEC4" />
              <rect x={x + 1 + w + 1} y={130 - hp} width={w} height={hp} fill={cor.destaque} />
              {(i % 2 === 0 || horas.length <= 8) && <text x={x + 1} y="146" fontSize="10" fill="currentColor" opacity=".7">{h.hora}h</text>}
            </g>
          );
        })}
        <line x1="0" y1="130" x2="330" y2="130" stroke={cor.borda} />
        <text x={Math.min(260, horas.indexOf(pico) * larg)} y={Math.max(12, 130 - (pico.pedidos / max) * 110 - 6)} fontSize="11" fontWeight="700" fill={cor.destaque}>
          {pico.hora}h: {pico.pedidos}
        </text>
      </svg>
    </section>
  );
}

function MesAteAgora({ m, dia }) {
  const mesNome = MESES[data(dia).getMonth()];
  const mesAnt = MESES[(data(dia).getMonth() + 11) % 12];
  return (
    <section style={card}>
      <h2 style={h2}>{mesNome.charAt(0).toUpperCase() + mesNome.slice(1)} até agora</h2>
      <p style={{ margin: "2px 0 12px", fontSize: 13, color: cor.textoSuave }}>1 a {m.dias} de {mesNome}, contra o mesmo trecho de {mesAnt}</p>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-end", gap: 8 }}>
        <p style={{ margin: 0, fontSize: 26, fontWeight: 800 }}>{reais(m.acumulado)}</p>
        <Variacao v={m.variacao} />
      </div>
      {!vazio(m.anterior) && <p style={{ margin: "2px 0 0", fontSize: 13, color: cor.textoSuave }}>{mesAnt.charAt(0).toUpperCase() + mesAnt.slice(1)} no mesmo período: {reais(m.anterior)}</p>}
      <div style={{ height: 10, background: "var(--rz-campo)", border: `1px solid ${cor.borda}`, borderRadius: 999, margin: "14px 0 6px" }}>
        <div style={{ width: `${(m.dias / m.diasNoMes) * 100}%`, height: "100%", background: cor.destaque, borderRadius: 999 }} />
      </div>
      <div style={{ display: "flex", justifyContent: "space-between", fontSize: 12, color: cor.textoSuave, gap: 8, flexWrap: "wrap" }}>
        <span>{m.dias} de {m.diasNoMes} dias</span>
        <span>Projeção do mês: <b style={{ color: cor.texto }}>{reais(m.projecao)}</b></span>
      </div>
    </section>
  );
}

// ------------------------------------------------------------------ carteira

const ALERTAS = { QUEDA: "queda forte", CUSTO: "custo alto", FECHADA: "loja fechada", CANCELAMENTOS: "cancelamentos" };

function CarteiraDia({ d, onAbrir, mobile }) {
  const t = d.totais || {};
  const linhas = d.linhas || [];
  const [ordem, setOrdem] = useState("queda");
  const [busca, setBusca] = useState("");
  const atencao = linhas.filter((l) => l.alertas.length > 0);
  const destaques = linhas.filter((l) => l.recordes.length > 0);
  const ordenadas = [...linhas]
    .filter((l) => !busca || l.nome.toLowerCase().includes(busca.toLowerCase()))
    .sort((a, b) => {
      if (ordem === "custo") return (Number(b.custo) || 0) - (Number(a.custo) || 0);
      const va = vazio(a.varFaturamento) ? null : Number(a.varFaturamento);
      const vb = vazio(b.varFaturamento) ? null : Number(b.varFaturamento);
      if (va === null) return 1;
      if (vb === null) return -1;
      return ordem === "alta" ? vb - va : va - vb;
    });
  const porInd = t.recordesPorIndicador || {};

  const chegando = t.lojasChegando || [];
  return (
    <div style={{ display: "grid", gap: 14, gridTemplateColumns: "minmax(0, 1fr)" }}>
      {chegando.length > 0 && <AvisoChegando lojas={chegando} />}
      <section style={{ display: "grid", gridTemplateColumns: `repeat(${mobile ? 2 : 4}, minmax(0, 1fr))`, gap: 10 }}>
        <div style={card}><p style={rotulo}>Faturamento</p><p style={{ margin: "8px 0 4px", fontSize: 24, fontWeight: 800 }}>{reais(t.faturamento, true)}</p><Variacao v={t.varFaturamento} /></div>
        <div style={card}><p style={rotulo}>Pedidos</p><p style={{ margin: "8px 0 4px", fontSize: 24, fontWeight: 800 }}>{inteiro(t.pedidos)}</p><Variacao v={t.varPedidos} /></div>
        <div style={card}><p style={rotulo}>Custo médio do iFood</p><p style={{ margin: "8px 0 4px", fontSize: 24, fontWeight: 800 }}>{percentual(t.custo)}</p>
          <span style={{ fontSize: 13, color: cor.textoSuave }}>{t.custoAlto} {t.custoAlto === 1 ? "loja" : "lojas"} acima de 35%</span></div>
        <div style={card}><p style={rotulo}>Lojas</p><p style={{ margin: "8px 0 6px", fontSize: 24, fontWeight: 800 }}>{t.lojas}</p>
          {t.cresceram + t.cairam > 0 && (
            <div style={{ display: "flex", height: 10, borderRadius: 999, overflow: "hidden" }}>
              <div style={{ width: `${(t.cresceram / (t.cresceram + t.cairam)) * 100}%`, background: VERDE }} />
              <div style={{ flex: 1, background: cor.laranja }} />
            </div>
          )}
          <p style={{ margin: "6px 0 0", fontSize: 13 }}><b style={{ color: VERDE }}>{t.cresceram} cresceram</b> · <b style={{ color: VERMELHO }}>{t.cairam} caíram</b></p></div>
      </section>

      {t.lojasComRecorde > 0 && (
        <section style={{ background: OURO.fundo, border: `2px solid ${OURO.borda}`, borderRadius: 16, padding: "16px 18px", display: "flex", flexWrap: "wrap", alignItems: "center", gap: 16 }}>
          <div style={{ display: "flex", alignItems: "center", gap: 12, flex: "1 1 260px" }}>
            <div style={{ width: 48, height: 48, borderRadius: 12, background: OURO.selo, display: "flex", alignItems: "center", justifyContent: "center", flex: "none" }}><Trofeu tamanho={28} /></div>
            <div>
              <h2 style={{ ...h2, fontSize: 20, fontWeight: 800 }}>{t.lojasComRecorde} {t.lojasComRecorde === 1 ? "loja bateu" : "lojas bateram"} recorde</h2>
              <p style={{ margin: "2px 0 0", fontSize: 13 }}>{t.recordes} {t.recordes === 1 ? "recorde" : "recordes"} no total · bom momento para parabenizar os mentorados</p>
            </div>
          </div>
          <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
            {Object.entries(porInd).map(([k, n]) => (
              <span key={k} style={{ background: cor.card, borderRadius: 10, padding: "8px 12px", fontSize: 13 }}>
                <b>{k === "MENOR_CUSTO" ? "Menor custo" : NOMES[k].charAt(0).toUpperCase() + NOMES[k].slice(1)}</b> · {n}
              </span>
            ))}
          </div>
        </section>
      )}

      {(atencao.length > 0 || destaques.length > 0) && (
        <section style={{ display: "grid", gridTemplateColumns: mobile ? "minmax(0, 1fr)" : "repeat(2, minmax(0, 1fr))", gap: 10 }}>
          <div style={{ ...card, borderColor: "#F2C9B4" }}>
            <h2 style={{ ...h2, color: VERMELHO, marginBottom: 10 }}>Precisam de atenção</h2>
            {atencao.length === 0 && <p style={{ margin: 0, fontSize: 14, color: cor.textoSuave }}>Nenhuma loja com alerta.</p>}
            <div style={{ display: "grid", gap: 10, fontSize: 14 }}>
              {atencao.slice(0, 6).map((l) => (
                <button key={l.chave} onClick={() => onAbrir(l.chave)} style={linhaBotao}>
                  <span><b>{l.nome}</b> · {l.alertas.map((a) => ALERTAS[a]).join(", ")}</span>
                  {l.alertas.includes("QUEDA") ? <Variacao v={l.varFaturamento} />
                    : l.alertas.includes("CUSTO") ? <span style={chipRuim}>{percentual(l.custo)}</span>
                    : l.alertas.includes("FECHADA") ? <span style={chipRuim}>{minutos(l.minutosFechada)}</span>
                    : <span style={chipRuim}>{inteiro(l.cancelados)} canc.</span>}
                </button>
              ))}
            </div>
          </div>
          <div style={{ ...card, borderColor: OURO.borda }}>
            <h2 style={{ ...h2, color: "#7A5608", marginBottom: 10 }}>Recordes</h2>
            {destaques.length === 0 && <p style={{ margin: 0, fontSize: 14, color: cor.textoSuave }}>Nenhum recorde neste dia.</p>}
            <div style={{ display: "grid", gap: 10, fontSize: 14 }}>
              {destaques.slice(0, 6).map((l) => (
                <button key={l.chave} onClick={() => onAbrir(l.chave)} style={linhaBotao}>
                  <span><b>{l.nome}</b> · {tituloRecorde(l.recordes[0], d.dia).toLowerCase()}{l.recordes.length > 1 ? ` e mais ${l.recordes.length - 1}` : ""}</span>
                  <SeloOuro><Trofeu tamanho={12} /> {l.recordes.length}</SeloOuro>
                </button>
              ))}
            </div>
          </div>
        </section>
      )}

      <section style={{ ...card, padding: 0 }}>
        <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "center", gap: 10, padding: "14px 16px" }}>
          <h2 style={h2}>Todas as lojas</h2>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <label style={{ display: "flex", alignItems: "center", gap: 6, fontSize: 13, color: cor.textoSuave }}>Ordenar
              <select value={ordem} onChange={(e) => setOrdem(e.target.value)} style={campoSel}>
                <option value="queda">Maior queda</option><option value="alta">Maior alta</option><option value="custo">Custo do iFood</option>
              </select>
            </label>
            <input aria-label="Buscar loja" placeholder="Buscar loja" value={busca} onChange={(e) => setBusca(e.target.value)} style={{ ...campoSel, width: 180 }} />
          </div>
        </div>
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr>{["Loja", "Faturamento", "vs semana passada", "Pedidos", "Ticket", "Custo iFood", "Repasse", ""].map((h, i) => (
                <th key={h || i} style={{ ...th, textAlign: i === 0 ? "left" : "right" }}>{h}</th>))}</tr>
            </thead>
            <tbody>
              {ordenadas.map((l) => (
                <tr key={l.chave} onClick={() => onAbrir(l.chave)} style={{ cursor: "pointer", background: l.recordes.length ? "#FFFBF0" : undefined,
                                                                             color: l.recordes.length ? "#2A2019" : undefined }}>
                  <td style={{ ...td, textAlign: "left", fontWeight: 600 }}>{l.nome}</td>
                  <td style={td}>{reais(l.faturamento)}</td>
                  <td style={td}><Variacao v={l.varFaturamento} /></td>
                  <td style={td}>{inteiro(l.pedidos)}</td>
                  <td style={td}>{reais(l.ticket)}</td>
                  <td style={{ ...td, color: Number(l.custo) > 0.35 ? VERMELHO : undefined, fontWeight: Number(l.custo) > 0.35 ? 700 : undefined }}>{percentual(l.custo)}</td>
                  <td style={td}>{reais(l.repasse)}</td>
                  <td style={{ ...td, whiteSpace: "normal", minWidth: 120, maxWidth: 170, lineHeight: 1.3 }}>
                    {l.recordes.length > 0 ? <SeloOuro><Trofeu tamanho={12} /> {l.recordes.length === 1 ? "recorde" : `${l.recordes.length} recordes`}</SeloOuro>
                      : l.alertas.length > 0 ? <span style={{ color: VERMELHO, fontSize: 13 }}>{l.alertas.map((a) => ALERTAS[a]).join(", ")}</span> : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p style={{ margin: 0, padding: "12px 16px", fontSize: 13, color: cor.textoSuave }}>{linhas.length} lojas com venda neste dia · clique numa loja para ver o dia dela</p>
      </section>
    </div>
  );
}

const linhaBotao = { display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10, background: "none", border: "none",
                     padding: 0, cursor: "pointer", textAlign: "left", color: "inherit", font: "inherit", minHeight: 32 };
const chipRuim = { background: "#FBE7DD", color: VERMELHO, borderRadius: 999, padding: "2px 8px", fontSize: 12, fontWeight: 700, whiteSpace: "nowrap" };
const campoSel = { minHeight: 38, boxSizing: "border-box", border: `1px solid ${cor.bordaCampo}`, borderRadius: 8, background: cor.campo, color: cor.texto, fontSize: 14 };
const th = { fontSize: 12, color: cor.textoSuave, fontWeight: 600, padding: "10px 12px", borderBottom: `1px solid ${cor.borda}`, whiteSpace: "nowrap" };
const td = { textAlign: "right", padding: "11px 12px", borderBottom: `1px solid ${cor.borda}`, whiteSpace: "nowrap" };

// ------------------------------------------------------------------ aba

/**
 * Aba "Ontem" do painel. Mentorado com uma loja só abre direto o dia dela; com várias, a carteira do dia dele.
 */
export default function Ontem({ mobile, mentorado }) {
  const [dia, setDia] = useState(null); // null = ontem
  const [chave, setChave] = useState(null);
  const [dados, setDados] = useState(null);
  const [carteira, setCarteira] = useState(null);
  const [carregando, setCarregando] = useState(false);
  const [erro, setErro] = useState("");

  const carregar = useCallback(async () => {
    setCarregando(true);
    setErro("");
    try {
      if (chave) {
        setDados(await diaApi.loja(chave, dia));
      } else {
        const c = await diaApi.carteira(dia);
        setCarteira(c);
        if (mentorado && c.linhas?.length === 1) setChave(c.linhas[0].chave);
      }
    } catch (e) {
      setErro(e.message);
    } finally {
      setCarregando(false);
    }
  }, [chave, dia, mentorado]);

  useEffect(() => {
    carregar();
  }, [carregar]);

  const atual = chave ? dados : carteira;
  const diaAtual = atual?.dia || dia;
  const ontem = atual?.ontem;
  const soUmaLoja = mentorado && carteira?.linhas?.length === 1;

  return (
    // uma loja: coluna de leitura centralizada; carteira: largura toda, sem estourar (tabela rola dentro do cartão)
    <div style={{ display: "grid", gap: 14, gridTemplateColumns: "minmax(0, 1fr)", minWidth: 0, width: "100%",
                  ...(chave ? { maxWidth: 760, margin: "0 auto" } : {}) }}>
      <div style={{ display: "flex", alignItems: "center", gap: 10, flexWrap: "wrap" }}>
        {chave && !soUmaLoja && (
          <button onClick={() => { setChave(null); setDados(null); }} style={{ ...navBotao, padding: "0 12px", width: "auto" }}>← {mentorado ? "Minhas lojas" : "Carteira"}</button>
        )}
        <div style={{ minWidth: 0 }}>
          <p style={{ ...rotulo, margin: 0 }}>{chave ? (dados?.nome || "…") : mentorado ? "Minhas lojas · iFood" : "Carteira · iFood"}</p>
          <h2 style={{ margin: "2px 0 0", fontSize: mobile ? 20 : 24, fontWeight: 800 }}>
            {diaAtual ? (diaAtual === ontem ? "Como foi ontem" : "Como foi o dia") : "Como foi ontem"}
          </h2>
          {diaAtual && <p style={{ margin: "2px 0 0", fontSize: 14, color: cor.textoSuave }}>{rotuloDia(diaAtual)}</p>}
        </div>
        <div style={{ marginLeft: "auto", display: "flex", gap: 8 }}>
          <button aria-label="Dia anterior" style={navBotao} disabled={!diaAtual} onClick={() => setDia(somarDias(diaAtual, -1))}>◀</button>
          <button aria-label="Próximo dia" style={navBotao} disabled={!diaAtual || !ontem || diaAtual >= ontem}
                  onClick={() => setDia(somarDias(diaAtual, 1))}>▶</button>
          {diaAtual && ontem && diaAtual !== ontem && (
            <button style={{ ...navBotao, width: "auto", padding: "0 12px", fontSize: 13 }} onClick={() => setDia(null)}>Ontem</button>
          )}
        </div>
      </div>

      {erro && <div style={{ color: VERMELHO, fontSize: 13 }}>{erro}</div>}
      {carregando && !atual && <div style={{ color: cor.textoSuave, fontSize: 13 }}>Carregando…</div>}

      {chave && dados && (dados.disponivel ? <DiaLoja d={dados} mobile={mobile} />
        : <div style={{ ...card, color: cor.textoSuave }}>O iFood ainda não liberou os números deste dia. Eles costumam chegar no começo da manhã.</div>)}
      {!chave && carteira && (carteira.linhas?.length ? <CarteiraDia d={carteira} onAbrir={setChave} mobile={mobile} />
        : <div style={{ ...card, color: cor.textoSuave }}>Ainda não há números deste dia. O iFood costuma liberar no começo da manhã.</div>)}
    </div>
  );
}

const navBotao = { width: 44, height: 44, borderRadius: 12, border: `1px solid ${cor.bordaCampo}`, background: cor.card, color: cor.texto,
                   cursor: "pointer", fontSize: 14, fontWeight: 600 };
