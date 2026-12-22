import { useCallback, useEffect, useMemo, useState } from "react";
import { painelApi } from "../../../services/api";
import Segmentado from "../../Segmentado";
import { botao, caixa, campo, cor, dataCurta, reais } from "../fmt";

// Painel › RQS 99: a pontuação de qualidade da 99Food (0 a 10, 5 métricas de 0 a 2), lida do 99 Admin ou lançada.

const FAIXA = {
  JOIA: { rotulo: "Joia", cor: cor.bom, fundo: "rgba(46,139,87,0.12)" },
  NOVE: { rotulo: "9+ sem Joia", cor: "#2F7A5A", fundo: "rgba(46,139,87,0.07)" },
  BOA: { rotulo: "Boa", cor: cor.destaque, fundo: "rgba(80,154,209,0.14)" },
  ABAIXO: { rotulo: "Abaixo de 7", cor: cor.ruim, fundo: "rgba(201,83,30,0.12)" },
};
const COR_PTS = (p) => (p == null ? cor.textoSuave : Number(p) >= 2 ? cor.bom : Number(p) >= 1.5 ? cor.destaque : cor.ruim);
const FUNDO_PTS = (p) => (p == null ? cor.campo : Number(p) >= 2 ? "rgba(46,139,87,0.12)" : Number(p) >= 1.5 ? "rgba(80,154,209,0.14)" : "rgba(201,83,30,0.12)");
const CURTO = { online: "online", fotos: "fotos", cancelamentos: "cancel.", itens: "itens", avaliacao: "aval." };
const COR_ANALISE = { BOM: cor.bom, RUIM: cor.ruim, ATENCAO: "#A36A00", INFO: cor.texto };

function nota(v) {
  return v == null ? "—" : Number(v).toLocaleString("pt-BR", { minimumFractionDigits: 1, maximumFractionDigits: 1 });
}

function valorMetrica(m) {
  if (m.valor == null) return "—";
  const n = Number(m.valor).toLocaleString("pt-BR", { maximumFractionDigits: 1 });
  return m.unidade ? `${n}${m.unidade}` : n;
}

function Pilula({ faixa }) {
  const f = FAIXA[faixa];
  if (!f) return null;
  return <span style={{ fontSize: 11.5, fontWeight: 700, color: f.cor, background: f.fundo, borderRadius: 8, padding: "2px 8px", whiteSpace: "nowrap" }}>{f.rotulo}</span>;
}

function Metricas({ metricas }) {
  return (
    <div>
      <div style={{ display: "flex", gap: 4 }}>
        {metricas.map((m) => (
          <span key={m.id} title={`${m.nome}: ${valorMetrica(m)}`}
                style={{ flex: 1, minWidth: 30, textAlign: "center", fontSize: 11.5, fontWeight: 700, borderRadius: 6, padding: "4px 0",
                         background: FUNDO_PTS(m.pontos), color: COR_PTS(m.pontos) }}>
            {m.pontos == null ? "—" : Number(m.pontos).toLocaleString("pt-BR")}
          </span>
        ))}
      </div>
      <div style={{ display: "flex", gap: 4, fontSize: 10.5, color: cor.textoSuave, marginTop: 3 }}>
        {metricas.map((m) => <span key={m.id} style={{ flex: 1, minWidth: 30, textAlign: "center" }}>{CURTO[m.id]}</span>)}
      </div>
    </div>
  );
}

function Contador({ titulo, valor, texto, corValor, destaque }) {
  return (
    <div style={{ ...caixa, padding: "14px 16px", background: destaque ? "rgba(201,83,30,0.06)" : caixa.background,
                  borderColor: destaque ? "rgba(201,83,30,0.3)" : undefined }}>
      <div style={{ fontSize: 11.5, fontWeight: 600, color: cor.textoSuave, letterSpacing: 0.3, textTransform: "uppercase" }}>{titulo}</div>
      <div style={{ fontSize: 26, fontWeight: 800, color: corValor, marginTop: 2 }}>{valor} {valor === 1 ? "loja" : "lojas"}</div>
      <div style={{ fontSize: 12.5, color: cor.textoSuave, lineHeight: 1.4 }}>{texto}</div>
    </div>
  );
}

