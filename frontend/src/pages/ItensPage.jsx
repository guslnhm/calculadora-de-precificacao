import { useEffect, useState } from "react";
import ItensDoIfood from "../components/reajuste/ItensDoIfood";
import {
  criarItem,
  editarItem,
  desativarItem,
  importarItensPlanilha,
  exportarItensPlanilha,
  listarItens,
  listarLojas,
} from "../services/api";

function formatarMoeda(valor) {
  return Number(valor).toLocaleString("pt-BR", {
    style: "currency",
    currency: "BRL",
  });
}

function formatarPercentual(valor) {
  if (valor == null) {
    return "-";
  }

  return `${Number(valor)
    .toFixed(2)
    .replace(".", ",")}%`;
}

export default function ItensPage() {
  const [lojas, setLojas] = useState([]);
  const [itens, setItens] = useState([]);
  const [lojaId, setLojaId] = useState("");
  const [nomeItem, setNomeItem] = useState("");
  const [cmv, setCmv] = useState("");
  const [observacao, setObservacao] = useState("");
  const [filtroLojaId, setFiltroLojaId] = useState("");
  const [erro, setErro] = useState("");
  const [mensagem, setMensagem] = useState("");
  const [carregando, setCarregando] = useState(false);
  const [lojaImportacaoId, setLojaImportacaoId] = useState("");
  const [arquivoImportacao, setArquivoImportacao] = useState(null);
  const [carregandoImportacao, setCarregandoImportacao] = useState(false);
  const [itemEditandoId, setItemEditandoId] = useState(null);
  const [lojaIfoodId, setLojaIfoodId] = useState("");
  const [exportando, setExportando] = useState(false);

  async function exportar() {
    if (!filtroLojaId) return;
    setExportando(true);
    setErro("");
    try {
      const loja = lojas.find((l) => String(l.id) === String(filtroLojaId));
      const slug = (loja?.nome || `loja-${filtroLojaId}`).normalize("NFD").replace(/[\u0300-\u036f]/g, "")
        .replace(/[^a-zA-Z0-9]+/g, "-").replace(/^-|-$/g, "").toLowerCase();
      await exportarItensPlanilha(filtroLojaId, `itens-${slug}.xlsx`);
    } catch (e) {
      setErro(e.message || "Não foi possível exportar a planilha.");
    } finally {
      setExportando(false);
    }
  }

  async function carregarLojas() {
    try {
      const data = await listarLojas();
      setLojas(data);
    } catch (error) {
      setErro(error.message);
    }
  }

  async function carregarItens(lojaIdFiltro = "") {
    try {
      setErro("");
      const data = await listarItens(lojaIdFiltro || undefined);
      setItens(data);
    } catch (error) {
      setErro(error.message);
    }
  }

  useEffect(() => {
    carregarLojas();
    carregarItens();
  }, []);

  async function handleSubmit(event) {
  event.preventDefault();

  try {
    setCarregando(true);
    setErro("");
    setMensagem("");

    const dados = {
      lojaId: Number(lojaId),
      nomeItem,
      cmv: Number(cmv),
      observacao,
    };

    if (itemEditandoId) {
      await editarItem(itemEditandoId, dados);
      setMensagem("Item atualizado com sucesso.");
    } else {
      await criarItem(dados);
      setMensagem("Item cadastrado com sucesso.");
    }

    limparFormularioItem();
    await carregarItens(filtroLojaId);
  } catch (error) {
    setErro(error.message);
  } finally {
    setCarregando(false);
  }
}

  async function handleFiltrar(event) {
    const valor = event.target.value;
    setFiltroLojaId(valor);
    await carregarItens(valor);
  }

  async function handleImportarPlanilha(event) {
    event.preventDefault();

    try {
      setCarregandoImportacao(true);
      setErro("");
      setMensagem("");

      if (!lojaImportacaoId) {
        throw new Error("Selecione a loja para importação.");
      }

      if (!arquivoImportacao) {
        throw new Error("Selecione um arquivo .xlsx para importar.");
      }

      const response = await importarItensPlanilha(Number(lojaImportacaoId), arquivoImportacao);

      setMensagem(
        `${response.mensagem}.`
      );

      setLojaImportacaoId("");
      setArquivoImportacao(null);

      const inputArquivo = document.getElementById("input-importacao-planilha");
      if (inputArquivo) {
        inputArquivo.value = "";
      }

      await carregarItens(filtroLojaId);
    } catch (error) {
      setErro(error.message);
    } finally {
      setCarregandoImportacao(false);
    }
  }

  function limparFormularioItem() {
  setItemEditandoId(null);
  setLojaId("");
  setNomeItem("");
  setCmv("");
  setObservacao("");
}

function handleEditarItem(item) {
  setItemEditandoId(item.id);
  setLojaId(String(item.lojaId));
  setNomeItem(item.nomeItem);
  setCmv(item.cmv != null ? String(item.cmv) : "");
  setObservacao(item.observacao || "");
  setMensagem("");
  setErro("");
}

async function handleDesativarItem(item) {
  const confirmou = window.confirm(
    `Tem certeza que deseja desativar o item "${item.nomeItem}"? Ele deixará de aparecer na calculadora.`
  );

  if (!confirmou) {
    return;
  }

  try {
    setCarregando(true);
    setErro("");
    setMensagem("");

    await desativarItem(item.id);

    if (itemEditandoId === item.id) {
      limparFormularioItem();
    }

    setMensagem("Item desativado com sucesso.");
    await carregarItens(filtroLojaId);
  } catch (error) {
    setErro(error.message);
  } finally {
    setCarregando(false);
  }
}

  return (
    <div style={styles.page}>
      <div style={styles.pageHeader}>
        <h2 style={styles.pageTitle}>Itens</h2>
        <p style={styles.pageSubtitle}>
          Cadastre os itens com seu respectivo CMV e filtre por loja quando necessário.
        </p>
      </div>

      <div style={styles.pageContent}>
  <div style={styles.formsGrid}>
    {/* CADASTRO / EDIÇÃO DE ITEM */}
    <form onSubmit={handleSubmit} style={styles.formCard}>
      <h3 style={styles.cardTitle}>
        {itemEditandoId ? "Editar item" : "Cadastrar item"}
      </h3>

      <div style={styles.field}>
        <label style={styles.label}>Loja</label>

        <select
          value={lojaId}
          onChange={(e) => setLojaId(e.target.value)}
          required
          style={styles.input}
        >
          <option value="">Selecione uma loja</option>

          {lojas.map((loja) => (
            <option key={loja.id} value={loja.id}>
              {loja.nome}
            </option>
          ))}
        </select>
      </div>

      <div style={styles.field}>
        <label style={styles.label}>Nome do item</label>

        <input
          style={styles.input}
          type="text"
          value={nomeItem}
          onChange={(e) => setNomeItem(e.target.value)}
          required
        />
      </div>

      <div style={styles.field}>
        <label style={styles.label}>CMV</label>

        <input
          style={styles.input}
          type="number"
          step="0.01"
          min="0"
          value={cmv}
          onChange={(e) => setCmv(e.target.value)}
          required
        />
      </div>

      <div style={styles.field}>
        <label style={styles.label}>Observação</label>

        <textarea
          style={styles.textarea}
          value={observacao}
          onChange={(e) => setObservacao(e.target.value)}
        />
      </div>

      <button
        type="submit"
        disabled={carregando}
        style={styles.primaryButton}
      >
        {carregando
          ? "Salvando..."
          : itemEditandoId
          ? "Salvar alterações"
          : "Cadastrar item"}
      </button>

      {itemEditandoId && (
        <button
          type="button"
          onClick={limparFormularioItem}
          style={styles.secondaryButton}
        >
          Cancelar edição
        </button>
      )}
    </form>

    {/* ITENS DO IFOOD + PLANILHA DE CUSTOS */}
    <div style={{ ...styles.formCard, alignContent: "start" }}>
      <h3 style={styles.cardTitle}>Itens do iFood e planilha de custos</h3>
      {!lojaIfoodId && (
        <p style={styles.helperText}>
          Para um cliente novo: escolha a loja para trazer os itens do cardápio do iFood e gerar a planilha que o
          cliente preenche com o custo de cada item.
        </p>
      )}
      <div style={styles.field}>
        <label style={styles.label}>Loja</label>
        <select value={lojaIfoodId} onChange={(e) => setLojaIfoodId(e.target.value)} style={styles.input}>
          <option value="">Selecione uma loja</option>
          {lojas.map((loja) => (
            <option key={loja.id} value={loja.id}>
              {loja.nome}
            </option>
          ))}
        </select>
      </div>
      {lojaIfoodId && (
        <ItensDoIfood
          key={lojaIfoodId}
          lojaId={Number(lojaIfoodId)}
          nomeLoja={lojas.find((l) => String(l.id) === String(lojaIfoodId))?.nome}
          onImportado={() => carregarItens(filtroLojaId)}
        />
      )}
    </div>

    {/* IMPORTAÇÃO DE PLANILHA */}
    <form
      onSubmit={handleImportarPlanilha}
      style={styles.formCard}
    >
      <h3 style={styles.cardTitle}>
        Importar planilha
      </h3>

      <p style={styles.helperText}>
        Envie um arquivo .xlsx (Excel) com a primeira aba no
        formato:
        <strong> A1 = Nome do item</strong> e{" "}
        <strong>B1 = CMV</strong>. Se o item já existe na loja (mesmo
        nome ou a planilha de custos baixada aqui), o custo dele é
        atualizado; se não existe, o item é criado.
      </p>

      <div style={styles.importActions}>
        <a
          href="/planilha_cmv.xlsx"
          download
          style={styles.downloadButton}
        >
          Baixar modelo de planilha
        </a>
      </div>

      <div style={styles.field}>
        <label style={styles.label}>Loja</label>

        <select
          value={lojaImportacaoId}
          onChange={(e) =>
            setLojaImportacaoId(e.target.value)
          }
          required
          style={styles.input}
        >
          <option value="">Selecione uma loja</option>

          {lojas.map((loja) => (
            <option key={loja.id} value={loja.id}>
              {loja.nome}
            </option>
          ))}
        </select>
      </div>

      <div style={styles.field}>
        <label style={styles.label}>
          Arquivo .xlsx
        </label>

        <input
          id="input-importacao-planilha"
          type="file"
          accept=".xlsx"
          onChange={(e) =>
            setArquivoImportacao(
              e.target.files?.[0] || null
            )
          }
          style={styles.fileInput}
        />
      </div>

      <button
        type="submit"
        disabled={carregandoImportacao}
        style={styles.primaryButton}
      >
        {carregandoImportacao
          ? "Importando..."
          : "Importar planilha"}
      </button>
    </form>
  </div>

  {/* MENSAGENS */}
  {erro && <p style={styles.erro}>{erro}</p>}

  {mensagem && (
    <p style={styles.sucesso}>
      {mensagem}
    </p>
  )}

  {/* TABELA */}
  <div style={styles.tableCard}>
    <div style={styles.tableHeader}>
      <h3 style={styles.cardTitle}>
        Lista de itens
      </h3>

      <div style={styles.filterBox}>
        <label style={styles.label}>
          Filtrar por loja
        </label>

        <select
          value={filtroLojaId}
          onChange={handleFiltrar}
          style={styles.input}
        >
          <option value="">Todas</option>

          {lojas.map((loja) => (
            <option
              key={loja.id}
              value={loja.id}
            >
              {loja.nome}
            </option>
          ))}
        </select>
        <button
          type="button"
          onClick={exportar}
          disabled={!filtroLojaId || exportando}
          title={filtroLojaId ? "Baixar .xlsx com os itens, CMV e preços desta loja" : "Escolha uma loja para exportar"}
          style={{ ...styles.secondaryButton, opacity: !filtroLojaId || exportando ? 0.6 : 1 }}
        >
          {exportando ? "Gerando planilha..." : "Exportar planilha (.xlsx)"}
        </button>
      </div>
    </div>

    {itens.length === 0 ? (
      <p style={styles.emptyText}>
        Nenhum item cadastrado.
      </p>
    ) : (
      <div style={styles.tableWrapper}>
        <table style={styles.table}>
          <thead>
            <tr>
              <th
                rowSpan="2"
                style={styles.th}
              >
                Loja
              </th>

              <th
                rowSpan="2"
                style={styles.th}
              >
                Item
              </th>

              <th
                rowSpan="2"
                style={styles.th}
              >
                CMV
              </th>

              <th
                colSpan="3"
                style={{
                  ...styles.th,
                  ...styles.platformHeader,
                }}
              >
                iFood
              </th>

              <th
                colSpan="3"
                style={{
                  ...styles.th,
                  ...styles.platformHeader,
                  ...styles.food99Header,
                }}
              >
                99Food
              </th>

              <th
                rowSpan="2"
                style={styles.th}
              >
                Observação
              </th>

              <th
                rowSpan="2"
                style={styles.th}
              >
                Ações
              </th>
            </tr>

            <tr>
              <th style={styles.thSub}>
                Preço atual
              </th>

              <th style={styles.thSub}>
                CMV (%)
              </th>

              <th style={styles.thSub}>
                Lucro (%)
              </th>

              <th style={styles.thSub}>
                Preço atual
              </th>

              <th style={styles.thSub}>
                CMV (%)
              </th>

              <th style={styles.thSub}>
                Lucro (%)
              </th>
            </tr>
          </thead>

          <tbody>
            {itens.map((item) => (
              <tr key={item.id}>
                <td style={styles.td}>
                  {item.nomeLoja}
                </td>

                <td style={styles.td}>
                  {item.nomeItem}
                </td>

                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {formatarMoeda(item.cmv)}
                </td>

                {/* iFood */}
                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {item.precoVendaAtualIfood == null
                    ? "-"
                    : formatarMoeda(
                        item.precoVendaAtualIfood
                      )}
                </td>

                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {formatarPercentual(
                    item.cmvPercentualIfood
                  )}
                </td>

                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {formatarPercentual(
                    item.lucratividadeIfood
                  )}
                </td>

                {/* 99Food */}
                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {item.precoVendaAtual99Food == null
                    ? "-"
                    : formatarMoeda(
                        item.precoVendaAtual99Food
                      )}
                </td>

                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {formatarPercentual(
                    item.cmvPercentual99Food
                  )}
                </td>

                <td
                  style={{
                    ...styles.td,
                    ...styles.numericCell,
                  }}
                >
                  {formatarPercentual(
                    item.lucratividade99Food
                  )}
                </td>

                <td style={styles.td}>
                  {item.observacao || "-"}
                </td>

                <td style={styles.td}>
                  <div style={styles.actionButtons}>
                    <button
                      type="button"
                      onClick={() =>
                        handleEditarItem(item)
                      }
                      style={styles.editButton}
                    >
                      Editar
                    </button>

                    <button
                      type="button"
                      onClick={() =>
                        handleDesativarItem(item)
                      }
                      style={styles.deleteButton}
                    >
                      Desativar
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    )}
  </div>
</div>
    </div>
  );
}

const styles = {
  page: {
    color: "var(--rz-texto)",
  },

  pageHeader: {
    marginBottom: "24px",
  },

  pageTitle: {
    marginBottom: "8px",
  },

  pageSubtitle: {
    margin: 0,
    color: "var(--rz-texto-medio)",
  },

  layout: {
    display: "grid",
    gridTemplateColumns: "320px minmax(0, 1fr)",
    gap: "20px",
    alignItems: "start",
  },

  formCard: {
    backgroundColor: "var(--rz-card)",
    border: "1px solid var(--rz-borda)",
    borderRadius: "18px",
    padding: "22px",
    display: "grid",
    gap: "14px",
    boxShadow: "0 14px 40px rgba(64, 44, 28, 0.08)",
  },

  tableCard: {
    backgroundColor: "var(--rz-card)",
    border: "1px solid var(--rz-borda)",
    borderRadius: "18px",
    padding: "22px",
    boxShadow: "0 14px 40px rgba(64, 44, 28, 0.08)",
    width: "100%",
    boxSizing: "border-box",
    minWidth: 0,
  },

  tableWrapper: {
    width: "100%",
  },

  tableHeader: {
    display: "flex",
    justifyContent: "space-between",
    alignItems: "start",
    gap: "16px",
    marginBottom: "16px",
    flexWrap: "wrap",
  },

  filterBox: {
    display: "grid",
    gap: "8px",
    minWidth: "240px",
  },

  cardTitle: {
    margin: 0,
  },

  field: {
    display: "grid",
    gap: "8px",
  },

  label: {
    color: "var(--rz-texto-medio)",
    fontSize: "14px",
  },

  input: {
    backgroundColor: "var(--rz-campo)",
    border: "1px solid var(--rz-borda-campo)",
    padding: "12px 14px",
    borderRadius: "10px",
    color: "var(--rz-texto)",
    outline: "none",
    fontSize: "15px",
  },

  textarea: {
    backgroundColor: "var(--rz-campo)",
    border: "1px solid var(--rz-borda-campo)",
    padding: "12px 14px",
    borderRadius: "10px",
    color: "var(--rz-texto)",
    outline: "none",
    fontSize: "15px",
    minHeight: "110px",
    resize: "vertical",
  },

  primaryButton: {
    backgroundColor: "#2D73AC",
    color: "#FFFFFF",
    border: "none",
    padding: "12px 18px",
    borderRadius: "10px",
    fontWeight: "bold",
    cursor: "pointer",
  },

  erro: {
    color: "#2D73AC",
    fontWeight: "bold",
    margin: 0,
  },

  sucesso: {
    color: "#2D73AC",
    fontWeight: "bold",
    margin: 0,
  },

  emptyText: {
    color: "var(--rz-texto-medio)",
    margin: 0,
  },

  table: {
    width: "100%",
    borderCollapse: "collapse",
    color: "var(--rz-texto)",
    tableLayout: "fixed",
    fontSize: "12px",
  },

  leftColumn: {
    display: "grid",
    gap: "20px",
  },

  helperText: {
    margin: 0,
    color: "var(--rz-texto-medio)",
    fontSize: "14px",
    lineHeight: "1.5",
  },

  fileInput: {
    backgroundColor: "var(--rz-campo)",
    border: "1px solid var(--rz-borda-campo)",
    padding: "12px 14px",
    borderRadius: "10px",
    color: "var(--rz-texto)",
    outline: "none",
    fontSize: "15px",
  },

  importActions: {
    display: "flex",
    justifyContent: "flex-start",
  },

  downloadButton: {
    display: "inline-flex",
    alignItems: "center",
    justifyContent: "center",
    padding: "10px 14px",
    borderRadius: "10px",
    backgroundColor: "var(--rz-campo)",
    border: "1px solid var(--rz-borda-campo)",
    color: "#2D73AC",
    textDecoration: "none",
    fontSize: "14px",
    fontWeight: "bold",
    cursor: "pointer",
  },

  secondaryButton: {
    backgroundColor: "var(--rz-campo)",
    color: "var(--rz-texto)",
    border: "1px solid var(--rz-borda-campo)",
    padding: "12px 18px",
    borderRadius: "10px",
    fontWeight: "bold",
    cursor: "pointer",
  },

  actionButtons: {
    display: "flex",
    gap: "6px",
    alignItems: "center",
    flexDirection: "column",
  },

  editButton: {
    backgroundColor: "transparent",
    color: "#2D73AC",
    border: "1px solid #2D73AC",
    padding: "6px 10px",
    borderRadius: "6px",
    fontWeight: "600",
    fontSize: "12px",
    cursor: "pointer",
    width: "82px",
  },

  deleteButton: {
    backgroundColor: "transparent",
    color: "#2D73AC",
    border: "1px solid #2D73AC",
    padding: "6px 10px",
    borderRadius: "6px",
    fontWeight: "600",
    fontSize: "12px",
    cursor: "pointer",
    width: "82px",
  },

  editButtonHover: {
    backgroundColor: "#2D73AC20",
  },

  deleteButtonHover: {
    backgroundColor: "#2D73AC20",
  },

  th: {
    textAlign: "left",
    padding: "10px 12px",
    color: "#8A7B70",
    borderBottom: "1px solid var(--rz-borda-campo)",
    whiteSpace: "nowrap",
    verticalAlign: "middle",
  },

  thSub: {
    textAlign: "left",
    padding: "8px 12px",
    color: "#8A7B70",
    borderBottom: "1px solid var(--rz-borda-campo)",
    fontSize: "12px",
    whiteSpace: "nowrap",
  },

  platformHeader: {
    textAlign: "center",
    color: "#2D73AC",
    fontWeight: 700,
  },

  food99Header: {
    color: "#8A6D00",
  },

  pageContent: {
    display: "grid",
    gap: "20px",
  },

  formsGrid: {
    display: "grid",
    gridTemplateColumns: "1fr 1fr",
    gap: "20px",
    alignItems: "stretch",
  },

  td: {
    padding: "9px 7px",
    borderBottom: "1px solid var(--rz-campo)",
    verticalAlign: "middle",
    overflowWrap: "break-word",
  },

  numericCell: {
    textAlign: "center",
    whiteSpace: "nowrap",
    fontSize: "12px",
  },
};