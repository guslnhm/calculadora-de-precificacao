import { useEffect, useState } from "react";
import {
  listarItens,
  listarLojas,
  salvarPrecoVendaItem,
  simularPrecificacao99,
  buscarConfiguracaoPlataforma,
  salvarConfiguracaoPlataforma,
} from "../services/api";
import ItemSearchSelect from "../components/ItemSearchSelect";

function formatarMoeda(valor) {
  return Number(valor).toLocaleString("pt-BR", {
    style: "currency",
    currency: "BRL",
  });
}

function formatarPercentual(valor) {
  return Number.isFinite(valor) ? `${valor.toFixed(2)}%` : "—";
}

function InputPercentual({ label, value, onChange }) {
  return (
    <div style={styles.field}>
      <label style={styles.label}>{label}</label>

      <div style={styles.inputPercentualWrapper}>
        <input
          type="number"
          step="0.01"
          min="0"
          value={value}
          onChange={onChange}
          style={styles.inputPercentual}
        />

        <span style={styles.percentualSuffix}>%</span>
      </div>
    </div>
  );
}

const custosLogisticos = {
  ENTREGA_PROPRIA: 0,
  ATE_3_KM: 4,
  ATE_5_KM: 6,
  ACIMA_5_KM: 7.5,
};

export default function Simulacao99Page() {
  const [lojas, setLojas] = useState([]);
  const [itens, setItens] = useState([]);

  const [lojaId, setLojaId] = useState("");
  const [itemId, setItemId] = useState("");
  const [faixaDistancia, setFaixaDistancia] = useState("");

  const [taxa99, setTaxa99] = useState("");
  const [imposto, setImposto] = useState("");
  const [custoFixo, setCustoFixo] = useState("");
  const [taxaFranquia, setTaxaFranquia] = useState("");
  const [taxaTransacao, setTaxaTransacao] = useState("");
  const [taxaAntecipacao, setTaxaAntecipacao] = useState("");
  const [lucro, setLucro] = useState("");

  const [resultado, setResultado] = useState(null);
  const [erro, setErro] = useState("");
  const [mensagem, setMensagem] = useState("");
  const [carregando, setCarregando] = useState(false);

  const [precoSelecionado, setPrecoSelecionado] = useState("");
  const [salvandoPreco, setSalvandoPreco] = useState(false);

  const [salvandoParametros, setSalvandoParametros] = useState(false);

  const [precoBaseEditado, setPrecoBaseEditado] = useState("");

  const precoBaseAtual = Number(precoBaseEditado);
  const precoBaseValido = Number.isFinite(precoBaseAtual) && precoBaseAtual > 0;
  const cmvPercentual = resultado && precoBaseValido
    ? (Number(resultado.cmv) / precoBaseAtual) * 100
    : null;

  let precosAtuais = null;
  if (resultado) {
    const valorPratoOriginal = Number(resultado.valorPrato);
    const baseParaCalculo = precoBaseValido ? precoBaseAtual : valorPratoOriginal;
    const precoFoiEditado = baseParaCalculo !== valorPratoOriginal;
    const ajusteManual = baseParaCalculo - valorPratoOriginal;
    const freteGratis = Number(resultado.valorFreteGratis) + ajusteManual;

    precosAtuais = {
      prato: baseParaCalculo,
      freteGratis,
      off20: precoFoiEditado ? freteGratis / 0.8 : Number(resultado.valor20Off),
      off30: precoFoiEditado ? freteGratis / 0.7 : Number(resultado.valor30Off),
      off40: precoFoiEditado ? freteGratis / 0.6 : Number(resultado.valor40Off),
      off50: precoFoiEditado ? freteGratis / 0.5 : Number(resultado.valor50Off),
      off60: precoFoiEditado ? freteGratis / 0.4 : Number(resultado.valor60Off),
      copart30: precoFoiEditado
        ? freteGratis / 0.745
        : Number(resultado.valor30OffCoparticipacao),
      copart40: precoFoiEditado
        ? freteGratis / 0.68
        : Number(resultado.valor40OffCoparticipacao),
      copart50: precoFoiEditado
        ? freteGratis / 0.625
        : Number(resultado.valor50OffCoparticipacao),
    };
  }

  const somaPercentuais =
    Number(taxa99 || 0) +
    Number(imposto || 0) +
    Number(custoFixo || 0) +
    Number(taxaFranquia || 0) +
    Number(taxaTransacao || 0) +
    Number(taxaAntecipacao || 0) +
    Number(lucro || 0);

  const percentualInvalido = somaPercentuais >= 100;

  const custoLogisticoSelecionado =
    custosLogisticos[faixaDistancia] ?? 0;

  useEffect(() => {
    carregarLojas();
  }, []);

  async function carregarLojas() {
    try {
      const data = await listarLojas("FOOD99");
      setLojas(data);
    } catch (error) {
      setErro(error.message);
    }
  }

  async function carregarConfiguracao99(idLoja) {
    if (!idLoja) return;

    try {
      const configuracao = await buscarConfiguracaoPlataforma(
        idLoja,
        "FOOD99"
      );

      setTaxa99(
        String(configuracao.percentualTaxaPlataforma ?? 0)
      );

      setImposto(
        String(configuracao.percentualImposto ?? 0)
      );

      setCustoFixo(
        String(configuracao.percentualCustoFixo ?? 0)
      );

      setTaxaFranquia(
        String(configuracao.percentualTaxaFranquia ?? 0)
      );

      setTaxaTransacao(
        String(configuracao.percentualTaxaTransacao ?? 0)
      );

      setTaxaAntecipacao(
        String(configuracao.percentualTaxaAntecipacao ?? 0)
      );

      setLucro(
        String(configuracao.percentualLucro ?? 0)
      );
    } catch (error) {
      setErro(error.message);
    }
  }

  async function carregarItensPorLoja(idLoja) {
    try {
      setItens([]);
      setItemId("");

      if (!idLoja) return;

      const data = await listarItens(idLoja);
      setItens(data);
    } catch (error) {
      setErro(error.message);
    }
  }

  async function handleSalvarParametros() {
    if (!lojaId) {
      setErro("Selecione uma loja antes de salvar os parâmetros.");
      return;
    }

    if (percentualInvalido) {
      setErro(
        "A soma dos percentuais não pode ser maior ou igual a 100%."
      );
      return;
    }

    try {
      setSalvandoParametros(true);
      setErro("");
      setMensagem("");

      await salvarConfiguracaoPlataforma(Number(lojaId), {
        plataforma: "FOOD99",

        percentualTaxaPlataforma: Number(taxa99 || 0),
        percentualImposto: Number(imposto || 0),
        percentualCustoFixo: Number(custoFixo || 0),
        percentualTaxaFranquia: Number(taxaFranquia || 0),
        percentualTaxaTransacao: Number(taxaTransacao || 0),
        percentualTaxaAntecipacao: Number(taxaAntecipacao || 0),
        percentualLucro: Number(lucro || 0),
      });

      setMensagem("Parâmetros da 99Food salvos para esta loja.");
    } catch (error) {
      setErro(error.message);
    } finally {
      setSalvandoParametros(false);
    }
  }

  async function handleChangeLoja(event) {
    const valor = event.target.value;

    setLojaId(valor);
    setResultado(null);
    setPrecoSelecionado("");
    setMensagem("");
    setErro("");
    setPrecoBaseEditado("");

    if (!valor) {
      setItens([]);
      setItemId("");

      setTaxa99("");
      setImposto("");
      setCustoFixo("");
      setTaxaFranquia("");
      setTaxaTransacao("");
      setTaxaAntecipacao("");
      setLucro("");

      return;
    }

    await Promise.all([
      carregarItensPorLoja(valor),
      carregarConfiguracao99(valor),
    ]);
  }

  async function handleSubmit(event) {
    event.preventDefault();
    if (!itemId) {
      setErro("Selecione um produto para calcular.");
      return;
    }

    if (percentualInvalido) {
      setErro(
        "A soma dos percentuais não pode ser maior ou igual a 100%."
      );
      return;
    }

    try {
      setCarregando(true);
      setErro("");
      setMensagem("");
      setResultado(null);
      setPrecoSelecionado("");
      setPrecoBaseEditado("");

      const data = await simularPrecificacao99({
        itemId: Number(itemId),
        faixaDistancia,
        taxa99: Number(taxa99 || 0),
        imposto: Number(imposto || 0),
        custoFixo: Number(custoFixo || 0),
        taxaFranquia: Number(taxaFranquia || 0),
        taxaTransacao: Number(taxaTransacao || 0),
        taxaAntecipacao: Number(taxaAntecipacao || 0),
        lucro: Number(lucro || 0),
      });

      setResultado(data);
      setPrecoBaseEditado(
        Number(data.valorPrato).toFixed(2)
      );
      setMensagem("Cálculo realizado com sucesso.");
    } catch (error) {
      setErro(error.message);
    } finally {
      setCarregando(false);
    }
  }

  function obterValorPrecoSelecionado() {
    if (!precosAtuais || !precoSelecionado) return null;
    return precosAtuais[precoSelecionado] ?? null;
  }

  async function handleSalvarPreco() {
    const valor = obterValorPrecoSelecionado();

    if (!itemId || valor == null) {
      setErro("Selecione um preço para salvar.");
      return;
    }

    try {
      setSalvandoPreco(true);
      setErro("");
      setMensagem("");

      await salvarPrecoVendaItem(
        Number(itemId),
        "FOOD99",
        {
          precoVendaAtual: Number(valor),
        }
      );

      setMensagem("Preço de venda salvo com sucesso.");
    } catch (error) {
      setErro(error.message);
    } finally {
      setSalvandoPreco(false);
    }
  }

  function limparFormulario() {
    setLojaId("");
    setItens([]);
    setItemId("");
    setFaixaDistancia("");

    setTaxa99("");
    setImposto("");
    setCustoFixo("");
    setTaxaFranquia("");
    setTaxaTransacao("");
    setTaxaAntecipacao("");
    setLucro("");

    setResultado(null);
    setPrecoSelecionado("");
    setPrecoBaseEditado("");
    setErro("");
    setMensagem("");
  }

  function CardPreco({
    id,
    titulo,
    valor,
    destaque = false,
    editavel = false,
  }) {
    const selecionado = precoSelecionado === id;

    return (
      <div
        onClick={() => setPrecoSelecionado(id)}
        style={{
          ...styles.priceCard,
          ...(destaque ? styles.priceCardHighlight : {}),
          ...(selecionado ? styles.priceCardSelected : {}),
        }}
      >
        <div style={styles.radioRow}>
          <input
            type="radio"
            name="preco99"
            checked={selecionado}
            onChange={() => setPrecoSelecionado(id)}
          />

          <span style={styles.radioText}>
            Salvar este preço
          </span>
        </div>

        <p style={styles.priceTitle}>
          {titulo}
        </p>

        {editavel ? (
          <>
            <div style={styles.editablePriceBox}>
              <span style={styles.currencyLabel}>
                R$
              </span>

              <input
                type="number"
                min="0.01"
                step="0.01"
                value={precoBaseEditado}
                onChange={(e) => {
                  setPrecoBaseEditado(e.target.value);
                  setPrecoSelecionado(id);
                }}
                onClick={(e) => e.stopPropagation()}
                style={styles.editablePriceInput}
              />
            </div>

            <span style={styles.editablePriceHint}>
              Você pode ajustar o preço sugerido.
            </span>

            <span style={styles.cmvPercentual}>
              CMV do item: {formatarPercentual(cmvPercentual)}
            </span>
          </>
        ) : (
          <p style={styles.priceValue}>
            {formatarMoeda(valor)}
          </p>
        )}
      </div>
    );
  }

  function CardCoparticipacao() {
    const opcoes = [
      {
        id: "copart30",
        titulo: "30% OFF",
        participacao: "15% pela 99",
        valor: precosAtuais.copart30,
      },
      {
        id: "copart40",
        titulo: "40% OFF",
        participacao: "20% pela 99",
        valor: precosAtuais.copart40,
      },
      {
        id: "copart50",
        titulo: "50% OFF",
        participacao: "25% pela 99",
        valor: precosAtuais.copart50,
      },
    ];

    return (
      <div style={styles.copartCard}>
        <div style={styles.copartHeader}>
          <strong>Coparticipação 99Food</strong>
        </div>

        {opcoes.map((opcao) => {
          const selecionado = precoSelecionado === opcao.id;

          return (
            <label
              key={opcao.id}
              style={{
                ...styles.copartRow,
                ...(selecionado ? styles.copartRowSelected : {}),
              }}
            >
              <input
                type="radio"
                name="preco99"
                checked={selecionado}
                onChange={() => setPrecoSelecionado(opcao.id)}
              />

              <div style={styles.copartContent}>
                <div>
                  <strong>{opcao.titulo}</strong>

                  <span style={styles.copartParticipation}>
                    {opcao.participacao}
                  </span>
                </div>

                <strong style={styles.copartValue}>
                  {formatarMoeda(opcao.valor)}
                </strong>
              </div>
            </label>
          );
        })}
      </div>
    );
  }

  return (
    <div style={styles.page}>
      <div style={styles.pageHeader}>
        <h2 style={styles.pageTitle}>
          Calculadora 99Food
        </h2>

        <p style={styles.pageSubtitle}>
          Calcule o preço de venda considerando CMV, distância,
          custo logístico e promoções da 99Food.
        </p>
      </div>

      <div style={styles.layout}>
        <form onSubmit={handleSubmit} style={styles.formCard}>
          <div style={styles.field}>
            <label style={styles.label}>Loja</label>

            <select
              value={lojaId}
              onChange={handleChangeLoja}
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
            <label style={styles.label}>Produto</label>

            <ItemSearchSelect
              key={lojaId || "sem-loja"}
              itens={itens}
              value={itemId}
              onChange={(novoItemId) => {
                setItemId(novoItemId);
                setResultado(null);
                setPrecoSelecionado("");
              }}
              disabled={!lojaId}
              placeholder="Digite para procurar um produto..."
            />
          </div>

          <div style={styles.field}>
            <label style={styles.label}>Distância</label>

            <select
              value={faixaDistancia}
              onChange={(e) => {
                setFaixaDistancia(e.target.value);
                setResultado(null);
              }}
              required
              style={styles.input}
            >
              <option value="">Selecione a distância</option>
              <option value="ENTREGA_PROPRIA">Entrega própria</option>
              <option value="ATE_3_KM">Até 3 km</option>
              <option value="ATE_5_KM">Até 5 km</option>
              <option value="ACIMA_5_KM">Acima de 5 km</option>
            </select>
          </div>

          {faixaDistancia && (
            <div style={styles.logisticaBox}>
              <span>Custo logístico</span>
              <strong>
                {formatarMoeda(custoLogisticoSelecionado)}
              </strong>
            </div>
          )}

          <div style={styles.grid2}>
            <InputPercentual
              label="Taxa 99"
              value={taxa99}
              onChange={(e) => setTaxa99(e.target.value)}
            />

            <InputPercentual
              label="Imposto"
              value={imposto}
              onChange={(e) => setImposto(e.target.value)}
            />

            <InputPercentual
              label="Custo fixo"
              value={custoFixo}
              onChange={(e) => setCustoFixo(e.target.value)}
            />

            <InputPercentual
              label="Taxa franquia"
              value={taxaFranquia}
              onChange={(e) => setTaxaFranquia(e.target.value)}
            />

            <InputPercentual
              label="Taxa transação"
              value={taxaTransacao}
              onChange={(e) => setTaxaTransacao(e.target.value)}
            />

            <InputPercentual
              label="Taxa antecipação"
              value={taxaAntecipacao}
              onChange={(e) =>
                setTaxaAntecipacao(e.target.value)
              }
            />

            <InputPercentual
              label="Lucro"
              value={lucro}
              onChange={(e) => setLucro(e.target.value)}
            />
          </div>

          <div
            style={{
              ...styles.percentualResumo,
              ...(percentualInvalido
                ? styles.percentualResumoErro
                : {}),
            }}
          >
            <span>Soma dos percentuais</span>

            <strong>
              {somaPercentuais.toFixed(2)}%
            </strong>
          </div>

          {percentualInvalido && (
            <p style={styles.erro}>
              A soma dos percentuais deve ser menor que 100%.
            </p>
          )}

          <button
            type="button"
            onClick={handleSalvarParametros}
            disabled={
              !lojaId ||
              salvandoParametros ||
              percentualInvalido
            }
            style={{
              ...styles.saveParametersButton,
              ...(
                !lojaId ||
                salvandoParametros ||
                percentualInvalido
                  ? styles.disabledButton
                  : {}
              ),
            }}
          >
            {salvandoParametros
              ? "Salvando parâmetros..."
              : "Salvar parâmetros da loja"}
          </button>

          <div style={styles.actions}>
            <button
              type="button"
              onClick={limparFormulario}
              style={styles.secondaryButton}
            >
              Limpar
            </button>

            <button
              type="submit"
              disabled={carregando || percentualInvalido}
              style={{
                ...styles.primaryButton,
                ...(carregando || percentualInvalido
                  ? styles.disabledButton
                  : {}),
              }}
            >
              {carregando ? "Calculando..." : "Calcular"}
            </button>
          </div>

          {erro && <p style={styles.erro}>{erro}</p>}
          {mensagem && <p style={styles.sucesso}>{mensagem}</p>}
        </form>

        <div style={styles.resultCard}>
          {!resultado ? (
            <div>
              <h3 style={styles.resultTitle}>Resultado</h3>

              <p style={styles.placeholder}>
                Selecione a loja, o produto, a distância e informe
                os percentuais para calcular os preços.
              </p>
            </div>
          ) : (
            <>
              <h3 style={styles.resultTitle}>Resultado</h3>

              <div style={styles.infoSection}>
                <p>
                  <strong>Loja:</strong> {resultado.nomeLoja}
                </p>

                <p>
                  <strong>Produto:</strong> {resultado.nomeItem}
                </p>

                <p>
                  <strong>CMV:</strong>{" "}
                  {formatarMoeda(resultado.cmv)}
                </p>

                <p>
                  <strong>Custo logístico:</strong>{" "}
                  {formatarMoeda(resultado.custoLogistico)}
                </p>

                <p>
                  <strong>Percentual total:</strong>{" "}
                  {Number(resultado.percentualTotal).toFixed(2)}%
                </p>
              </div>

              <CardPreco
                id="prato"
                titulo="Valor do prato"
                valor={resultado.valorPrato}
                destaque
                editavel
              />

              <CardPreco
                id="freteGratis"
                titulo="Com Frete Grátis"
                valor={precosAtuais.freteGratis}
              />

              <div style={styles.promoGrid}>
                <CardPreco
                  id="off20"
                  titulo="20% OFF"
                  valor={precosAtuais.off20}
                />

                <CardPreco
                  id="off30"
                  titulo="30% OFF"
                  valor={precosAtuais.off30}
                />

                <CardPreco
                  id="off40"
                  titulo="40% OFF"
                  valor={precosAtuais.off40}
                />

                <CardPreco
                  id="off50"
                  titulo="50% OFF"
                  valor={precosAtuais.off50}
                />

                <CardPreco
                  id="off60"
                  titulo="60% OFF"
                  valor={precosAtuais.off60}
                />

                <CardCoparticipacao />
              </div>

              <div style={styles.saveBox}>
                <p style={styles.saveText}>
                  {precoSelecionado
                    ? `Preço selecionado: ${formatarMoeda(
                        obterValorPrecoSelecionado()
                      )}`
                    : "Selecione um dos preços acima caso queira salvá-lo no produto."}
                </p>

                <button
                  type="button"
                  onClick={handleSalvarPreco}
                  disabled={!precoSelecionado || salvandoPreco}
                  style={{
                    ...styles.primaryButton,
                    ...(!precoSelecionado || salvandoPreco
                      ? styles.disabledButton
                      : {}),
                  }}
                >
                  {salvandoPreco
                    ? "Salvando..."
                    : "Salvar preço selecionado"}
                </button>
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
}

const styles = {
  page: {
    color: "var(--rz-texto)",
    paddingBottom: "8px",
  },

  pageHeader: {
    marginBottom: "24px",
  },

  pageTitle: {
    color: "var(--rz-texto)",
    marginBottom: "8px",
  },

  pageSubtitle: {
    color: "var(--rz-texto-medio)",
    margin: 0,
  },

  layout: {
    display: "grid",
    gridTemplateColumns: "1fr 1fr",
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
  },

  resultCard: {
    backgroundColor: "var(--rz-card)",
    border: "1px solid var(--rz-borda)",
    borderRadius: "18px",
    padding: "22px",
  },

  field: {
    display: "grid",
    gap: "6px",
  },

  label: {
    fontWeight: 600,
  },

  input: {
    padding: "11px 12px",
    borderRadius: "8px",
    border: "1px solid var(--rz-borda-campo)",
    backgroundColor: "var(--rz-fundo)",
    color: "var(--rz-texto)",
  },

  inputPercentualWrapper: {
    position: "relative",
  },

  inputPercentual: {
    width: "100%",
    boxSizing: "border-box",
    padding: "11px 36px 11px 12px",
    borderRadius: "8px",
    border: "1px solid var(--rz-borda-campo)",
    backgroundColor: "var(--rz-fundo)",
    color: "var(--rz-texto)",
  },

  percentualSuffix: {
    position: "absolute",
    right: "12px",
    top: "50%",
    transform: "translateY(-50%)",
    color: "#8A7B70",
  },

  grid2: {
    display: "grid",
    gridTemplateColumns: "1fr 1fr",
    gap: "12px",
  },

  logisticaBox: {
    display: "flex",
    justifyContent: "space-between",
    padding: "12px",
    borderRadius: "10px",
    backgroundColor: "var(--rz-fundo)",
    border: "1px solid var(--rz-borda-campo)",
  },

  percentualResumo: {
    display: "flex",
    justifyContent: "space-between",
    padding: "12px",
    borderRadius: "10px",
    backgroundColor: "var(--rz-fundo)",
    border: "1px solid var(--rz-borda-campo)",
  },

  percentualResumoErro: {
    border: "1px solid #C9531E",
  },

  actions: {
    display: "flex",
    justifyContent: "flex-end",
    gap: "10px",
  },

  primaryButton: {
    border: "none",
    borderRadius: "8px",
    padding: "11px 16px",
    cursor: "pointer",
    fontWeight: 700,
    backgroundColor: "#F4B83F",
    color: "var(--rz-texto)",
  },

  secondaryButton: {
    border: "1px solid var(--rz-borda-campo)",
    borderRadius: "8px",
    padding: "11px 16px",
    cursor: "pointer",
    backgroundColor: "var(--rz-campo)",
    color: "var(--rz-texto)",
  },

  disabledButton: {
    opacity: 0.5,
    cursor: "not-allowed",
  },

  resultTitle: {
    marginTop: 0,
  },

  placeholder: {
    color: "#8A7B70",
  },

  infoSection: {
    color: "var(--rz-texto-medio)",
    paddingBottom: "12px",
    borderBottom: "1px solid var(--rz-borda-campo)",
    marginBottom: "14px",
  },

  priceCard: {
    border: "1px solid var(--rz-borda-campo)",
    borderRadius: "12px",
    padding: "14px",
    marginBottom: "10px",
    cursor: "pointer",
    backgroundColor: "var(--rz-fundo)",
  },

  priceCardHighlight: {
    border: "1px solid #2E8B57",
  },

  priceCardSelected: {
    outline: "2px solid #2D73AC",
  },

  radioRow: {
    display: "flex",
    alignItems: "center",
    gap: "7px",
    marginBottom: "8px",
  },

  radioText: {
    color: "#8A7B70",
    fontSize: "13px",
  },

  priceTitle: {
    margin: "0 0 5px",
    color: "var(--rz-texto-medio)",
  },

  priceValue: {
    margin: 0,
    fontSize: "24px",
    fontWeight: 700,
    color: "var(--rz-texto)",
  },

  editablePriceBox: {
    display: "flex",
    alignItems: "center",
    gap: "8px",
    marginTop: "6px",
  },

  currencyLabel: {
    fontSize: "18px",
    fontWeight: 700,
    color: "#8A6D00",
  },

  editablePriceInput: {
    width: "150px",
    boxSizing: "border-box",
    padding: "8px 10px",
    borderRadius: "8px",
    border: "1px solid #E0A42A",
    backgroundColor: "var(--rz-card)",
    color: "var(--rz-texto)",
    fontSize: "22px",
    fontWeight: 700,
    outline: "none",
  },

  editablePriceHint: {
    display: "block",
    marginTop: "7px",
    color: "#8A7B70",
    fontSize: "12px",
  },

  cmvPercentual: {
    display: "block",
    marginTop: "8px",
    color: "var(--rz-texto)",
    fontSize: "14px",
    fontWeight: 700,
  },

  promoGrid: {
    display: "grid",
    gridTemplateColumns: "1fr 1fr",
    gap: "10px",
  },

  saveBox: {
    borderTop: "1px solid var(--rz-borda-campo)",
    marginTop: "14px",
    paddingTop: "14px",
  },

  saveText: {
    color: "var(--rz-texto-medio)",
  },

  erro: {
    color: "#C9531E",
    margin: 0,
  },

  sucesso: {
    color: "#2E8B57",
    margin: 0,
  },

  copartCard: {
    border: "1px solid var(--rz-borda-campo)",
    borderRadius: "12px",
    backgroundColor: "var(--rz-fundo)",
    overflow: "hidden",
    marginBottom: "10px",
  },

  copartHeader: {
    padding: "11px 12px",
    borderBottom: "1px solid var(--rz-borda-campo)",
    color: "var(--rz-texto)",
    fontSize: "14px",
  },

  copartRow: {
    display: "flex",
    alignItems: "center",
    gap: "8px",
    padding: "9px 10px",
    cursor: "pointer",
    borderBottom: "1px solid var(--rz-campo)",
  },

  copartRowSelected: {
    outline: "2px solid #2D73AC",
    outlineOffset: "-2px",
  },

  copartContent: {
    display: "flex",
    justifyContent: "space-between",
    alignItems: "center",
    gap: "8px",
    width: "100%",
  },

  copartParticipation: {
    display: "block",
    marginTop: "2px",
    color: "#8A7B70",
    fontSize: "11px",
  },

  copartValue: {
    whiteSpace: "nowrap",
    fontSize: "16px",
    color: "var(--rz-texto)",
  },

  saveParametersButton: {
    width: "100%",
    border: "1px solid var(--rz-borda-campo)",
    borderRadius: "8px",
    padding: "11px 16px",
    cursor: "pointer",
    fontWeight: 700,
    backgroundColor: "var(--rz-campo)",
    color: "var(--rz-texto)",
  },
};