function FormLeitura({ lojas, shopInicial, onSalvo, onCancelar }) {
  const [shopId, setShopId] = useState(shopInicial || "");
  const [v, setV] = useState({ dia: new Date().toISOString().slice(0, 10), nota: "", online: "", fotos: "", cancelamentos: "", itens: "", avaliacao: "", pedidos30d: "", observacao: "" });
  const [erro, setErro] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const num = (s) => (String(s).trim() === "" ? null : Number(String(s).replace(",", ".")));
  async function salvar(e) {
    e.preventDefault();
    setOcupado(true);
    setErro("");
    try {
      await painelApi.salvarLeituraRqs(shopId, {
        dia: v.dia, nota: num(v.nota), online: num(v.online), fotos: num(v.fotos), cancelamentos: num(v.cancelamentos),
        itens: num(v.itens), avaliacao: num(v.avaliacao), pedidos30d: num(v.pedidos30d), observacao: v.observacao, fonte: "MANUAL",
      });
      onSalvo(shopId);
    } catch (err) {
      setErro(err.message);
      setOcupado(false);
    }
  }
  const caixaCampo = (rotulo, k, ph, largura = 96) => (
    <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
      {rotulo}
      <input value={v[k]} placeholder={ph} inputMode="decimal" onChange={(e) => setV({ ...v, [k]: e.target.value })}
             style={{ ...campo, width: largura }} />
    </label>
  );
  return (
    <form onSubmit={salvar} style={{ ...caixa, display: "grid", gap: 12 }}>
      <b>Lançar RQS</b>
      <div style={{ fontSize: 12.5, color: cor.textoSuave }}>
        Copie do 99 Admin › Pontuação de qualidade. Com as 5 métricas o site calcula os pontos e a nota; sem elas, informe só a nota.
      </div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
          Loja
          <select value={shopId} onChange={(e) => setShopId(e.target.value)} required style={{ ...campo, minWidth: 220 }}>
            <option value="">Escolha…</option>
            {lojas.map((l) => <option key={l.shopId} value={l.shopId}>{l.nome}</option>)}
          </select>
        </label>
        <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
          Pontuação atualizada em
          <input type="date" value={v.dia} onChange={(e) => setV({ ...v, dia: e.target.value })} style={{ ...campo, width: 150 }} />
        </label>
        {caixaCampo("Online (%)", "online", "95,7")}
        {caixaCampo("Fotos (%)", "fotos", "100")}
        {caixaCampo("Cancel. loja (%)", "cancelamentos", "5,3")}
        {caixaCampo("Itens ausentes (%)", "itens", "0")}
        {caixaCampo("Avaliação", "avaliacao", "4,5", 80)}
        {caixaCampo("Pedidos 30 dias", "pedidos30d", "18", 90)}
        {caixaCampo("Nota (sem métricas)", "nota", "7,5", 110)}
      </div>
      <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
        Observação (opcional)
        <input value={v.observacao} maxLength={500} onChange={(e) => setV({ ...v, observacao: e.target.value })}
               placeholder="Ex.: cancelamento de 07/12 (item esgotado) sai da janela em 06/01" style={{ ...campo, width: "100%", boxSizing: "border-box" }} />
      </label>
      <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
        <button type="submit" disabled={ocupado || !shopId} style={botao}>{ocupado ? "Salvando…" : "Salvar leitura"}</button>
        <button type="button" onClick={onCancelar} style={{ ...botao, background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>Cancelar</button>
        {erro && <span style={{ fontSize: 12.5, color: cor.ruim }}>{erro}</span>}
      </div>
    </form>
  );
}

function Simulador({ campanhas }) {
  const [campanha, setCampanha] = useState(campanhas.find((c) => Number(c.subsidio) > 0)?.id ?? "manual");
  const [preco, setPreco] = useState("10");
  const [desconto, setDesconto] = useState("40");
  const [subsidioManual, setSubsidioManual] = useState("15");
  const c = campanhas.find((x) => x.id === campanha);
  const subsidio = c ? Number(c.subsidio) : Number(String(subsidioManual).replace(",", ".")) || 0;
  const p = Number(String(preco).replace(",", ".")) || 0;
  const d = (Number(String(desconto).replace(",", ".")) || 0) / 100;
  const valorDesc = p * d;
  const devolve = valorDesc * (subsidio / 100);
  const entrada = (rotulo, val, set, sufixo) => (
    <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
      {rotulo}
      <span style={{ display: "flex", alignItems: "center", gap: 4 }}>
        <input value={val} inputMode="decimal" onChange={(e) => set(e.target.value)} style={{ ...campo, width: 90 }} />
        <span>{sufixo}</span>
      </span>
    </label>
  );
  return (
    <div style={{ ...caixa, display: "grid", gap: 10 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap", alignItems: "baseline" }}>
        <b>Simulador de promoção da 99</b>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>a 99 devolve uma % do desconto (coparticipação), não do preço</span>
      </div>
      <label style={{ display: "grid", gap: 4, fontSize: 12, color: cor.textoSuave }}>
        Campanha
        <select value={campanha} onChange={(e) => setCampanha(e.target.value === "manual" ? "manual" : Number(e.target.value))} style={campo}>
          {campanhas.map((x) => (
            <option key={x.id} value={x.id}>
              {x.nome} · 99 paga {Number(x.subsidio).toLocaleString("pt-BR")}%{x.descontos ? ` · ${x.descontos}` : ""}{x.fim ? ` · até ${dataCurta(x.fim)}` : ""}
            </option>
          ))}
          <option value="manual">Outra (digitar o subsídio)</option>
        </select>
      </label>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
        {entrada("Preço do prato", preco, setPreco, "R$")}
        {entrada("Desconto da loja", desconto, setDesconto, "%")}
        {!c && entrada("Subsídio da 99", subsidioManual, setSubsidioManual, "%")}
      </div>
      <div style={{ fontSize: 13.5, lineHeight: 1.6 }}>
        Desconto {reais(valorDesc)} · a 99 devolve <b>{reais(devolve)}</b> ({subsidio.toLocaleString("pt-BR")}% do desconto) ·
        custo real da loja <b>{reais(valorDesc - devolve)}</b> por prato · cliente paga {reais(p - valorDesc)}
      </div>
      {campanhas.length === 0 && <div style={{ fontSize: 12, color: cor.textoSuave }}>Nenhuma campanha lida ainda da Central de ofertas da 99.</div>}
    </div>
  );
}

function Grafico({ historico, meses }) {
  const pts = historico.map((h) => ({ dia: h.dia, nota: Number(h.nota) }));
  if (pts.length === 0) return null;
  const W = 340;
  const H = 120;
  const m = { l: 24, r: 10, t: 12, b: 22 };
  const x = (i) => m.l + (pts.length === 1 ? (W - m.l - m.r) / 2 : ((W - m.l - m.r) * i) / (pts.length - 1));
  const y = (v) => m.t + (H - m.t - m.b) * (1 - v / 10);
  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} style={{ width: "100%", height: "auto" }} role="img" aria-label="Evolução da nota do RQS">
        <line x1={m.l} x2={W - m.r} y1={y(9)} y2={y(9)} stroke={cor.bom} strokeDasharray="4 4" />
        <text x={W - m.r} y={y(9) - 3} fontSize="9" fill={cor.bom} textAnchor="end">9 · cupom R$ 300</text>
        <line x1={m.l} x2={W - m.r} y1={y(7)} y2={y(7)} stroke={cor.ruim} strokeDasharray="4 4" />
        <text x={W - m.r} y={y(7) + 10} fontSize="9" fill={cor.ruim} textAnchor="end">7 · promoções</text>
        <polyline points={pts.map((p, i) => `${x(i)},${y(p.nota)}`).join(" ")} fill="none" stroke={cor.destaque} strokeWidth="2.2" />
        {pts.map((p, i) => (
          <circle key={p.dia} cx={x(i)} cy={y(p.nota)} r="3.5" fill={cor.destaque}><title>{`${dataCurta(p.dia)}: ${nota(p.nota)}`}</title></circle>
        ))}
        <text x={x(0)} y={H - 6} fontSize="9.5" fill={cor.textoSuave} textAnchor="start">{dataCurta(pts[0].dia)}</text>
        {pts.length > 1 && <text x={x(pts.length - 1)} y={H - 6} fontSize="9.5" fill={cor.textoSuave} textAnchor="end">{dataCurta(pts[pts.length - 1].dia)}</text>}
      </svg>
      {meses.length > 0 && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", fontSize: 12, color: cor.textoSuave }}>
          Fechamentos: {meses.map((mm) => (
            <span key={mm.mes}><b style={{ color: cor.texto }}>{mm.mes.slice(5, 7)}/{mm.mes.slice(2, 4)}</b> {nota(mm.nota)}{mm.vantagens ? ` (${mm.vantagens})` : ""}</span>
          ))}
        </div>
      )}
    </div>
  );
}

// Os três requisitos de "99 Joias", no texto e na ordem do 99 Admin.
function RequisitosJoia({ requisitos, joia }) {
  return (
    <div style={{ border: `1px solid ${joia ? "rgba(46,139,87,0.35)" : cor.borda}`, borderRadius: 12, padding: "12px 16px", display: "grid", gap: 8,
                  background: joia ? "rgba(46,139,87,0.05)" : undefined }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap", alignItems: "baseline" }}>
        <b>99 Joias</b>
        <span style={{ fontSize: 12.5, color: joia ? cor.bom : cor.textoSuave, fontWeight: joia ? 700 : 400 }}>
          {joia ? "requisitos atendidos: selo Joia no dia 1º se mantiver até o corte" : `${requisitos.filter((r) => r.ok).length} de 3 requisitos atendidos`}
        </span>
      </div>
      {requisitos.map((r) => (
        <div key={r.texto} style={{ display: "flex", gap: 8, alignItems: "baseline", fontSize: 13.5 }}>
          <span role="img" aria-label={r.ok ? "atendido" : "não atendido"} style={{ fontWeight: 800, color: r.ok ? cor.bom : cor.ruim, width: 14 }}>{r.ok ? "✓" : "✗"}</span>
          <span>{r.texto} <span style={{ color: r.ok ? cor.textoSuave : cor.ruim }}>({r.atual})</span></span>
        </div>
      ))}
    </div>
  );
}

function Detalhe({ shopId, versao, onLancar }) {
  const [d, setD] = useState(null);
  useEffect(() => {
    let vivo = true;
    painelApi.rqsLoja(shopId).then((x) => { if (vivo) setD(x); }).catch(() => {});
    return () => { vivo = false; };
  }, [shopId, versao]);
  if (!d || d.loja.shopId !== shopId) return <div style={{ ...caixa, color: cor.textoSuave }}>Carregando…</div>;
  const l = d.loja;
  const a = l.atual;
  return (
    <div style={{ ...caixa, display: "grid", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap", alignItems: "baseline" }}>
        <div>
          <span style={{ fontSize: 19, fontWeight: 800 }}>{l.nome}</span>{" "}
          <span style={{ fontSize: 13, color: cor.textoSuave }}>
            · {a ? `RQS atualizado em ${dataCurta(a.dia)} (${a.fonte === "ROTINA" ? "leitura automática" : `lançado${a.lidoPor ? ` por ${a.lidoPor}` : ""}`})` : "sem leitura"}
          </span>
        </div>
        <div style={{ display: "flex", gap: 10, alignItems: "center" }}>
          <button type="button" onClick={() => onLancar(shopId)} style={{ ...botao, background: "transparent", color: cor.texto, border: `1px solid ${cor.borda}` }}>Lançar leitura</button>
        </div>
      </div>
      {a && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(320px, 100%), 1fr))", gap: 16 }}>
          <div style={{ border: `1px solid ${cor.borda}`, borderRadius: 12, padding: "14px 16px", display: "grid", gap: 10 }}>
            <div style={{ display: "flex", alignItems: "baseline", gap: 8 }}>
              <span style={{ fontSize: 38, fontWeight: 800 }}>{nota(a.nota)}</span><span style={{ color: cor.textoSuave }}>/10</span>
              <span style={{ marginLeft: "auto" }}><Pilula faixa={l.faixa} /></span>
            </div>
            <Grafico historico={d.historico} meses={d.meses} />
          </div>
          <div style={{ border: `1px solid ${cor.borda}`, borderRadius: 12, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5 }}>
              <thead>
                <tr style={{ background: cor.campo, color: cor.textoSuave, fontSize: 12 }}>
                  <th scope="col" style={{ textAlign: "left", padding: "9px 12px" }}>Métrica</th>
                  <th scope="col" style={{ textAlign: "right", padding: "9px 12px" }}>Hoje</th>
                  <th scope="col" style={{ textAlign: "right", padding: "9px 12px" }}>Pontos</th>
                  <th scope="col" style={{ textAlign: "left", padding: "9px 12px" }}>Próxima faixa</th>
                </tr>
              </thead>
              <tbody>
                {l.metricas.map((m) => (
                  <tr key={m.id} style={{ borderTop: `1px solid ${cor.borda}`, background: m.pontos != null && Number(m.pontos) < 1.5 ? "rgba(201,83,30,0.05)" : undefined }}>
                    <th scope="row" style={{ textAlign: "left", padding: "9px 12px", fontWeight: 600 }}>
                      {m.nome}<div style={{ fontSize: 11, color: cor.textoSuave, fontWeight: 400 }}>{m.janela}</div>
                    </th>
                    <td style={{ textAlign: "right", padding: "9px 12px" }}>{valorMetrica(m)}</td>
                    <td style={{ textAlign: "right", padding: "9px 12px", fontWeight: 700, color: COR_PTS(m.pontos) }}>
                      {m.pontos == null ? "—" : Number(m.pontos).toLocaleString("pt-BR")}
                    </td>
                    <td style={{ padding: "9px 12px", fontSize: 12.5, color: m.proxima ? cor.texto : cor.bom }}>
                      {m.proxima ? `${m.proxima} (+${Number(m.ganho).toLocaleString("pt-BR")})` : m.pontos == null ? "—" : "máximo"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
      {l.joia?.length > 0 && <RequisitosJoia requisitos={l.joia} joia={l.faixa === "JOIA"} />}
      <div style={{ display: "grid", gap: 7, fontSize: 14, lineHeight: 1.45, background: cor.campo, borderRadius: 12, padding: "14px 16px" }}>
        {d.analise.map((x) => (
          <div key={x.titulo}><b style={{ color: COR_ANALISE[x.tipo] }}>{x.titulo}</b> {x.texto}</div>
        ))}
      </div>
    </div>
  );
}

export default function RqsPage() {
  const [dados, setDados] = useState(null);
  const [campanhas, setCampanhas] = useState([]);
  const [erro, setErro] = useState("");
  const [filtro, setFiltro] = useState("TODAS");
  const [sel, setSel] = useState(null);
  const [form, setForm] = useState(null);
  const [versao, setVersao] = useState(0);

  useEffect(() => {
    let vivo = true;
    Promise.all([painelApi.rqs(), painelApi.rqsCampanhas()])
      .then(([c, cs]) => { if (vivo) { setDados(c); setCampanhas(cs); setErro(""); } })
      .catch((e) => { if (vivo) setErro(e.message); });
    return () => { vivo = false; };
  }, [versao]);
  const recarregar = useCallback(() => setVersao((v) => v + 1), []);

  const lojas = useMemo(() => {
    if (!dados) return [];
    return dados.lojas.filter((l) => {
      if (filtro === "ABAIXO") return l.faixa === "ABAIXO";
      if (filtro === "PERTO") return l.atual && l.faixa === "BOA" && 9 - Number(l.atual.nota) <= 1;
      if (filtro === "JOIA") return l.faixa === "JOIA";
      if (filtro === "NOVE") return l.faixa === "NOVE";
      return true;
    });
  }, [dados, filtro]);

  if (erro) return <div style={{ color: cor.ruim }}>{erro}</div>;
  if (!dados) return <div style={{ color: cor.textoSuave }}>Carregando…</div>;
  const c = dados.contagem;
  const escolhida = sel || dados.lojas.find((l) => l.atual)?.shopId;
  const th = { textAlign: "left", padding: "9px 12px", fontSize: 12, fontWeight: 600, color: cor.textoSuave, background: cor.campo, whiteSpace: "nowrap" };

  return (
    <div style={{ display: "grid", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div style={{ maxWidth: 780 }}>
          <h2 style={{ margin: 0, fontSize: 20 }}>Pontuação de qualidade da 99 (RQS)</h2>
          <div style={{ fontSize: 13.5, color: cor.textoSuave, lineHeight: 1.5 }}>
            O "selo Super" da 99: nota de 0 a 10, somando 5 métricas de 0 a 2. Vale a nota do <b>último dia do mês</b> (corte em {dataCurta(dados.corte)});
            as vantagens saem no dia 1º. A 99 não tem API para o RQS: os números vêm do 99 Admin.
          </div>
        </div>
        <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
          <div style={{ ...caixa, padding: "8px 14px", fontSize: 13 }}><b style={{ fontSize: 18 }}>{dados.diasParaCorte}</b> {dados.diasParaCorte === 1 ? "dia" : "dias"} para o corte</div>
          <button type="button" onClick={() => setForm({ shopId: escolhida })} style={botao}>+ Lançar RQS</button>
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(220px, 100%), 1fr))", gap: 12 }}>
        <Contador titulo="Joia" valor={c.JOIA} corValor={cor.bom}
                  texto="nota 9+, todas as métricas com 1,5+ e 60 pedidos em 30 dias: selo Joia/Diamante, cupom de R$ 300 e 5 a 10 para o cliente que avalia (pago pela 99)" />
        <Contador titulo="9 ou mais · sem Joia" valor={c.NOVE ?? 0} corValor="#2F7A5A"
                  texto="cupom de anúncio de R$ 300, mas sem o selo: falta métrica com 1,5 ou 60 pedidos em 30 dias" />
        <Contador titulo="7 a 8,9 · Boa" valor={c.BOA} corValor={cor.destaque}
                  texto="entra nos dias de promoção da 99 e ganha cupom de anúncio (R$ 200 na 1ª vez, depois R$ 100)" />
        <Contador titulo="Abaixo de 7" valor={c.ABAIXO} corValor={cor.ruim} destaque={c.ABAIXO > 0}
                  texto={'fora dos dias de promoção da 99 ("Burger Day" etc.) e sem cupom de anúncio'} />
        <Contador titulo={`Sem leitura há 7+ dias`} valor={c.SEM_LEITURA} corValor={cor.textoSuave}
                  texto="leitura automática toda terça e nos dias 24 e 29; ou lance pelo botão" />
      </div>

      {form && (
        <FormLeitura key={form.shopId || "nova"} lojas={dados.lojas} shopInicial={form.shopId} onCancelar={() => setForm(null)}
                     onSalvo={(id) => { setForm(null); setSel(id); recarregar(); }} />
      )}

      <div style={{ ...caixa, padding: 0, overflow: "hidden" }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10, flexWrap: "wrap", padding: "12px 16px" }}>
          <b>Carteira · {dados.lojas.length} lojas da 99</b>
          <Segmentado rotulo="Filtrar lojas" valor={filtro} onChange={setFiltro}
                      opcoes={[{ id: "TODAS", rotulo: "Todas", contagem: dados.lojas.length }, { id: "ABAIXO", rotulo: "Abaixo de 7", contagem: c.ABAIXO },
                               { id: "PERTO", rotulo: "Perto de 9", contagem: dados.lojas.filter((l) => l.atual && l.faixa === "BOA" && 9 - Number(l.atual.nota) <= 1).length },
                               { id: "NOVE", rotulo: "9+ sem Joia", contagem: c.NOVE ?? 0 }, { id: "JOIA", rotulo: "Joia", contagem: c.JOIA }]} />
        </div>
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", minWidth: 960, borderCollapse: "collapse", fontSize: 13.5 }}>
            <thead>
              <tr>
                <th scope="col" style={{ ...th, width: "22%" }}>Loja</th>
                <th scope="col" style={th}>RQS hoje</th>
                <th scope="col" style={th}>Mês anterior</th>
                <th scope="col" style={{ ...th, width: "22%" }}>Métricas (0 a 2)</th>
                <th scope="col" style={{ ...th, width: "28%" }}>O que falta</th>
                <th scope="col" style={th}>Leitura</th>
              </tr>
            </thead>
            <tbody>
              {lojas.map((l) => {
                const ativa = escolhida === l.shopId;
                return (
                  <tr key={l.shopId} onClick={() => setSel(l.shopId)}
                      style={{ cursor: "pointer", borderTop: `1px solid ${cor.borda}`, background: ativa ? "rgba(80,154,209,0.10)" : undefined }}>
                    <th scope="row" style={{ textAlign: "left", padding: "10px 12px", fontWeight: 700 }}>{l.nome}</th>
                    <td style={{ padding: "10px 12px", whiteSpace: "nowrap" }}>
                      <span style={{ fontSize: 18, fontWeight: 800 }}>{l.atual ? nota(l.atual.nota) : "—"}</span> <Pilula faixa={l.faixa} />
                    </td>
                    <td style={{ padding: "10px 12px", color: cor.textoSuave, fontSize: 12.5 }}>
                      {l.mesAnterior ? `${nota(l.mesAnterior.nota)}${l.mesAnterior.vantagens ? ` · ${l.mesAnterior.vantagens}` : ""}` : "—"}
                    </td>
                    <td style={{ padding: "10px 12px" }}>{l.metricas.length ? <Metricas metricas={l.metricas} /> : <span style={{ color: cor.textoSuave }}>—</span>}</td>
                    <td style={{ padding: "10px 12px", fontSize: 12.5, lineHeight: 1.45 }}>{l.falta || <span style={{ color: cor.textoSuave }}>sem leitura</span>}</td>
                    <td style={{ padding: "10px 12px", fontSize: 12.5, color: l.semLeitura ? "#A36A00" : cor.textoSuave, whiteSpace: "nowrap" }}>
                      {l.atual ? `${dataCurta(l.atual.dia)}${l.semLeitura ? " · antiga" : ""}` : "nunca"}
                    </td>
                  </tr>
                );
              })}
              {lojas.length === 0 && (
                <tr><td colSpan={6} style={{ padding: 16, color: cor.textoSuave }}>Nenhuma loja neste filtro.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {escolhida && <Detalhe shopId={escolhida} versao={versao} onLancar={(id) => setForm({ shopId: id })} />}
      <Simulador campanhas={campanhas} />
    </div>
  );
}
