import { useCallback, useEffect, useMemo, useState } from "react";
import { food99Api } from "../../services/api";
import { botao, caixa, campo, cor, dataCurta, inteiro, percentual, reais } from "./fmt";

// 99Food (Open Platform, só leitura): lojas vinculadas ao nosso app, link de autorização para o restaurante,
// coleta do financeiro e os números por loja e dia. A 99 libera os dados com até 2 dias de atraso.

const iso = (d) => d.toISOString().slice(0, 10);

function quando(v) {
  if (!v) return "nunca";
  return new Date(v).toLocaleString("pt-BR", { timeZone: "America/Sao_Paulo", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });
}

/** Loja da 99 → loja do painel, para o boletim somar iFood e 99 (ou mostrar só a 99). */
function VinculosPainel() {
  const [dados, setDados] = useState(null);
  const [msg, setMsg] = useState("");

  const carregar = useCallback(() => {
    food99Api.vinculos().then(setDados).catch((e) => setMsg(e.message));
  }, []);

  useEffect(() => {
    carregar();
  }, [carregar]);

  async function trocar(shopId, chave) {
    setMsg("Salvando...");
    try {
      await food99Api.vincular(shopId, chave);
      setMsg("Vínculo salvo");
      carregar();
    } catch (e) {
      setMsg(e.message);
    }
  }

  async function automatico() {
    setMsg("Procurando pelo nome...");
    try {
      const r = await food99Api.vincularAutomatico();
      setMsg(`${r.vinculadas} loja(s) ligadas a uma loja do painel`);
      carregar();
    } catch (e) {
      setMsg(e.message);
    }
  }

  const vinculos = dados?.vinculos || [];
  const opcoes = dados?.opcoes || [];
  return (
    <div style={{ ...caixa, display: "grid", gap: 10 }}>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <div style={{ fontWeight: 700 }}>Lojas no boletim</div>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>
          ligue cada loja da 99 à mesma loja do iFood para o boletim somar as duas; sem par, ela aparece sozinha como loja da 99
        </span>
        <button style={{ ...botao, marginLeft: "auto", background: cor.campo, border: `1px solid ${cor.bordaCampo}` }} onClick={automatico}>
          Ligar pelo nome
        </button>
      </div>
      {msg && <div style={{ fontSize: 12, color: cor.textoSuave }}>{msg}</div>}
      {vinculos.length === 0 && <div style={{ fontSize: 13, color: cor.textoSuave }}>Nenhuma loja da 99 coletada ainda.</div>}
      {vinculos.map((v) => (
        <div key={v.shopId} style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap", fontSize: 13,
                                     padding: "6px 0", borderTop: `1px solid ${cor.grade}` }}>
          <span style={{ fontWeight: 600, minWidth: 220 }}>{v.nome || v.shopId}</span>
          <span style={{ color: cor.textoSuave }}>→</span>
          <select value={v.chave?.startsWith("99:") ? "" : v.chave || ""} onChange={(e) => trocar(v.shopId, e.target.value)}
                  style={{ ...campo, maxWidth: 340 }}>
            <option value="">Só 99 (loja separada)</option>
            {opcoes.map((o) => <option key={o.chave} value={o.chave}>{o.nome}</option>)}
          </select>
          <span style={{ fontSize: 11, color: v.metodo === "MANUAL" ? cor.verde : cor.textoSuave }}>
            {v.metodo === "MANUAL" ? "definido à mão" : v.metodo === "NOME" ? "pelo nome — confira" : "sem par"}
          </span>
        </div>
      ))}
    </div>
  );
}

