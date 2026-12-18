import { useEffect, useMemo, useState } from "react";
import { cmvApi } from "../../services/api";
import { cores, pilula, s } from "../monitor/ui";
import { reais } from "../cardapio/Controles";
import Segmentado from "../Segmentado";

// Loja nova (ainda sem itens): escolhe quais itens do cardápio do iFood entram na calculadora, com o preço atual.
// Com várias unidades, os cardápios são juntados: o mesmo nome vira um item só (o custo é da loja) e o preço de cada
// unidade fica guardado. Sem complementos; pausados em todas as unidades ficam desmarcados.

const SITUACAO = {
  COMUM_IGUAL: null,
  COMUM_DIFERENTE: { texto: "preço diferente", cor: cores.amarelo },
  EXCLUSIVO: null, // etiqueta "só <unidade>" montada na hora
};

export default function ImportarIfood({ lojaId, onImportado }) {
  const [previa, setPrevia] = useState(null);
  const [erro, setErro] = useState("");
  const [marcados, setMarcados] = useState(new Set());
  const [ocupado, setOcupado] = useState(false);
  const [filtro, setFiltro] = useState("TODOS");

  useEffect(() => {
    cmvApi.cardapioIfood(lojaId).then((p) => {
      setPrevia(p);
      setMarcados(new Set(p.itens.filter((i) => !i.pausado).map((i) => i.chave)));
    }).catch((e) => setErro(e.message));
  }, [lojaId]);

  const lidas = useMemo(() => (previa?.unidades || []).filter((u) => !u.erro), [previa]);
  const multi = lidas.length > 1;
  const apelido = useMemo(() => {
    const m = {};
    (previa?.unidades || []).forEach((u) => { m[u.merchantId] = u.apelido; });
    return m;
  }, [previa]);

  const visiveis = useMemo(() => (previa?.itens || []).filter((i) =>
    filtro === "DIFERENTE" ? i.situacao === "COMUM_DIFERENTE" : filtro === "EXCLUSIVO" ? i.situacao === "EXCLUSIVO" : true), [previa, filtro]);

  const categorias = useMemo(() => {
    const m = new Map();
    visiveis.forEach((i) => {
      if (!m.has(i.categoria)) m.set(i.categoria, []);
      m.get(i.categoria).push(i);
    });
    return [...m.entries()];
  }, [visiveis]);

  if (erro) return <div style={s.erro}>{erro}</div>;
  if (!previa) return <div style={s.card}><span style={s.suave}>Lendo o cardápio do iFood…</span></div>;
  if (!previa.podeImportar) {
    return previa.motivo && previa.itens.length === 0 ? <div style={s.aviso}>{previa.motivo}</div> : null;
  }

  const r = previa.resumo || {};
  const pausados = previa.itens.filter((i) => i.pausado).length;
  const exclusivos = Object.entries(r.exclusivos || {});
  function alternar(chave) {
    setMarcados((m) => {
      const n = new Set(m);
      if (n.has(chave)) n.delete(chave); else n.add(chave);
      return n;
    });
  }
  function todos(marcar) {
    setMarcados(marcar ? new Set(previa.itens.map((i) => i.chave)) : new Set());
  }
  async function importar() {
    setOcupado(true);
    setErro("");
    try {
      const x = await cmvApi.importarIfood(lojaId, [...marcados]);
      onImportado(x);
    } catch (e) {
      setErro(e.message);
      setOcupado(false);
    }
  }

  return (
    <div style={{ ...s.card, display: "grid", gap: 14 }}>
      <div>
        <h3 style={{ ...s.cardTitulo, margin: 0 }}>Importar o cardápio do iFood</h3>
        <p style={{ ...s.suave, margin: "4px 0 0", maxWidth: 820 }}>
          {multi
            ? <>Loja nova, ainda sem itens, com {lidas.length} unidades. Juntamos os cardápios: o mesmo item nas unidades vira um item só, com um
                CMV só (o custo é da loja), e o preço de cada unidade fica guardado. Sem complementos.</>
            : <>Loja nova, ainda sem itens. Lido da unidade <b>{lidas[0]?.nome}</b>. Os itens entram com o nome e o preço atual do iFood,
                sem complementos. O CMV fica para preencher depois.</>}
        </p>
        {(previa.unidades || []).filter((u) => u.erro).map((u) => (
          <div key={u.merchantId} style={{ ...s.aviso, marginTop: 8 }}>{u.apelido}: {u.erro}</div>
        ))}
      </div>

      {multi && (
        <div style={{ display: "grid", gap: 10, gridTemplateColumns: "repeat(auto-fit, minmax(min(200px, 100%), 1fr))" }}>
          {[
            ["Em todas, mesmo preço", r.comunsIguais, cores.verde],
            ["Em todas, preço diferente", r.comunsDiferentes, cores.amarelo],
            ...exclusivos.map(([u, n]) => [`Só na ${u}`, n, cores.azul]),
          ].map(([t, n, c]) => (
            <div key={t} style={{ border: `1px solid ${cores.borda}`, borderRadius: 12, padding: "10px 14px", borderLeftWidth: 1 }}>
              <div style={{ ...s.suave, fontSize: 12.5 }}>{t}</div>
              <div style={{ fontSize: 22, fontWeight: 800, color: n ? c : undefined }}>{n ?? 0}</div>
            </div>
          ))}
        </div>
      )}

      <div style={{ display: "flex", flexWrap: "wrap", gap: 10, alignItems: "center", justifyContent: "space-between" }}>
        {multi ? (
          <Segmentado rotulo="Filtrar itens do cardápio" valor={filtro} onChange={setFiltro}
                      opcoes={[{ id: "TODOS", rotulo: "Todos", contagem: previa.itens.length },
                               { id: "DIFERENTE", rotulo: "Preço diferente", contagem: r.comunsDiferentes || 0 },
                               { id: "EXCLUSIVO", rotulo: "Só numa unidade", contagem: previa.itens.filter((i) => i.situacao === "EXCLUSIVO").length }]} />
        ) : (
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <span style={pilula(cores.cinza)}>{previa.itens.length} itens no iFood</span>
            {pausados > 0 && <span style={pilula(cores.amarelo)}>{pausados} pausados (desmarcados)</span>}
          </div>
        )}
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <span style={{ ...s.suave, fontSize: 13 }}>{marcados.size} selecionados</span>
          <button type="button" style={s.botaoSec} onClick={() => todos(true)}>Marcar todos</button>
          <button type="button" style={s.botaoSec} onClick={() => todos(false)}>Desmarcar todos</button>
        </div>
      </div>

      <div style={{ ...s.tabelaWrap, maxHeight: 520, overflowY: "auto", border: `1px solid ${cores.borda}`, borderRadius: 12 }}>
        <table style={s.tabela}>
          <thead>
            <tr>
              <th style={{ ...s.th, width: 40 }}></th>
              <th style={s.th}>Item no iFood</th>
              {multi
                ? lidas.map((u) => <th key={u.merchantId} style={{ ...s.th, textAlign: "right", whiteSpace: "nowrap" }} title={u.nome}>{u.apelido}</th>)
                : <th style={{ ...s.th, textAlign: "right" }}>Preço no iFood</th>}
            </tr>
          </thead>
          <tbody>
            {categorias.map(([cat, itens]) => [
              <tr key={`c-${cat}`}>
                <td colSpan={2 + Math.max(lidas.length, 1)} style={{ ...s.td, fontSize: 12, fontWeight: 700, textTransform: "uppercase", ...s.suave }}>
                  {cat} · {itens.length} {itens.length === 1 ? "item" : "itens"}
                </td>
              </tr>,
              ...itens.map((i) => {
                const marcado = marcados.has(i.chave);
                const sit = SITUACAO[i.situacao];
                const so = i.situacao === "EXCLUSIVO" ? i.ofertas.map((o) => apelido[o.merchantId]).join(", ") : null;
                return (
                  <tr key={i.chave} onClick={() => alternar(i.chave)} style={{ cursor: "pointer", opacity: marcado ? 1 : 0.55 }}>
                    <td style={s.td}>
                      <input type="checkbox" checked={marcado} onChange={() => alternar(i.chave)}
                             onClick={(e) => e.stopPropagation()} aria-label={`Importar ${i.nome}`} />
                    </td>
                    <td style={s.td}>
                      <b>{i.nome}</b>
                      {i.pausado && <span style={{ ...pilula(cores.amarelo), marginLeft: 6 }}>pausado</span>}
                      {multi && sit && <span style={{ ...pilula(sit.cor), marginLeft: 6 }}>{sit.texto}</span>}
                      {multi && so && <span style={{ ...pilula(cores.azul), marginLeft: 6 }}>só {so}</span>}
                      {i.descricao && <div style={{ ...s.suave, fontSize: 12 }}>{i.descricao}</div>}
                    </td>
                    {multi
                      ? lidas.map((u) => {
                          const o = i.ofertas.find((x) => x.merchantId === u.merchantId);
                          return (
                            <td key={u.merchantId} style={{ ...s.td, textAlign: "right", whiteSpace: "nowrap" }}>
                              {o ? reais(o.preco) : <span style={{ ...s.suave, fontSize: 12.5 }}>não vende</span>}
                            </td>
                          );
                        })
                      : <td style={{ ...s.td, textAlign: "right", whiteSpace: "nowrap" }}>{reais(i.ofertas[0]?.preco)}</td>}
                  </tr>
                );
              }),
            ])}
            {visiveis.length === 0 && (
              <tr><td colSpan={2 + Math.max(lidas.length, 1)} style={{ ...s.td, ...s.vazio }}>Nenhum item neste filtro.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
        <span style={s.suave}><b>{marcados.size} itens</b> serão criados nesta loja{multi ? ", com o preço de cada unidade" : ""}</span>
        <button type="button" style={s.botao} disabled={ocupado || marcados.size === 0} onClick={importar}>
          {ocupado ? "Importando…" : `Importar ${marcados.size} itens`}
        </button>
      </div>
    </div>
  );
}
