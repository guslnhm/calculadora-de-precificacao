import { useState } from "react";
import { COR_AJUSTE, COR_MARCA, cor, dataCurta, percentual, reais } from "../fmt";

// Gráficos do acompanhamento pós-alteração (SVG próprio: barras com a média de antes e de depois, conversão contra
// a meta e dia da semana antes × depois). Passar o mouse numa coluna mostra os números dela.

const ANTES = "#B9B1A4";
const META = 0.15;

function mil(v) {
  const n = Number(v) || 0;
  return n >= 1000 ? `${(n / 1000).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} mil` : String(Math.round(n));
}

function Dica({ x, largura, linhas }) {
  if (!linhas) return null;
  const esquerda = x > largura * 0.6;
  return (
    <div style={{ position: "absolute", top: 4, [esquerda ? "right" : "left"]: esquerda ? `${100 - (x / largura) * 100 + 2}%` : `${(x / largura) * 100 + 2}%`,
                  background: cor.card, border: `1px solid ${cor.borda}`, borderRadius: 8, padding: "8px 10px", fontSize: 12,
                  boxShadow: "0 4px 14px rgba(0,0,0,0.12)", pointerEvents: "none", zIndex: 2, maxWidth: 280 }}>
      {linhas.map((l, i) => (
        <div key={i} style={{ fontWeight: i === 0 ? 700 : 400, color: l.cor || cor.texto, marginTop: i ? 3 : 0, whiteSpace: l.quebra ? "normal" : "nowrap" }}>
          {l.texto}
        </div>
      ))}
    </div>
  );
}

/** Faturamento por semana: 4 semanas antes, linha da alteração, semanas depois; linhas tracejadas das médias. */
export function GraficoFaturamento({ antes, depois, mediaAntes, mediaDepois, ajustes }) {
  const [foco, setFoco] = useState(null);
  const todas = [...antes.map((j) => ({ ...j, lado: "antes" })), ...depois.map((j, i) => ({ ...j, lado: "depois", n: i + 1 }))];
  const W = 620;
  const H = 250;
  const m = { l: 46, r: 10, t: 30, b: 40 };
  const passo = (W - m.l - m.r) / Math.max(todas.length, 1);
  const larg = Math.min(40, passo * 0.62);
  const max = Math.max(1, ...todas.map((j) => Number(j.faturamento) || 0), Number(mediaDepois) || 0, Number(mediaAntes) || 0) * 1.12;
  const y = (v) => m.t + (H - m.t - m.b) * (1 - (Number(v) || 0) / max);
  const cx = (i) => m.l + passo * i + passo / 2;
  const nAntes = antes.length;
  const xAlt = m.l + passo * nAntes;
  const ticks = [0, 0.25, 0.5, 0.75].map((f) => max * f);
  const ajustesPorSemana = (j) => (ajustes || []).filter((a) => a.dia >= j.inicio && a.dia <= j.fim);
  const f = foco != null ? todas[foco] : null;
  return (
    <div style={{ position: "relative" }} onMouseLeave={() => setFoco(null)}>
      <svg viewBox={`0 0 ${W} ${H}`} style={{ width: "100%", height: "auto", display: "block" }} role="img" aria-label="Faturamento por semana, antes e depois da alteração">
        {ticks.map((t) => (
          <g key={t}>
            <line x1={m.l} x2={W - m.r} y1={y(t)} y2={y(t)} stroke={cor.grade} />
            <text x={m.l - 6} y={y(t) + 4} fontSize="10" fill={cor.textoSuave} textAnchor="end">{t === 0 ? "0" : mil(t)}</text>
          </g>
        ))}
        {todas.map((j, i) => {
          const parcial = !j.completa;
          return (
            <g key={j.inicio} onMouseEnter={() => setFoco(i)}>
              <rect x={cx(i) - passo / 2} y={m.t} width={passo} height={H - m.t - m.b} fill={foco === i ? "rgba(80,154,209,0.08)" : "transparent"} />
              <rect x={cx(i) - larg / 2} y={y(j.faturamento)} width={larg} height={Math.max(0, H - m.b - y(j.faturamento))} rx="3"
                    fill={j.lado === "antes" ? ANTES : parcial ? "#9DC0E0" : cor.destaque} />
              <text x={cx(i)} y={H - m.b + 15} fontSize="10.5" textAnchor="middle" fill={j.lado === "antes" ? cor.textoSuave : cor.texto}
                    fontWeight={j.lado === "antes" ? 400 : 700}>{j.lado === "antes" ? dataCurta(j.inicio) : `S${j.n}${parcial ? "*" : ""}`}</text>
              {parcial && <text x={cx(i)} y={H - m.b + 28} fontSize="9" textAnchor="middle" fill={cor.textoSuave}>{j.dias} de 7 dias</text>}
              {ajustesPorSemana(j).length > 0 && (
                <g>
                  <rect x={cx(i) - 5} y={H - m.b - 6} width="10" height="10" transform={`rotate(45 ${cx(i)} ${H - m.b - 1})`} fill={COR_AJUSTE}
                        stroke="var(--rz-card)" strokeWidth="2" />
                  {ajustesPorSemana(j).length > 1 && (
                    <text x={cx(i) + 9} y={H - m.b - 6} fontSize="10" fontWeight="700" fill={COR_AJUSTE}>{ajustesPorSemana(j).length}</text>
                  )}
                </g>
              )}
            </g>
          );
        })}
        {mediaAntes != null && nAntes > 0 && (
          <g pointerEvents="none">
            <line x1={m.l + 4} x2={xAlt - 6} y1={y(mediaAntes)} y2={y(mediaAntes)} stroke={cor.textoSuave} strokeDasharray="5 4" />
            <text x={m.l + 4} y={y(mediaAntes) - 6} fontSize="10.5" fill={cor.textoSuave}>média antes {reais(mediaAntes, true)}</text>
          </g>
        )}
        {mediaDepois != null && (
          <g pointerEvents="none">
            <line x1={xAlt + 6} x2={W - m.r - 4} y1={y(mediaDepois)} y2={y(mediaDepois)} stroke={cor.bom} strokeDasharray="5 4" />
            <text x={xAlt + 6} y={Math.max(12, y(mediaDepois) - 6)} fontSize="10.5" fontWeight="700" fill={cor.bom}>média depois {reais(mediaDepois, true)}</text>
          </g>
        )}
        <line x1={xAlt} x2={xAlt} y1={m.t - 14} y2={H - m.b} stroke={COR_MARCA} strokeWidth="1.5" strokeDasharray="4 3" pointerEvents="none" />
        <circle cx={xAlt} cy={m.t - 14} r="5" fill={COR_MARCA} />
      </svg>
      {f && (
        <Dica x={cx(foco)} largura={W} linhas={[
          { texto: f.lado === "antes" ? `${dataCurta(f.inicio)} a ${dataCurta(f.fim)}` : `Semana ${f.n} · ${dataCurta(f.inicio)} a ${dataCurta(f.fim)}` },
          { texto: `Faturamento ${reais(f.faturamento)}` },
          { texto: `${Math.round(Number(f.pedidos) || 0)} pedidos · ticket ${reais(f.ticket)}` },
          ...(f.completa ? [] : [{ texto: `em andamento: ${f.dias} de 7 dias`, cor: cor.textoSuave }]),
          ...ajustesPorSemana(f).map((a) => ({ texto: `◆ Ajuste em ${dataCurta(a.dia)}: ${a.descricao}`, cor: COR_AJUSTE, quebra: true })),
        ]} />
      )}
    </div>
  );
}

