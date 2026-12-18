import { cores } from "./monitor/ui";

// Filtro em pílulas (controle segmentado): um trilho claro com a opção escolhida em destaque.
// opcoes: [{ id, rotulo, contagem? }]
export default function Segmentado({ opcoes, valor, onChange, rotulo = "Filtro" }) {
  return (
    <div role="radiogroup" aria-label={rotulo}
         style={{ display: "inline-flex", flexWrap: "wrap", gap: 4, padding: 4, borderRadius: 12,
                  background: cores.campo, border: `1px solid ${cores.borda}` }}>
      {opcoes.map((o) => {
        const ativo = o.id === valor;
        return (
          <button key={o.id} type="button" role="radio" aria-checked={ativo} onClick={() => onChange(o.id)}
                  style={{ display: "inline-flex", alignItems: "center", gap: 6, minHeight: 34, padding: "6px 12px",
                           border: "none", borderRadius: 9, cursor: "pointer", fontSize: 14, fontFamily: "inherit",
                           fontWeight: ativo ? 700 : 500, color: ativo ? cores.texto : cores.textoSuave,
                           background: ativo ? cores.card : "transparent",
                           boxShadow: ativo ? "0 1px 3px rgba(42,32,25,0.14)" : "none" }}>
            {o.rotulo}
            {o.contagem != null && (
              <span style={{ minWidth: 20, padding: "1px 7px", borderRadius: 999, fontSize: 12, fontWeight: 700,
                             background: ativo ? cores.destaque : cores.borda, color: ativo ? "#FFFFFF" : cores.textoSuave }}>
                {o.contagem}
              </span>
            )}
          </button>
        );
      })}
    </div>
  );
}
