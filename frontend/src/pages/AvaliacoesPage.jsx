import { useCallback, useEffect, useState } from "react";
import { avaliacoesApi } from "../services/api";
import { botao, caixa, campo, cor, inteiro } from "../components/painel/fmt";
import useMobile from "../hooks/useMobile";

// Avaliações das lojas no iFood (módulo Review): nota, lista, detalhes e resposta ao cliente.

const POLITICA = "https://comunidade.ifood.com.br/t/conheca-nossa-politica-de-avaliacoes-de-pedidos/87541";
const MIN = 10;
const MAX = 300;
const TAMANHOS = [10, 20, 50, 100];
const PRAZO_DIAS = 5;

const STATUS = {
  CREATED: { rotulo: "Recebida", cor: cor.cinza },
  NOT_REPLIED: { rotulo: "Aguardando resposta", cor: "#C9531E" },
  REPLIED: { rotulo: "Respondida", cor: cor.azul },
  PUBLISHED: { rotulo: "Publicada", cor: cor.verde },
  DISCARDED: { rotulo: "Descartada", cor: cor.cinza },
  INVALID: { rotulo: "Inválida", cor: cor.cinza },
};

const FILTROS = [
  { id: "", rotulo: "Todos os status" },
  { id: "NOT_REPLIED", rotulo: "Aguardando resposta" },
  { id: "REPLIED", rotulo: "Respondidas" },
  { id: "PUBLISHED", rotulo: "Publicadas" },
];

function isoDia(d) {
  return d.toISOString().slice(0, 10);
}