/** Conversão por semana (lançada do Portal) contra a meta de 15%. */
export function GraficoConversao({ pontos }) {
  const [foco, setFoco] = useState(null);
  const W = 520;
  const H = 210;
  const m = { l: 40, r: 14, t: 26, b: 34 };
  const max = Math.max(0.25, ...pontos.map((p) => Number(p.conversao) || 0)) * 1.1;
  const y = (v) => m.t + (H - m.t - m.b) * (1 - Number(v) / max);
  const passo = (W - m.l - m.r) / Math.max(pontos.length, 1);
  const x = (i) => m.l + passo * i + passo / 2;
  const comValor = pontos.map((p, i) => ({ ...p, i })).filter((p) => p.conversao != null);
  if (comValor.length === 0) {
    return <div style={{ fontSize: 13, color: cor.textoSuave, padding: "24px 0" }}>Nenhuma conversão lançada ainda. Lance as visitas do Portal na tabela abaixo.</div>;
  }
  const f = foco != null ? pontos[foco] : null;
  return (
    <div style={{ position: "relative" }} onMouseLeave={() => setFoco(null)}>
      <svg viewBox={`0 0 ${W} ${H}`} style={{ width: "100%", height: "auto", display: "block" }} role="img" aria-label="Conversão por semana">
        <line x1={m.l} x2={W - m.r} y1={H - m.b} y2={H - m.b} stroke={cor.grade} />
        <line x1={m.l} x2={W - m.r} y1={y(META)} y2={y(META)} stroke={cor.bom} strokeDasharray="4 4" />
        <text x={W - m.r} y={y(META) - 6} fontSize="10" fill={cor.bom} textAnchor="end">meta 15%</text>
        <text x={m.l - 6} y={H - m.b + 4} fontSize="10" fill={cor.textoSuave} textAnchor="end">0%</text>
        <polyline points={comValor.map((p) => `${x(p.i)},${y(p.conversao)}`).join(" ")} fill="none" stroke={cor.destaque} strokeWidth="2.5" />
        {pontos.map((p, i) => (
          <g key={p.inicio} onMouseEnter={() => setFoco(i)}>
            <rect x={x(i) - passo / 2} y={m.t} width={passo} height={H - m.t - m.b} fill="transparent" />
            {p.conversao != null && (
              <>
                <circle cx={x(i)} cy={y(p.conversao)} r="4.5" fill={Number(p.conversao) >= META ? cor.bom : cor.ruim} />
                <text x={x(i)} y={y(p.conversao) - 9} fontSize="11" fontWeight="700" textAnchor="middle"
                      fill={Number(p.conversao) >= META ? cor.bom : cor.ruim}>{percentual(p.conversao)}</text>
              </>
            )}
            <text x={x(i)} y={H - m.b + 16} fontSize="10.5" textAnchor="middle" fill={p.rotulo === "antes" ? cor.textoSuave : cor.texto}
                  fontWeight={p.rotulo === "antes" ? 400 : 700}>{p.rotulo}</text>
          </g>
        ))}
      </svg>
      {f && (
        <Dica x={x(foco)} largura={W} linhas={[
          { texto: `${f.rotulo === "antes" ? "Semana antes" : `Semana ${f.rotulo.slice(1)}`} · ${dataCurta(f.inicio)} a ${dataCurta(f.fim)}` },
          { texto: f.conversao != null ? `Conversão ${percentual(f.conversao, 2)}` : "conversão não lançada" },
          ...(f.visitas != null ? [{ texto: `${f.visitas.toLocaleString("pt-BR")} visitas` }] : []),
        ]} />
      )}
    </div>
  );
}

