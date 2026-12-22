import { useEffect, useState } from "react";
import { painelApi } from "../../services/api";
import { dataHora } from "../monitor/ui";
import { caixa, cor } from "./fmt";

// Situação do robô do Portal do iFood (robo-portal/): sessão, últimas execuções e o que falta ler.

const SITUACAO = {
  OK: { texto: "concluída", cor: cor.bom },
  PARCIAL: { texto: "parcial (continua na próxima)", cor: "#A36A00" },
  SESSAO_EXPIRADA: { texto: "login expirado", cor: cor.ruim },
  ERRO: { texto: "erro", cor: cor.ruim },
  RODANDO: { texto: "rodando", cor: cor.destaque },
};

export default function RoboPortal() {
  const [d, setD] = useState(null);
  const [erro, setErro] = useState("");
  useEffect(() => {
    painelApi.roboPortal().then(setD).catch((e) => setErro(e.message));
  }, []);
  if (erro) return null;
  if (!d) return null;
  const expirada = !d.sessaoSalvaEm || d.sessaoExpiradaEm;
  const ult = d.execucoes?.[0];
  return (
    <div style={{ ...caixa, display: "grid", gap: 10 }}>
      <div style={{ display: "flex", gap: "4px 10px", alignItems: "baseline", flexWrap: "wrap" }}>
        <b>Robô do Portal do iFood</b>
        <span style={{ fontSize: 12.5, color: cor.textoSuave }}>
          lê a conversão e as visitas (Desempenho › Cardápio) e preenche o que falta no site
        </span>
      </div>
      {!d.configurado ? (
        <div style={{ fontSize: 13, color: cor.textoSuave }}>
          Ainda não configurado: faltam as variáveis <code>ROBO_PORTAL_TOKEN</code> e <code>ROBO_PORTAL_CHAVE</code> no backend
          (passo a passo em <code>robo-portal/README.md</code>).
        </div>
      ) : (
        <>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", fontSize: 13 }}>
            <span style={{ fontWeight: 700, borderRadius: 10, padding: "3px 10px", color: "#fff", background: expirada ? cor.ruim : cor.bom }}>
              {expirada ? "login do Portal pendente" : "login do Portal ativo"}
            </span>
            {d.pendentes != null && <span style={{ color: cor.textoSuave }}>{d.pendentes} leituras na fila</span>}
            {d.funilUltimaLeitura && <span style={{ color: cor.textoSuave }}>última leitura {dataHora(d.funilUltimaLeitura)} · {d.funilLeituras} no total</span>}
          </div>
          {expirada && (
            <div style={{ fontSize: 13, background: "rgba(201,83,30,0.08)", border: "1px solid rgba(201,83,30,0.3)", borderRadius: 10, padding: "8px 12px" }}>
              {d.sessaoSalvaEm ? `O login do Portal expirou em ${dataHora(d.sessaoExpiradaEm)}.` : "O robô ainda não tem login do Portal."}{" "}
              No seu computador, na pasta <code>robo-portal</code>, rode <code>python login.py</code> e entre no Portal na janela que abrir.
            </div>
          )}
          {ult && (
            <div style={{ display: "grid", gap: 4, fontSize: 12.5 }}>
              {d.execucoes.slice(0, 5).map((e) => {
                const s = SITUACAO[e.situacao] || { texto: e.situacao, cor: cor.textoSuave };
                return (
                  <div key={e.id} style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
                    <span style={{ minWidth: 120 }}>{dataHora(e.inicio)}</span>
                    <b style={{ color: s.cor }}>{s.texto}</b>
                    <span style={{ color: cor.textoSuave }}>{e.ok} lidas · {e.erros} com erro · {e.tarefas} na fila</span>
                    {e.mensagem && <span title={e.mensagem} style={{ color: cor.textoSuave, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap", maxWidth: 420 }}>{e.mensagem.split("\n")[0]}</span>}
                  </div>
                );
              })}
            </div>
          )}
        </>
      )}
    </div>
  );
}
