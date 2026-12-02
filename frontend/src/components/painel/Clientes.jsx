import { useState } from "react";
import { clientesApi } from "../../services/api";
import { botao, caixa, campo, cor } from "./fmt";
import { ListaMarcavel } from "./SeletorLojas";

/** Cadastro de clientes (donos) e das lojas de cada um, para filtrar e somar no painel. */
export default function Clientes({ clientes, lojas, onMudou }) {
  const [editando, setEditando] = useState(null); // { id?, nome, chaves }
  const [apagando, setApagando] = useState(null);
  const [msg, setMsg] = useState("");
  const [ocupado, setOcupado] = useState(false);

  if (!clientes) return <div style={{ color: cor.textoSuave }}>Carregando clientes...</div>;

  const nomeLoja = (c) => lojas.find((l) => l.chave === c)?.nome;
  const donoPorChave = new Map();
  clientes.forEach((c) => c.chaves.forEach((k) => donoPorChave.set(k, c)));
  const semCliente = lojas.filter((l) => !donoPorChave.has(l.chave));

  async function executar(acao, sucesso) {
    setOcupado(true);
    setMsg("");
    try {
      const r = await acao();
      setMsg(typeof sucesso === "function" ? sucesso(r) : sucesso);
      onMudou();
      return true;
    } catch (e) {
      setMsg(e.message);
      return false;
    } finally {
      setOcupado(false);
    }
  }

  async function salvar() {
    const { id, nome, chaves } = editando;
    const ok = await executar(
      () => (id ? clientesApi.atualizar(id, { nome, chaves }) : clientesApi.criar(nome, chaves)),
      id ? "Cliente atualizado" : "Cliente criado",
    );
    if (ok) setEditando(null);
  }

  async function apagar(c) {
    await executar(() => clientesApi.apagar(c.id), `"${c.nome}" apagado (as lojas ficaram sem cliente)`);
    setApagando(null);
  }

  function importar() {
    executar(clientesApi.importarBi,
      (r) => (r.criados || r.lojasLigadas
        ? `Do BI: ${r.criados} cliente(s) criado(s) e ${r.lojasLigadas} loja(s) ligada(s). Confira abaixo e ajuste o que precisar.`
        : "Nada novo no BI: as lojas de lá já têm cliente."));
  }

  return (
    <div style={{ display: "grid", gap: 16, minWidth: 0 }}>
      <div style={{ ...caixa, display: "flex", gap: 12, alignItems: "center", flexWrap: "wrap" }}>
        <div style={{ flex: "1 1 260px", fontSize: 13, color: cor.textoSuave }}>
          Ligue as lojas ao cliente (dono) para filtrar a carteira e somar todas as lojas dele no boletim.
          {" "}<b style={{ color: cor.texto }}>{clientes.length}</b> cliente(s) · <b style={{ color: semCliente.length ? cor.ruim : cor.texto }}>{semCliente.length}</b> loja(s) sem cliente.
        </div>
        <button style={{ ...botao, background: cor.campo, color: cor.texto, border: `1px solid ${cor.bordaCampo}` }} disabled={ocupado} onClick={importar}
                title="Cria um cliente para cada loja do BI antigo e liga as lojas que ainda não têm cliente">
          Sugerir pelo BI
        </button>
        <button style={botao} disabled={ocupado} onClick={() => setEditando({ nome: "", chaves: [] })}>+ Novo cliente</button>
      </div>

      {msg && <div style={{ fontSize: 13, color: cor.textoSuave }}>{msg}</div>}

      {editando && (
        <div style={{ ...caixa, display: "grid", gap: 12, borderColor: cor.destaque }}>
          <div style={{ fontWeight: 700 }}>{editando.id ? `Editar ${editando.nomeOriginal}` : "Novo cliente"}</div>
          <label style={{ display: "grid", gap: 4, fontSize: 13 }}>
            Nome do cliente
            <input value={editando.nome} onChange={(e) => setEditando({ ...editando, nome: e.target.value })}
                   placeholder="Ex.: Brubs (Bruno)" style={{ ...campo, maxWidth: 360 }} autoFocus />
          </label>
          <div style={{ fontSize: 13 }}>Lojas deste cliente</div>
          <ListaMarcavel opcoes={lojas} marcadas={editando.chaves} onChange={(chaves) => setEditando({ ...editando, chaves })}
                         donoDe={(k) => { const d = donoPorChave.get(k); return d && d.id !== editando.id ? d.nome : null; }} />
          <div style={{ fontSize: 12, color: cor.textoSuave }}>
            Cada loja pertence a um cliente só: marcar uma loja que está em outro cliente muda ela de dono.
          </div>
          <div style={{ display: "flex", gap: 8 }}>
            <button style={botao} disabled={ocupado || !editando.nome.trim()} onClick={salvar}>Salvar</button>
            <button style={{ ...botao, background: "none", color: cor.texto }} onClick={() => setEditando(null)}>Cancelar</button>
          </div>
        </div>
      )}

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(min(300px, 100%), 1fr))", gap: 12 }}>
        {clientes.map((c) => (
          <div key={c.id} style={{ ...caixa, display: "grid", gap: 8, alignContent: "start" }}>
            <div style={{ display: "flex", alignItems: "baseline", gap: 8 }}>
              <div style={{ fontWeight: 700, flex: 1, overflowWrap: "anywhere" }}>{c.nome}</div>
              <span style={{ fontSize: 12, color: cor.textoSuave, whiteSpace: "nowrap" }}>{c.chaves.length} loja(s)</span>
            </div>
            <div style={{ display: "grid", gap: 2, fontSize: 13 }}>
              {c.chaves.length === 0 && <span style={{ color: cor.textoSuave }}>Nenhuma loja ligada.</span>}
              {c.chaves.map((k) => (
                <span key={k} style={{ overflowWrap: "anywhere", color: nomeLoja(k) ? cor.texto : cor.textoSuave }}>
                  • {nomeLoja(k) || `${k} (sem dados no período)`}
                </span>
              ))}
            </div>
            {apagando === c.id ? (
              <div style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, flexWrap: "wrap" }}>
                Apagar este cliente?
                <button style={{ ...botao, background: cor.ruim, padding: "5px 10px" }} disabled={ocupado} onClick={() => apagar(c)}>Apagar</button>
                <button style={{ ...botao, background: "none", color: cor.texto, padding: "5px 10px" }} onClick={() => setApagando(null)}>Não</button>
              </div>
            ) : (
              <div style={{ display: "flex", gap: 12, fontSize: 13 }}>
                <button style={link} onClick={() => setEditando({ id: c.id, nome: c.nome, nomeOriginal: c.nome, chaves: [...c.chaves] })}>Editar</button>
                <button style={{ ...link, color: cor.ruim }} onClick={() => setApagando(c.id)}>Apagar</button>
              </div>
            )}
          </div>
        ))}
      </div>

      {semCliente.length > 0 && (
        <div style={caixa}>
          <div style={{ fontWeight: 700, marginBottom: 8 }}>Lojas sem cliente ({semCliente.length})</div>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
            {semCliente.map((l) => (
              <span key={l.chave} style={{ fontSize: 12, padding: "3px 10px", borderRadius: 999, border: `1px solid ${cor.borda}`, background: cor.campo }}>
                {l.nome}
              </span>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

const link = { background: "none", border: "none", padding: 0, color: cor.destaque, cursor: "pointer", fontWeight: 600 };