function dataHora(v) {
  if (!v) return "—";
  const d = new Date(v);
  if (Number.isNaN(d.getTime())) return String(v);
  return d.toLocaleString("pt-BR", { day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit" });
}

/** Prazo de 5 dias para responder, contado da criação. */
function prazo(createdAt) {
  const d = new Date(createdAt);
  if (Number.isNaN(d.getTime())) return null;
  const fim = new Date(d.getTime() + PRAZO_DIAS * 86400000);
  const horas = Math.round((fim.getTime() - Date.now()) / 3600000);
  return { fim, horas };
}

function Estrelas({ nota }) {
  const n = Math.round(Number(nota) || 0);
  return (
    <span aria-label={`${nota ?? "—"} de 5 estrelas`} style={{ color: "#EA1D2C", letterSpacing: 1, fontSize: 15 }}>
      {"★".repeat(n)}<span style={{ color: cor.grade }}>{"★".repeat(Math.max(0, 5 - n))}</span>
    </span>
  );
}

function Chip({ children, corBorda }) {
  return (
    <span style={{ fontSize: 11, padding: "2px 8px", borderRadius: 999, border: `1px solid ${corBorda || cor.borda}`,
                   color: corBorda || cor.textoSuave, whiteSpace: "nowrap" }}>{children}</span>
  );
}

function Resumo({ titulo, valor, nota }) {
  return (
    <div style={{ ...caixa, padding: "12px 14px" }}>
      <div style={{ fontSize: 11, letterSpacing: ".05em", textTransform: "uppercase", color: cor.textoSuave }}>{titulo}</div>
      <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{valor}</div>
      {nota && <div style={{ fontSize: 12, color: cor.textoSuave }}>{nota}</div>}
    </div>
  );
}

function Resposta({ merchantId, avaliacao, onRespondida }) {
  const [texto, setTexto] = useState("");
  const [enviando, setEnviando] = useState(false);
  const [erro, setErro] = useState("");
  const n = texto.trim().length;
  const valido = n >= MIN && n <= MAX;
  async function enviar(e) {
    e.preventDefault();
    if (!valido) return;
    setEnviando(true);
    setErro("");
    try {
      await avaliacoesApi.responder(merchantId, avaliacao.id, texto.trim());
      setTexto("");
      onRespondida();
    } catch (er) {
      setErro(er.message || "Não foi possível enviar a resposta.");
    } finally {
      setEnviando(false);
    }
  }
  return (
    <form onSubmit={enviar} style={{ display: "grid", gap: 6 }}>
      <label style={{ fontSize: 12, color: cor.textoSuave }} htmlFor={`resp-${avaliacao.id}`}>
        Responder ao cliente (de {MIN} a {MAX} caracteres; sem dados pessoais, links ou ofensas)
      </label>
      <textarea id={`resp-${avaliacao.id}`} value={texto} onChange={(e) => setTexto(e.target.value)} rows={3} maxLength={MAX + 50}
                style={{ ...campo, resize: "vertical", fontFamily: "inherit" }} placeholder="Obrigado pelo retorno! Já conversamos com a equipe para…" />
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        <button type="submit" disabled={!valido || enviando} style={{ ...botao, opacity: !valido || enviando ? 0.6 : 1 }}>
          {enviando ? "Enviando…" : "Enviar resposta"}
        </button>
        <span style={{ fontSize: 12, color: n > MAX || (n > 0 && n < MIN) ? cor.ruim : cor.textoSuave }}>{n}/{MAX}</span>
        <span style={{ fontSize: 12, color: cor.textoSuave }}>Dá para editar por até 10 minutos depois de enviar.</span>
      </div>
      {erro && <div style={{ fontSize: 13, color: cor.ruim }}>{erro}</div>}
    </form>
  );
}

function Avaliacao({ merchantId, a, onAtualizar }) {
  const [detalhe, setDetalhe] = useState(null);
  const [abrindo, setAbrindo] = useState(false);
  const [erro, setErro] = useState("");
  const st = STATUS[a.status] || { rotulo: a.status || "—", cor: cor.cinza };
  const p = a.status === "NOT_REPLIED" ? prazo(a.createdAt) : null;
  const dados = detalhe || a;
  const respostas = dados.replies || [];
  const perguntas = dados.questions || [];

  async function verDetalhes() {
    if (detalhe) { setDetalhe(null); return; }
    setAbrindo(true);
    setErro("");
    try {
      setDetalhe(await avaliacoesApi.detalhe(merchantId, a.id));
    } catch (e) {
      setErro(e.message || "Não foi possível abrir os detalhes.");
    } finally {
      setAbrindo(false);
    }
  }

  return (
    <div style={{ ...caixa, display: "grid", gap: 10, borderColor: a.status === "NOT_REPLIED" ? st.cor : cor.borda }}>
      <div style={{ display: "flex", gap: "6px 12px", alignItems: "center", flexWrap: "wrap" }}>
        <Estrelas nota={a.score} />
        <b>{a.score != null ? Number(a.score).toLocaleString("pt-BR", { minimumFractionDigits: 1 }) : "—"}</b>
        <Chip corBorda={st.cor}>{st.rotulo}</Chip>
        {a.visibility && <Chip>{a.visibility === "PRIVATE" ? "Privada (não conta na nota)" : "Pública"}</Chip>}
        <span style={{ fontSize: 12, color: cor.textoSuave }}>{dataHora(a.createdAt)}</span>
        {(dados.order?.shortId || a.order?.shortId) && (
          <span style={{ fontSize: 12, color: cor.textoSuave }}>pedido #{dados.order?.shortId || a.order?.shortId}</span>
        )}
        {dados.customerName && <span style={{ fontSize: 12, color: cor.textoSuave }}>· {dados.customerName}</span>}
        {detalhe && <span style={{ fontSize: 11, color: cor.textoSuave, fontFamily: "monospace" }}>id {a.id}</span>}
        {p && (
          <span style={{ marginLeft: "auto", fontSize: 12, fontWeight: 600, color: p.horas <= 24 ? cor.ruim : cor.textoSuave }}>
            {p.horas > 0 ? `responder até ${dataHora(p.fim)} (${p.horas < 48 ? `${p.horas} h` : `${Math.floor(p.horas / 24)} dias`})` : "prazo de resposta encerrado"}
          </span>
        )}
      </div>

      {a.comment ? <div style={{ fontSize: 14, whiteSpace: "pre-wrap" }}>“{a.comment}”</div>
        : <div style={{ fontSize: 13, color: cor.textoSuave }}>Sem comentário.</div>}

      {perguntas.length > 0 && (
        <div style={{ display: "grid", gap: 6 }}>
          {perguntas.map((q, i) => (
            <div key={q.id || i} style={{ fontSize: 12 }}>
              <span style={{ color: cor.textoSuave }}>{q.title}: </span>
              {(q.answers || []).map((r) => r.title).join(", ") || "—"}
            </div>
          ))}
        </div>
      )}

      {respostas.length > 0 && (
        <div style={{ display: "grid", gap: 6, borderLeft: `3px solid ${cor.marca}`, paddingLeft: 10 }}>
          {respostas.map((r, i) => (
            <div key={i} style={{ fontSize: 13 }}>
              <span style={{ fontSize: 11, color: cor.textoSuave }}>{r.from === "CUSTOMER" ? "Cliente" : "Loja"} · {dataHora(r.createdAt)}</span>
              <div style={{ whiteSpace: "pre-wrap" }}>{r.text}</div>
            </div>
          ))}
        </div>
      )}

      <div>
        <button type="button" onClick={verDetalhes} disabled={abrindo}
                style={{ background: "none", border: "none", padding: 0, color: cor.destaque, cursor: "pointer", fontSize: 12, fontWeight: 600 }}>
          {abrindo ? "Abrindo…" : detalhe ? "esconder detalhes ▴" : "ver detalhes ▾"}
        </button>
        {erro && <span style={{ fontSize: 12, color: cor.ruim, marginLeft: 10 }}>{erro}</span>}
      </div>

      {a.status === "NOT_REPLIED" && (!p || p.horas > 0) && (
        <Resposta merchantId={merchantId} avaliacao={a} onRespondida={onAtualizar} />
      )}
    </div>
  );
}

function Relogio() {
  const [agora, setAgora] = useState(new Date());
  useEffect(() => {
    const t = setInterval(() => setAgora(new Date()), 1000);
    return () => clearInterval(t);
  }, []);
  return <b style={{ color: cor.texto }}>{agora.toLocaleString("pt-BR")}</b>;
}

function Retorno({ r }) {
  if (!r) return null;
  const ok = r.status >= 200 && r.status < 300;
  return (
    <div style={{ display: "grid", gap: 4 }}>
      <div style={{ fontSize: 12 }}>
        <b style={{ color: ok ? cor.verde : cor.ruim }}>HTTP {r.status}</b>
        <span style={{ color: cor.textoSuave }}> · {r.em.toLocaleString("pt-BR")} · {r.pedido}</span>
      </div>
      <pre style={{ margin: 0, fontSize: 11, maxHeight: 260, overflow: "auto", background: "#0f172a", color: "#e2e8f0",
                    padding: 10, borderRadius: 8, whiteSpace: "pre-wrap", wordBreak: "break-word" }}>
        {typeof r.body === "string" ? r.body : JSON.stringify(r.body, null, 2)}
      </pre>
    </div>
  );
}

/** Painel dos cenários do checklist de homologação (só aparece com o app em homologação). */
function TestesHomologacao({ loja, reviews }) {
  const [tamanho, setTamanho] = useState(100);
  const [idDetalhe, setIdDetalhe] = useState("");
  const [idResposta, setIdResposta] = useState("");
  const [texto, setTexto] = useState("");
  const [ret, setRet] = useState({});
  const [rodando, setRodando] = useState("");

  async function rodar(chave, pedido, metodo, caminho, dados) {
    setRodando(chave);
    try {
      const r = await avaliacoesApi.testar(metodo, caminho, dados);
      setRet((x) => ({ ...x, [chave]: { ...r, em: new Date(), pedido } }));
    } catch (e) {
      setRet((x) => ({ ...x, [chave]: { status: 0, body: e.message, em: new Date(), pedido } }));
    } finally {
      setRodando("");
    }
  }

  const fimHoje = `${isoDia(new Date())}T23:59:59Z`;
  const sub = { fontSize: 13, fontWeight: 700 };
  const linha = { display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" };
  const opcoes = reviews.map((a) => (
    <option key={a.id} value={a.id}>{a.status} · {a.score ?? "—"}★ · {(a.comment || "sem comentário").slice(0, 40)} · {a.id.slice(0, 8)}</option>
  ));

  return (
    <div style={{ ...caixa, display: "grid", gap: 14, borderColor: "#D69A0B" }}>
      <div style={{ fontSize: 14, fontWeight: 700 }}>Testes de homologação (Review)</div>
      <div style={{ fontSize: 12, color: cor.textoSuave }}>
        Cada botão chama o iFood direto, sem as travas da tela, e mostra o status e a resposta como vieram.
      </div>

      <div style={{ display: "grid", gap: 6 }}>
        <div style={sub}>Cenário 1 · Limite de página</div>
        <div style={linha}>
          <label style={{ fontSize: 12 }}>pageSize <input type="number" min={1} value={tamanho} onChange={(e) => setTamanho(Number(e.target.value))} style={{ ...campo, width: 90 }} /></label>
          <button type="button" style={botao} disabled={!loja || rodando === "lista"}
                  onClick={() => rodar("lista", `GET reviews?page=1&pageSize=${tamanho}`, "GET",
                    `${loja}?pagina=1&tamanho=${tamanho}&ate=${encodeURIComponent(fimHoje)}&teste=true`)}>
            Listar com pageSize {tamanho}
          </button>
          <button type="button" style={{ ...campo, cursor: "pointer" }} onClick={() => setTamanho(101)}>usar 101 (acima do limite)</button>
        </div>
        <Retorno r={ret.lista} />
      </div>

      <div style={{ display: "grid", gap: 6 }}>
        <div style={sub}>Cenário 2 · Detalhe por ID</div>
        <div style={linha}>
          <select value={idDetalhe} onChange={(e) => setIdDetalhe(e.target.value)} style={{ ...campo, flex: "1 1 260px" }}>
            <option value="">escolha uma avaliação…</option>{opcoes}
          </select>
          <input value={idDetalhe} onChange={(e) => setIdDetalhe(e.target.value.trim())} placeholder="ou cole um ID" style={{ ...campo, flex: "1 1 280px", fontFamily: "monospace" }} />
          <button type="button" style={{ ...campo, cursor: "pointer" }} onClick={() => setIdDetalhe(crypto.randomUUID())}>gerar ID inexistente</button>
          <button type="button" style={botao} disabled={!loja || !idDetalhe || rodando === "detalhe"}
                  onClick={() => rodar("detalhe", `GET reviews/${idDetalhe}`, "GET", `${loja}/${idDetalhe}`)}>
            Buscar detalhe
          </button>
        </div>
        <Retorno r={ret.detalhe} />
      </div>

      <div style={{ display: "grid", gap: 6 }}>
        <div style={sub}>Cenário 3 · Responder (status incorreto e texto inválido)</div>
        <div style={linha}>
          <select value={idResposta} onChange={(e) => setIdResposta(e.target.value)} style={{ ...campo, flex: "1 1 260px" }}>
            <option value="">escolha uma avaliação…</option>{opcoes}
          </select>
          <input value={idResposta} onChange={(e) => setIdResposta(e.target.value.trim())} placeholder="ou cole um ID" style={{ ...campo, flex: "1 1 280px", fontFamily: "monospace" }} />
        </div>
        <div style={linha}>
          <input value={texto} onChange={(e) => setTexto(e.target.value)} placeholder="texto da resposta" style={{ ...campo, flex: "1 1 320px" }} />
          <span style={{ fontSize: 12, color: cor.textoSuave }}>{texto.length} caracteres</span>
          <button type="button" style={{ ...campo, cursor: "pointer" }} onClick={() => setTexto("Ok")}>texto curto</button>
          <button type="button" style={{ ...campo, cursor: "pointer" }} onClick={() => setTexto("Obrigado pela avaliação! ".repeat(14))}>texto longo (350)</button>
          <button type="button" style={botao} disabled={!loja || !idResposta || rodando === "resposta"}
                  onClick={() => rodar("resposta", `POST reviews/${idResposta}/answers`, "POST", `${loja}/${idResposta}/resposta?teste=true`, { texto })}>
            Enviar resposta
          </button>
        </div>
        <Retorno r={ret.resposta} />
      </div>
    </div>
  );
}

export default function AvaliacoesPage() {
  const mobile = useMobile();
  const hoje = new Date();
  // a API só filtra até 90 dias para trás (avaliações valem 3 meses)
  const limite = isoDia(new Date(hoje.getTime() - 89 * 86400000));
  const [situacao, setSituacao] = useState(null);
  const [lojas, setLojas] = useState([]);
  const [loja, setLoja] = useState("");
  const [de, setDe] = useState(isoDia(new Date(hoje.getTime() - 30 * 86400000)));
  const [ate, setAte] = useState(isoDia(hoje));
  const [status, setStatus] = useState("");
  const [pagina, setPagina] = useState(1);
  const [porPagina, setPorPagina] = useState(10);
  const [lista, setLista] = useState(null);
  const [resumo, setResumo] = useState(null);
  const [erro, setErro] = useState("");
  const [carregando, setCarregando] = useState(false);

  useEffect(() => {
    avaliacoesApi.situacao().then(setSituacao).catch(() => setSituacao(null));
    avaliacoesApi.lojas()
      .then((l) => { setLojas(l); if (l.length) setLoja((x) => x || l[0].merchantId); })
      .catch((e) => setErro(e.message || "Não foi possível listar as lojas."));
  }, []);

  const carregar = useCallback(async () => {
    if (!loja) return;
    setCarregando(true);
    setErro("");
    try {
      const fimDia = `${ate}T23:59:59Z`;
      const [l, r] = await Promise.all([
        avaliacoesApi.listar(loja, { pagina, tamanho: porPagina, de, ate: fimDia }),
        avaliacoesApi.resumo(loja).catch(() => null),
      ]);
      setLista(l);
      setResumo(r);
    } catch (e) {
      setLista(null);
      setErro(e.message || "Não foi possível carregar as avaliações.");
    } finally {
      setCarregando(false);
    }
  }, [loja, pagina, porPagina, de, ate]);

  useEffect(() => { carregar(); }, [carregar]);

  const reviews = (lista?.reviews || []).filter((a) => !status || a.status === status);
  const total = lista?.total;
  const paginas = lista?.pageCount || (total ? Math.ceil(total / porPagina) : 1);

  return (
    <div style={{ display: "grid", gap: 16, color: cor.texto }}>
      <div style={{ display: "flex", gap: "8px 14px", alignItems: "baseline", flexWrap: "wrap" }}>
        <h1 style={{ margin: 0, fontSize: mobile ? 20 : 24 }}>Avaliações iFood</h1>
        <span style={{ fontSize: 13, color: cor.textoSuave }}>nota da loja, comentários dos clientes e respostas</span>
        <a href={POLITICA} target="_blank" rel="noreferrer" style={{ marginLeft: mobile ? 0 : "auto", fontSize: 13, color: cor.destaque, fontWeight: 600 }}>
          Política de Avaliações do iFood ↗
        </a>
      </div>

      {situacao && (
        <div style={{ fontSize: 12, color: cor.textoSuave, display: "flex", gap: 10, flexWrap: "wrap" }}>
          <Chip corBorda={situacao.homologacao ? "#D69A0B" : cor.verde}>{situacao.homologacao ? "Homologação" : "Produção"}</Chip>
          {situacao.clientId && <span>App RIZQ Avaliações · client_id {situacao.clientId}</span>}
          {situacao.homologacao && <span>· <Relogio /></span>}
          {!situacao.configurado && <span style={{ color: cor.ruim }}>App de avaliações ainda não configurado no servidor.</span>}
        </div>
      )}

      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <select aria-label="Loja" value={loja} onChange={(e) => { setLoja(e.target.value); setPagina(1); }} style={{ ...campo, flex: "1 1 240px" }}>
          {!lojas.length && <option value="">Nenhuma loja</option>}
          {lojas.map((l) => <option key={l.merchantId} value={l.merchantId}>{l.nome}</option>)}
        </select>
        <label style={{ fontSize: 12, color: cor.textoSuave, display: "flex", gap: 6, alignItems: "center" }}>
          de <input type="date" value={de} min={limite} max={ate} onChange={(e) => { setDe(e.target.value < limite ? limite : e.target.value); setPagina(1); }} style={campo} />
        </label>
        <label style={{ fontSize: 12, color: cor.textoSuave, display: "flex", gap: 6, alignItems: "center" }}>
          até <input type="date" value={ate} min={de} onChange={(e) => { setAte(e.target.value); setPagina(1); }} style={campo} />
        </label>
        <select aria-label="Status" value={status} onChange={(e) => setStatus(e.target.value)} style={campo}>
          {FILTROS.map((f) => <option key={f.id} value={f.id}>{f.rotulo}</option>)}
        </select>
        <select aria-label="Por página" value={porPagina} onChange={(e) => { setPorPagina(Number(e.target.value)); setPagina(1); }} style={campo}>
          {TAMANHOS.map((t) => <option key={t} value={t}>{t} por página</option>)}
        </select>
      </div>

      {lista && !resumo && (
        <div style={{ fontSize: 13, color: cor.textoSuave }}>Esta loja ainda não tem nota no iFood (nenhuma avaliação válida).</div>
      )}
      {resumo && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(170px, 100%), 1fr))", gap: 10 }}>
          <Resumo titulo="Nota da loja" valor={resumo.score != null ? Number(resumo.score).toLocaleString("pt-BR", { minimumFractionDigits: 2, maximumFractionDigits: 2 }) : "—"}
                  nota="média das avaliações válidas (Super pede 4,7)" />
          <Resumo titulo="Avaliações válidas" valor={inteiro(resumo.validReviewsCount)} nota="últimos 3 meses, públicas (Super pede 40)" />
          <Resumo titulo="Total de avaliações" valor={inteiro(resumo.totalReviewsCount)} nota="desde o início da loja" />
        </div>
      )}

      {situacao?.homologacao && <TestesHomologacao loja={loja} reviews={lista?.reviews || []} />}

      {erro && <div style={{ fontSize: 13, color: cor.ruim }}>{erro}</div>}
      {carregando && <div style={{ fontSize: 13, color: cor.textoSuave }}>Carregando…</div>}

      {lista && (
        <>
          <div style={{ fontSize: 13, color: cor.textoSuave }}>
            {total != null ? `${inteiro(total)} avaliações no período` : ""}{status ? " · filtro de status aplicado nesta página" : ""}
          </div>
          {reviews.map((a) => <Avaliacao key={a.id} merchantId={loja} a={a} onAtualizar={carregar} />)}
          {!reviews.length && <div style={{ ...caixa, fontSize: 13, color: cor.textoSuave }}>Nenhuma avaliação {status ? "com esse status " : ""}neste período.</div>}
          {paginas > 1 && (
            <div style={{ display: "flex", gap: 10, alignItems: "center", justifyContent: "center" }}>
              <button type="button" disabled={pagina <= 1} onClick={() => setPagina((p) => p - 1)} style={{ ...campo, cursor: "pointer" }}>◀ Anterior</button>
              <span style={{ fontSize: 13 }}>página {pagina} de {paginas}</span>
              <button type="button" disabled={pagina >= paginas} onClick={() => setPagina((p) => p + 1)} style={{ ...campo, cursor: "pointer" }}>Próxima ▶</button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