/** Venda média por dia da semana, antes × depois. */
export function GraficoDiaSemana({ dias }) {
  const [foco, setFoco] = useState(null);
  const W = 520;
  const H = 200;
  const m = { l: 10, r: 10, t: 18, b: 34 };
  const max = Math.max(1, ...dias.flatMap((d) => [Number(d.antes) || 0, Number(d.depois) || 0])) * 1.1;
  const passo = (W - m.l - m.r) / dias.length;
  const larg = Math.min(26, passo * 0.34);
  const h = (v) => (H - m.t - m.b) * ((Number(v) || 0) / max);
  const varDia = (d) => (Number(d.antes) > 0 && d.depois != null ? (Number(d.depois) - Number(d.antes)) / Number(d.antes) : null);
  const f = foco != null ? dias[foco] : null;
  return (
    <div style={{ position: "relative" }} onMouseLeave={() => setFoco(null)}>
      <svg viewBox={`0 0 ${W} ${H}`} style={{ width: "100%", height: "auto", display: "block" }} role="img" aria-label="Venda média por dia da semana, antes e depois">
        <line x1={m.l} x2={W - m.r} y1={H - m.b} y2={H - m.b} stroke={cor.grade} />
        {dias.map((d, i) => {
          const c = m.l + passo * i + passo / 2;
          const v = varDia(d);
          const fechada = !(Number(d.antes) > 0) && !(Number(d.depois) > 0);
          return (
            <g key={d.dia} onMouseEnter={() => setFoco(i)}>
              <rect x={c - passo / 2} y={m.t} width={passo} height={H - m.t - m.b} fill={foco === i ? "rgba(80,154,209,0.08)" : "transparent"} />
              <rect x={c - larg - 1} y={H - m.b - h(d.antes)} width={larg} height={h(d.antes)} rx="3" fill={ANTES} />
              <rect x={c + 1} y={H - m.b - h(d.depois)} width={larg} height={h(d.depois)} rx="3" fill={cor.destaque} />
              <text x={c} y={H - m.b + 15} fontSize="10.5" textAnchor="middle" fill={cor.texto}>{d.dia}</text>
              <text x={c} y={H - m.b + 28} fontSize="10" textAnchor="middle" fontWeight="700"
                    fill={v == null ? cor.textoSuave : v >= 0.1 ? cor.bom : v <= -0.1 ? cor.ruim : cor.textoSuave}>
                {fechada ? "fechada" : v == null ? "—" : `${v > 0 ? "+" : v < 0 ? "−" : ""}${Math.abs(Math.round(v * 100))}%`}
              </text>
            </g>
          );
        })}
      </svg>
      {f && (
        <Dica x={m.l + passo * foco + passo / 2} largura={W} linhas={[
          { texto: f.dia },
          { texto: `antes ${reais(f.antes)} por dia`, cor: cor.textoSuave },
          { texto: `depois ${reais(f.depois)} por dia` },
        ]} />
      )}
      <div style={{ display: "flex", gap: 14, fontSize: 12, color: cor.textoSuave, marginTop: 4 }}>
        <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span style={{ width: 10, height: 10, borderRadius: 2, background: ANTES }} />4 semanas antes</span>
        <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span style={{ width: 10, height: 10, borderRadius: 2, background: cor.destaque }} />depois</span>
      </div>
    </div>
  );
}