export default function Food99() {
  const [sit, setSit] = useState(null);
  const [dias, setDias] = useState([]);
  const [link, setLink] = useState("");
  const [diag, setDiag] = useState(null);
  const [msg, setMsg] = useState("");
  const [erro, setErro] = useState("");
  const hoje = new Date();
  const [de, setDe] = useState(iso(new Date(hoje.getFullYear(), hoje.getMonth(), 1)));
  const [ate, setAte] = useState(iso(new Date(hoje.getTime() - 86400000)));

  const carregar = useCallback(() => {
    Promise.all([food99Api.situacao(), food99Api.dias(de, ate)])
      .then(([s, d]) => {
        setSit(s);
        setDias(d);
        setErro("");
      })
      .catch((e) => setErro(e.message));
  }, [de, ate]);

  useEffect(() => {
    carregar();
  }, [carregar]);

  const porLoja = useMemo(() => {
    const m = new Map();
    for (const d of dias) {
      const a = m.get(d.shopId) || { loja: d.loja, pedidos: 0, cancelados: 0, valorItens: 0, liquido: 0, comissao: 0, taxas: 0,
        ofertas: 0, offline: 0, outros: 0, dias: 0 };
      a.pedidos += d.pedidos;
      a.cancelados += d.cancelados;
      a.valorItens += Number(d.valorItens);
      a.liquido += Number(d.liquido);
      a.comissao += Number(d.comissao);
      a.taxas += Number(d.taxaPagamento) + Number(d.taxaEntrega);
      a.ofertas += Number(d.descontoLoja) + Number(d.subsidio99);
      // a 99 manda o recebido direto (vale/dinheiro) negativo, como desconto do repasse; aqui entra como valor recebido
      a.offline += Math.abs(Number(d.valeRefeicao)) + Math.abs(Number(d.dinheiro));
      a.outros += Number(d.outrosLancamentos);
      a.dias += 1;
      m.set(d.shopId, a);
    }
    return [...m.values()].sort((x, y) => y.valorItens - x.valorItens);
  }, [dias]);

  async function gerarLink() {
    setErro("");
    try {
      const r = await food99Api.link();
      setLink(r.url);
    } catch (e) {
      setErro(e.message);
    }
  }

  async function coletar(comPeriodo) {
    setErro("");
    try {
      const r = await food99Api.coletar(comPeriodo ? de : undefined, comPeriodo ? ate : undefined);
      setMsg(`${r.mensagem}. Atualize a tela em alguns minutos.`);
      setTimeout(carregar, 3000);
    } catch (e) {
      setErro(e.message);
    }
  }

  if (sit && !sit.configurado) {
    return (
      <div style={{ ...caixa, display: "grid", gap: 8 }}>
        <div style={{ fontWeight: 700 }}>99Food ainda não configurada</div>
        <div style={{ fontSize: 13, color: cor.textoSuave }}>
          Quando a 99 aprovar o nosso app, coloque <code>FOOD99_APP_ID</code> e <code>FOOD99_APP_SECRET</code> nas variáveis do
          Railway. Depois disso aparecem aqui o link de autorização para os restaurantes, as lojas vinculadas e os números
          do financeiro.
        </div>
      </div>
    );
  }

  const vinculadas = (sit?.lojas || []).filter((l) => l.vinculada);

  return (
    <div style={{ display: "grid", gap: 16, gridTemplateColumns: "minmax(0, 1fr)" }}>
      <div style={{ ...caixa, display: "grid", gap: 10 }}>
        <div style={{ fontWeight: 700 }}>Vincular loja</div>
        <div style={{ fontSize: 13, color: cor.textoSuave }}>
          Gere o link e mande para o dono da loja (precisa ser o super-admin da loja na 99). Ele entra, escolhe a loja
          certa e clica em Autorizar. O link vale 7 dias e não mexe no PDV nem nos pedidos.
        </div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <button style={botao} onClick={gerarLink}>Gerar link de autorização</button>
          {link && (
            <button style={{ ...botao, background: cor.campo, border: `1px solid ${cor.bordaCampo}` }}
                    onClick={() => navigator.clipboard?.writeText(link)}>Copiar link</button>
          )}
        </div>
        {link && <code style={{ fontSize: 12, wordBreak: "break-all", color: cor.textoSuave }}>{link}</code>}
      </div>

      <div style={{ ...caixa, display: "grid", gap: 10 }}>
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <div style={{ fontWeight: 700 }}>Lojas no app ({vinculadas.length} vinculada{vinculadas.length === 1 ? "" : "s"})</div>
          <button style={{ ...botao, marginLeft: "auto" }} onClick={() => coletar(false)} disabled={sit?.rodando}>
            {sit?.rodando ? "Coletando..." : "Coletar últimos dias"}
          </button>
        </div>
        {msg && <div style={{ fontSize: 13, color: cor.verde }}>{msg}</div>}
        {sit?.ultimaColeta?.quando && (
          <div style={{ fontSize: 12, color: cor.textoSuave }}>
            Última coleta {quando(sit.ultimaColeta.quando)}: {sit.ultimaColeta.lojas} loja(s) vinculada(s) lida(s),{" "}
            {sit.ultimaColeta.lancamentos} lançamento(s)
            {(sit.ultimaColeta.erros || []).map((e) => (
              <div key={e} style={{ color: cor.ruim, wordBreak: "break-word" }}>{e}</div>
            ))}
          </div>
        )}
        <div>
          <button style={{ ...botao, background: cor.campo, border: `1px solid ${cor.bordaCampo}` }}
                  onClick={() => food99Api.diagnostico().then(setDiag).catch((e) => setErro(e.message))}>
            Diagnóstico (resposta da 99)
          </button>
        </div>
        {diag && (
          <pre style={{ fontSize: 11, whiteSpace: "pre-wrap", wordBreak: "break-all", background: cor.campo, padding: 10,
                        borderRadius: 8, maxHeight: 400, overflow: "auto" }}>{JSON.stringify(diag, null, 2)}</pre>
        )}
        {(sit?.lojas || []).length === 0 && <div style={{ fontSize: 13, color: cor.textoSuave }}>Nenhuma loja ainda. Rode uma coleta depois que a loja autorizar.</div>}
        {(sit?.lojas || []).map((l) => (
          <div key={l.shop_id} style={{ fontSize: 13, display: "flex", gap: 8, flexWrap: "wrap" }}>
            <span style={{ fontWeight: 600 }}>{l.nome || l.shop_id}</span>
            <span style={{ color: l.vinculada ? cor.verde : cor.textoSuave }}>{l.vinculada ? "vinculada" : "autorizou, sem vínculo"}</span>
            <span style={{ color: cor.textoSuave }}>· coleta {quando(l.ultima_coleta)}{l.ultimo_dia ? ` · dados até ${dataCurta(l.ultimo_dia)}` : ""}</span>
            {l.erro && <span style={{ color: cor.ruim }}>· {l.erro}</span>}
          </div>
        ))}
      </div>

      <VinculosPainel />

      <div style={{ ...caixa, display: "grid", gap: 10 }}>
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <div style={{ fontWeight: 700 }}>Financeiro por loja</div>
          <input type="date" style={campo} value={de} onChange={(e) => setDe(e.target.value)} />
          <span style={{ color: cor.textoSuave }}>a</span>
          <input type="date" style={campo} value={ate} onChange={(e) => setAte(e.target.value)} />
          <button style={{ ...botao, background: cor.campo, border: `1px solid ${cor.bordaCampo}` }} onClick={() => coletar(true)}>
            Recoletar este período
          </button>
        </div>
        <div style={{ fontSize: 12, color: cor.textoSuave }}>
          Valores da 99 (Get Bill Data), por data do pedido; a 99 libera com até 2 dias de atraso. Conferido com o
          Portal da 99 (Placid, novembro). Custo = 1 − (repasse + recebido direto pela loja) ÷ valor dos itens.
        </div>
        {erro && <div style={{ color: cor.ruim, fontSize: 13 }}>{erro}</div>}
        {porLoja.length === 0 ? (
          <div style={{ fontSize: 13, color: cor.textoSuave }}>Sem dados no período.</div>
        ) : (
          <div style={{ overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13 }}>
              <thead>
                <tr style={{ color: cor.textoSuave, textAlign: "right" }}>
                  <th style={{ textAlign: "left", padding: 6 }}>Loja</th>
                  <th style={{ padding: 6 }}>Pedidos</th>
                  <th style={{ padding: 6 }}>Cancelados</th>
                  <th style={{ padding: 6 }}>Valor dos itens</th>
                  <th style={{ padding: 6 }}>Ofertas da loja</th>
                  <th style={{ padding: 6 }}>Comissão</th>
                  <th style={{ padding: 6 }}>Taxas</th>
                  <th style={{ padding: 6 }}>Outros</th>
                  <th style={{ padding: 6 }}>Repasse da 99</th>
                  <th style={{ padding: 6 }}>Recebido direto</th>
                  <th style={{ padding: 6 }}>Custo 99</th>
                </tr>
              </thead>
              <tbody>
                {porLoja.map((l) => (
                  <tr key={l.loja} style={{ borderTop: `1px solid ${cor.borda}`, textAlign: "right" }}>
                    <td style={{ textAlign: "left", padding: 6 }}>{l.loja}</td>
                    <td style={{ padding: 6 }}>{inteiro(l.pedidos)}</td>
                    <td style={{ padding: 6 }}>{inteiro(l.cancelados)}</td>
                    <td style={{ padding: 6 }}>{reais(l.valorItens)}</td>
                    <td style={{ padding: 6 }}>{reais(l.ofertas)}</td>
                    <td style={{ padding: 6 }}>{reais(l.comissao)}</td>
                    <td style={{ padding: 6 }}>{reais(l.taxas)}</td>
                    <td style={{ padding: 6 }}>{reais(l.outros)}</td>
                    <td style={{ padding: 6 }}>{reais(l.liquido)}</td>
                    <td style={{ padding: 6 }}>{reais(l.offline)}</td>
                    <td style={{ padding: 6 }}>{l.valorItens > 0 ? percentual(1 - (l.liquido + l.offline) / l.valorItens) : "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
