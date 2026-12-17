import { useEffect, useMemo, useState } from "react";
import { cmvApi } from "../../services/api";
import { cores, pilula, s } from "../monitor/ui";
import { reais } from "../cardapio/Controles";

// Loja nova (ainda sem itens): escolhe quais itens do cardápio do iFood entram na calculadora, com o preço atual.
// Sem complementos; pausados ficam desmarcados.
export default function ImportarIfood({ lojaId, onImportado }) {
  const [previa, setPrevia] = useState(null);
  const [erro, setErro] = useState("");
  const [marcados, setMarcados] = useState(new Set());
  const [ocupado, setOcupado] = useState(false);

  useEffect(() => {
    cmvApi.cardapioIfood(lojaId).then((p) => {
      setPrevia(p);
      setMarcados(new Set(p.itens.filter((i) => !i.pausado).map((i) => i.ifoodId)));
    }).catch((e) => setErro(e.message));
  }, [lojaId]);

  const categorias = useMemo(() => {
    const m = new Map();
    (previa?.itens || []).forEach((i) => {
      if (!m.has(i.categoria)) m.set(i.categoria, []);
      m.get(i.categoria).push(i);
    });
    return [...m.entries()];
  }, [previa]);

  if (erro) return <div style={s.erro}>{erro}</div>;
  if (!previa) return <div style={s.card}><span style={s.suave}>Lendo o cardápio do iFood…</span></div>;
  if (!previa.podeImportar) {
    return previa.motivo && previa.itens.length === 0 ? <div style={s.aviso}>{previa.motivo}</div> : null;
  }

  const total = previa.itens.length;
  const pausados = previa.itens.filter((i) => i.pausado).length;
  function alternar(id) {
    setMarcados((m) => {
      const n = new Set(m);
      if (n.has(id)) n.delete(id); else n.add(id);
      return n;
    });
  }
  function todos(marcar) {
    setMarcados(marcar ? new Set(previa.itens.map((i) => i.ifoodId)) : new Set());
  }
  async function importar() {
    setOcupado(true);
    setErro("");
    try {
      const r = await cmvApi.importarIfood(lojaId, [...marcados]);
      onImportado(r);
    } catch (e) {
      setErro(e.message);
      setOcupado(false);
    }
  }

  return (
    <div style={{ ...s.card, display: "grid", gap: 14 }}>
      <div>
        <h3 style={{ ...s.cardTitulo, margin: 0 }}>Importar o cardápio do iFood</h3>
        <p style={{ ...s.suave, margin: "4px 0 0" }}>
          Loja nova, ainda sem itens. Lido da unidade <b>{previa.unidade}</b>
          {previa.lidoEm && ` em ${new Date(previa.lidoEm).toLocaleString("pt-BR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" })}`}.
          Os itens entram com o nome e o preço atual do iFood, sem complementos. O CMV fica para preencher depois.
        </p>
      </div>
      <div style={{ display: "flex", flexWrap: "wrap", gap: 8, alignItems: "center", justifyContent: "space-between" }}>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
          <span style={pilula(cores.cinza)}>{total} itens no iFood</span>
          <span style={pilula(cores.azul)}>{marcados.size} selecionados</span>
          {pausados > 0 && <span style={pilula(cores.amarelo)}>{pausados} pausados no iFood (desmarcados)</span>}
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          <button type="button" style={s.botaoSec} onClick={() => todos(true)}>Marcar todos</button>
          <button type="button" style={s.botaoSec} onClick={() => todos(false)}>Desmarcar todos</button>
        </div>
      </div>
      <div style={{ ...s.tabelaWrap, maxHeight: 520, overflowY: "auto" }}>
        <table style={s.tabela}>
          <thead>
            <tr>
              <th style={{ ...s.th, width: 40 }}></th>
              <th style={s.th}>Item no iFood</th>
              <th style={{ ...s.th, textAlign: "right" }}>Preço no iFood</th>
            </tr>
          </thead>
          <tbody>
            {categorias.map(([cat, itens]) => [
              <tr key={`c-${cat}`}>
                <td colSpan={3} style={{ ...s.td, fontSize: 12, fontWeight: 700, textTransform: "uppercase", ...s.suave }}>
                  {cat} · {itens.length} {itens.length === 1 ? "item" : "itens"}
                </td>
              </tr>,
              ...itens.map((i) => (
                <tr key={i.ifoodId} onClick={() => alternar(i.ifoodId)} style={{ cursor: "pointer", opacity: marcados.has(i.ifoodId) ? 1 : 0.6 }}>
                  <td style={s.td}>
                    <input type="checkbox" checked={marcados.has(i.ifoodId)} onChange={() => alternar(i.ifoodId)}
                           onClick={(e) => e.stopPropagation()} aria-label={`Importar ${i.nome}`} />
                  </td>
                  <td style={s.td}>
                    <b>{i.nome}</b> {i.pausado && <span style={pilula(cores.amarelo)}>pausado</span>}
                    {i.descricao && <div style={{ ...s.suave, fontSize: 12 }}>{i.descricao}</div>}
                  </td>
                  <td style={{ ...s.td, textAlign: "right", whiteSpace: "nowrap" }}>{reais(i.preco)}</td>
                </tr>
              )),
            ])}
          </tbody>
        </table>
      </div>
      <div style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
        <span style={s.suave}><b>{marcados.size} itens</b> serão criados nesta loja</span>
        <button type="button" style={s.botao} disabled={ocupado || marcados.size === 0} onClick={importar}>
          {ocupado ? "Importando…" : `Importar ${marcados.size} itens`}
        </button>
      </div>
    </div>
  );
}
