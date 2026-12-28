export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

/** "?instancia=x" (vazio = número principal). */
function qInst(instancia) {
  return instancia ? `?instancia=${encodeURIComponent(instancia)}` : "";
}

function getToken() {
  return localStorage.getItem("token");
}

// ------ Sessão

/** Guarda a sessão depois do login (ou do cadastro pelo convite). */
export function salvarSessao(dados) {
  localStorage.setItem("token", dados.token);
  localStorage.setItem("usuarioNome", dados.nome || "");
  localStorage.setItem("perfil", dados.perfil || "");
}

export function limparSessao() {
  localStorage.removeItem("token");
  localStorage.removeItem("usuarioNome");
  localStorage.removeItem("perfil");
}

/** Toda chamada passa por aqui: se a sessão caiu (401), volta para a tela de login. */
async function fetch(url, opcoes) {
  const resposta = await window.fetch(url, opcoes);
  if (resposta.status === 401 && getToken() && !String(url).endsWith("/auth/login")) {
    limparSessao();
    window.location.assign("/");
  }
  return resposta;
}

function getHeaders(extra = {}) {
  const token = getToken();

  return {
    "Content-Type": "application/json",
    ...(token ? { Authorization: token } : {}),
    ...extra,
  };
}

export async function login(dados) {
  const response = await fetch(`${API_BASE_URL}/auth/login`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify(dados),
  });

  const body = await response.json();

  if (!response.ok) {
    throw new Error(body.mensagem || "Erro ao fazer login");
  }

  return body;
}

export async function listarLojas(plataforma = null) {
  const url = plataforma
    ? `${API_BASE_URL}/lojas?plataforma=${plataforma}`
    : `${API_BASE_URL}/lojas`;

  const response = await fetch(url, {
    headers: getHeaders(),
  });

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao listar lojas"
    );
  }

  return body;
}

export async function criarLoja(dados) {
  const response = await fetch(`${API_BASE_URL}/lojas`, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao criar loja");
  return body;
}

export async function listarItens(lojaId) {
  const url = lojaId
    ? `${API_BASE_URL}/itens?lojaId=${lojaId}`
    : `${API_BASE_URL}/itens`;

  const response = await fetch(url, {
    headers: getHeaders(),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao listar itens");
  return body;
}

export async function criarItem(dados) {
  const response = await fetch(`${API_BASE_URL}/itens`, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao criar item");
  return body;
}

export async function simularPrecificacao(dados) {
  const response = await fetch(`${API_BASE_URL}/precificacao/simular`, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao simular precificação");
  return body;
}

export async function salvarPrecoVendaItem(
  itemId,
  plataforma,
  dados
) {
  const response = await fetch(
    `${API_BASE_URL}/itens/${itemId}/preco-venda/${plataforma}`,
    {
      method: "PUT",
      headers: getHeaders(),
      body: JSON.stringify(dados),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao salvar preço de venda"
    );
  }

  return body;
}

export async function importarItensPlanilha(lojaId, arquivo) {
  const formData = new FormData();
  formData.append("lojaId", lojaId);
  formData.append("arquivo", arquivo);

  const token = getToken();

  const response = await fetch(`${API_BASE_URL}/itens/importar`, {
    method: "POST",
    headers: {
      ...(token ? { Authorization: token } : {}),
    },
    body: formData,
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao importar planilha");
  return body;
}

export async function buscarPercentuaisLoja(lojaId) {
  const response = await fetch(`${API_BASE_URL}/lojas/${lojaId}/percentuais`, {
    headers: getHeaders(),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao buscar percentuais da loja");
  return body;
}

export async function salvarPercentuaisLoja(lojaId, dados) {
  const response = await fetch(`${API_BASE_URL}/lojas/${lojaId}/percentuais`, {
    method: "PUT",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao salvar percentuais da loja");
  return body;
}

export async function editarItem(itemId, dados) {
  const response = await fetch(`${API_BASE_URL}/itens/${itemId}`, {
    method: "PUT",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) throw new Error(body.mensagem || "Erro ao editar item");
  return body;
}

export async function desativarItem(itemId) {
  const response = await fetch(`${API_BASE_URL}/itens/${itemId}`, {
    method: "DELETE",
    headers: getHeaders(),
  });

  if (!response.ok) {
    let body = {};
    try {
      body = await response.json();
    } catch {
      body = {};
    }

    throw new Error(body.mensagem || "Erro ao desativar item");
  }
}

export async function simularPrecificacaoReversa(dados) {
  const response = await fetch(`${API_BASE_URL}/precificacao/reversa`, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();
  if (!response.ok) {
    throw new Error(body.mensagem || "Erro ao simular precificação reversa");
  }

  return body;
}

export async function simularPrecificacao99(dados) {
  const response = await fetch(`${API_BASE_URL}/precificacao/99food`, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(dados),
  });

  const body = await response.json();

  if (!response.ok) {
    throw new Error(body.mensagem || "Erro ao simular precificação 99Food");
  }

  return body;
}

export async function buscarConfiguracaoPlataforma(lojaId, plataforma) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}/configuracoes/${plataforma}`,
    {
      method: "GET",
      headers: getHeaders(),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao buscar parâmetros da loja"
    );
  }

  return body;
}

export async function salvarConfiguracaoPlataforma(lojaId, dados) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}/configuracoes`,
    {
      method: "PUT",
      headers: getHeaders(),
      body: JSON.stringify(dados),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao salvar parâmetros da loja"
    );
  }

  return body;
}

export async function buscarPlataformasLoja(lojaId) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}/plataformas`,
    {
      method: "GET",
      headers: getHeaders(),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao buscar plataformas da loja"
    );
  }

  return body;
}

export async function atualizarPlataformasLoja(lojaId, plataformas) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}/plataformas`,
    {
      method: "PUT",
      headers: getHeaders(),
      body: JSON.stringify({
        plataformas,
      }),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao atualizar plataformas da loja"
    );
  }

  return body;
}

export async function desativarLoja(lojaId) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}`,
    {
      method: "DELETE",
      headers: getHeaders(),
    }
  );

  if (!response.ok) {
    let body = {};

    try {
      body = await response.json();
    } catch {
      body = {};
    }

    throw new Error(
      body.mensagem || "Erro ao desativar loja"
    );
  }
}

// ------

export async function atualizarLoja(lojaId, dados) {
  const response = await fetch(
    `${API_BASE_URL}/lojas/${lojaId}`,
    {
      method: "PUT",
      headers: getHeaders(),
      body: JSON.stringify(dados),
    }
  );

  const body = await response.json();

  if (!response.ok) {
    throw new Error(
      body.mensagem || "Erro ao atualizar loja"
    );
  }

  return body;
}
// ------ Monitor iFood e grupos de WhatsApp

async function requisicao(metodo, caminho, dados) {
  const response = await fetch(`${API_BASE_URL}${caminho}`, {
    method: metodo,
    headers: getHeaders(),
    ...(dados !== undefined ? { body: JSON.stringify(dados) } : {}),
  });

  let body = null;
  const texto = await response.text();
  if (texto) {
    try {
      body = JSON.parse(texto);
    } catch {
      body = texto;
    }
  }

  if (!response.ok) {
    const mensagem =
      (body && (body.mensagem || body.erro || body.message)) ||
      `Erro ${response.status} ao chamar ${caminho}`;
    throw new Error(typeof mensagem === "string" ? mensagem : JSON.stringify(mensagem));
  }

  return body;
}

function query(params) {
  const q = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (Array.isArray(v)) v.forEach((x) => q.append(k, x));
    else if (v !== undefined && v !== null && v !== "") q.append(k, v);
  });
  const s = q.toString();
  return s ? `?${s}` : "";
}

export const monitorApi = {
  painel: () => requisicao("GET", "/monitor/lojas"),
  lojasIfood: () => requisicao("GET", "/monitor/lojas-ifood"),
  incidentes: (de, ate, lojas) => requisicao("GET", `/monitor/incidentes${query({ de, ate, lojas })}`),
  historico: (merchantId, de, ate) =>
    requisicao("GET", `/monitor/historico/${encodeURIComponent(merchantId)}${query({ de, ate })}`),
  mensagens: (limite = 100) => requisicao("GET", `/monitor/mensagens${query({ limite })}`),
  configuracao: () => requisicao("GET", "/monitor/configuracao"),
  rodarCiclo: () => requisicao("POST", "/monitor/ciclo"),
  enviarResumo: (dia) => requisicao("POST", `/monitor/resumo${query({ dia })}`),
};

export const whatsappApi = {
  grupos: () => requisicao("GET", "/whatsapp/grupos"),
  criarGrupo: (dados) => requisicao("POST", "/whatsapp/grupos", dados),
  atualizarGrupo: (id, dados) => requisicao("PUT", `/whatsapp/grupos/${id}`, dados),
  removerGrupo: (id) => requisicao("DELETE", `/whatsapp/grupos/${id}`),
  gruposDisponiveis: (instancia) => requisicao("GET", `/whatsapp/grupos-disponiveis${qInst(instancia)}`),
  situacao: (instancia) => requisicao("GET", `/whatsapp/situacao${qInst(instancia)}`),
  conectar: (instancia) => requisicao("POST", `/whatsapp/conectar${qInst(instancia)}`),
  reconectar: (instancia) => requisicao("POST", `/whatsapp/reconectar${qInst(instancia)}`),
  conectarPorCodigo: (instancia, telefone) =>
    requisicao("POST", `/whatsapp/conectar${qInst(instancia)}${instancia ? "&" : "?"}telefone=${encodeURIComponent(telefone)}`),
  numeros: () => requisicao("GET", "/whatsapp/numeros"),
  criarNumero: (nome) => requisicao("POST", "/whatsapp/numeros", { nome }),
  removerNumero: (instancia) => requisicao("DELETE", `/whatsapp/numeros/${encodeURIComponent(instancia)}`),
  moverTodos: (instancia) => requisicao("POST", `/whatsapp/numeros/mover-todos${qInst(instancia)}`),
  testarGrupo: (id) => requisicao("POST", `/whatsapp/grupos/${id}/teste`),
};

export const cardapioApi = {
  lojas: () => requisicao("GET", "/cardapio/lojas"),
  itensTop: () => requisicao("GET", "/painel/itens-top"),
  avisoModos: () => requisicao("GET", "/painel/itens-aviso"),
  salvarAvisoModo: (merchantId, modo) => requisicao("PUT", `/painel/itens-aviso/${encodeURIComponent(merchantId)}`, { modo }),
  pausados: () => requisicao("GET", "/cardapio/pausados"),
  cardapio: (merchantId, atualizar = false) =>
    requisicao("GET", `/cardapio/${encodeURIComponent(merchantId)}${atualizar ? "?atualizar=true" : ""}`),
  alterarStatus: (merchantId, tipo, id, status) =>
    requisicao("POST", `/cardapio/${encodeURIComponent(merchantId)}/status`, { tipo, id, status }),
  alterarPreco: (merchantId, tipo, id, preco) =>
    requisicao("POST", `/cardapio/${encodeURIComponent(merchantId)}/preco`, { tipo, id, preco }),
  alteracoes: (merchantId) => requisicao("GET", `/cardapio/${encodeURIComponent(merchantId)}/alteracoes`),
  desfazer: (id) => requisicao("POST", `/cardapio/alteracoes/${id}/desfazer`),
  criarCategoria: (m, nome) => requisicao("POST", `/cardapio/${encodeURIComponent(m)}/categorias`, { nome }),
  criarItem: (m, dados) => requisicao("POST", `/cardapio/${encodeURIComponent(m)}/itens`, dados),
  editarItem: (m, itemId, dados) =>
    requisicao("PUT", `/cardapio/${encodeURIComponent(m)}/itens/${encodeURIComponent(itemId)}`, dados),
  criarComplementos: (m, itemId, dados) =>
    requisicao("POST", `/cardapio/${encodeURIComponent(m)}/itens/${encodeURIComponent(itemId)}/complementos`, dados),
  editarComplemento: (m, itemId, optionId, dados) =>
    requisicao(
      "PUT",
      `/cardapio/${encodeURIComponent(m)}/itens/${encodeURIComponent(itemId)}/complementos/${encodeURIComponent(optionId)}`,
      dados
    ),
  /** Envia a foto ao iFood e devolve o imagePath. */
  enviarFoto: async (m, arquivo) => {
    const form = new FormData();
    form.append("arquivo", arquivo);
    const token = getToken();
    const response = await fetch(`${API_BASE_URL}/cardapio/${encodeURIComponent(m)}/fotos`, {
      method: "POST",
      headers: { ...(token ? { Authorization: token } : {}) },
      body: form,
    });
    const texto = await response.text();
    let body = null;
    try {
      body = texto ? JSON.parse(texto) : null;
    } catch {
      body = texto;
    }
    if (!response.ok) throw new Error((body && (body.mensagem || body.message)) || `Erro ${response.status} ao enviar a foto`);
    return body.imagePath;
  },
};

export const lojaIfoodApi = {
  lojas: () => requisicao("GET", "/ifood/lojas"),
  info: (m) => requisicao("GET", `/ifood/lojas/${encodeURIComponent(m)}`),
  pausas: (m) => requisicao("GET", `/ifood/lojas/${encodeURIComponent(m)}/pausas`),
  pausar: (m, minutos, descricao) => requisicao("POST", `/ifood/lojas/${encodeURIComponent(m)}/pausas`, { minutos, descricao }),
  removerPausa: (m, pausaId) =>
    requisicao("DELETE", `/ifood/lojas/${encodeURIComponent(m)}/pausas${pausaId ? `/${encodeURIComponent(pausaId)}` : ""}`),
  horarios: (m) => requisicao("GET", `/ifood/lojas/${encodeURIComponent(m)}/horarios`),
  definirHorarios: (m, dias) => requisicao("PUT", `/ifood/lojas/${encodeURIComponent(m)}/horarios`, dias),
};

// Controle de CMV
export const cmvApi = {
  lojas: () => requisicao("GET", "/cmv/lojas"),
  loja: (lojaId) => requisicao("GET", `/cmv/lojas/${lojaId}`),
  novoItem: (lojaId, item) => requisicao("POST", `/cmv/lojas/${lojaId}/itens`, item),
  salvarCmv: (itemId, cmv) => requisicao("PUT", `/cmv/itens/${itemId}/cmv`, { cmv }),
  comercializado: (itemId, valor) => requisicao("PUT", `/cmv/itens/${itemId}/comercializado`, { valor }),
  historico: (itemId) => requisicao("GET", `/cmv/itens/${itemId}/historico`),
  cardapioIfood: (lojaId) => requisicao("GET", `/cmv/lojas/${lojaId}/cardapio-ifood`),
  importarIfood: (lojaId, chaves) => requisicao("POST", `/cmv/lojas/${lojaId}/importar-ifood`, { chaves }),
  lerPlanilha: async (lojaId, arquivo) => {
    const formData = new FormData();
    formData.append("arquivo", arquivo);
    const token = getToken();
    const response = await fetch(`${API_BASE_URL}/cmv/lojas/${lojaId}/planilha`, {
      method: "POST",
      headers: { ...(token ? { Authorization: token } : {}) },
      body: formData,
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(body.mensagem || "Erro ao ler a planilha");
    return body;
  },
  salvarPlanilha: (lojaId, linhas) => requisicao("POST", `/cmv/lojas/${lojaId}/planilha/salvar`, { linhas }),
  baixarModelo: async (lojaId, nomeArquivo) => {
    const response = await fetch(`${API_BASE_URL}/cmv/lojas/${lojaId}/planilha-modelo`, { headers: getHeaders() });
    if (!response.ok) throw new Error(`Erro ${response.status} ao gerar a planilha`);
    const blob = await response.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = nomeArquivo || `custos-loja-${lojaId}.xlsx`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  },
  atualizarPrecos: (lojaId, itemIds, merchantId) =>
    requisicao("POST", `/cmv/lojas/${lojaId}/atualizar-precos`, { itemIds: itemIds || [], merchantId: merchantId || null }),
};

// Lojas da calculadora ligadas às unidades do iFood
export const lojasIfoodApi = {
  painel: () => requisicao("GET", "/lojas-ifood"),
  vincular: (lojaId, merchantIds, principal) => requisicao("PUT", `/lojas-ifood/${lojaId}`, { merchantIds, principal }),
  aceitarSugestoes: () => requisicao("POST", "/lojas-ifood/aceitar-sugestoes"),
  criar: (merchantId) => requisicao("POST", "/lojas-ifood/criar", { merchantId }),
};

export const reajusteApi = {
  todasLojasIfood: () => requisicao("GET", "/reajuste/lojas-ifood"),
  loja: (lojaId) => requisicao("GET", `/reajuste/${lojaId}`),
  salvarRegras: (lojaId, regras) => requisicao("PUT", `/reajuste/${lojaId}/regras`, regras),
  salvarLojasIfood: (lojaId, merchantIds) => requisicao("PUT", `/reajuste/${lojaId}/lojas-ifood`, { merchantIds }),
  desligarLojaIfood: (lojaId, merchantId) =>
    requisicao("DELETE", `/reajuste/${lojaId}/lojas-ifood/${encodeURIComponent(merchantId)}`),
  vinculos: (lojaId, merchantId) => requisicao("GET", `/reajuste/${lojaId}/vinculos/${encodeURIComponent(merchantId)}`),
  salvarVinculos: (lojaId, merchantId, lista) =>
    requisicao("PUT", `/reajuste/${lojaId}/vinculos/${encodeURIComponent(merchantId)}`, lista),
  aceitarSugestoes: (lojaId, merchantId, minimo) =>
    requisicao("POST", `/reajuste/${lojaId}/vinculos/${encodeURIComponent(merchantId)}/aceitar-sugestoes${query({ minimo })}`),
  previa: (lojaId, fonte) => requisicao("GET", `/reajuste/${lojaId}/previa${query({ fonte })}`),
  publicar: (lojaId, fonte, chaves) => requisicao("POST", `/reajuste/${lojaId}/publicar`, { fonte, chaves }),
  lotes: (lojaId) => requisicao("GET", `/reajuste/${lojaId}/lotes`),
  lote: (id) => requisicao("GET", `/reajuste/lotes/${id}`),
  desfazerLote: (id) => requisicao("POST", `/reajuste/lotes/${id}/desfazer`),
  importarIfood: (lojaId, merchantId) => requisicao("POST", `/reajuste/${lojaId}/importar-ifood`, { merchantId }),
  precos: (lojaId) => requisicao("GET", `/reajuste/${lojaId}/precos`),
  salvarPrecos: (lojaId, lista) => requisicao("PUT", `/reajuste/${lojaId}/precos`, lista),
};

/** Baixa a planilha .xlsx com os itens da loja, o CMV e os preços já salvos. */
export async function exportarItensPlanilha(lojaId, nomeArquivo) {
  const response = await fetch(`${API_BASE_URL}/itens/exportar?lojaId=${lojaId}`, { headers: getHeaders() });
  if (!response.ok) {
    let msg = `Erro ${response.status} ao gerar a planilha`;
    try {
      const body = await response.json();
      msg = body.mensagem || msg;
    } catch {
      /* corpo não é JSON */
    }
    throw new Error(msg);
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = nomeArquivo || `itens-loja-${lojaId}.xlsx`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Baixa a planilha .xlsx com os itens da loja para o cliente preencher o custo. */
export async function baixarPlanilhaCustos(lojaId, nomeArquivo) {
  const response = await fetch(`${API_BASE_URL}/itens/planilha-custos?lojaId=${lojaId}`, { headers: getHeaders() });
  if (!response.ok) {
    let msg = `Erro ${response.status} ao gerar a planilha`;
    try {
      const body = await response.json();
      msg = body.mensagem || msg;
    } catch {
      /* corpo não é JSON */
    }
    throw new Error(msg);
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = nomeArquivo || `custos-loja-${lojaId}.xlsx`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export const avaliacoesApi = {
  situacao: () => requisicao("GET", "/ifood/avaliacoes/situacao"),
  lojas: () => requisicao("GET", "/ifood/avaliacoes/lojas"),
  resumo: (merchantId) => requisicao("GET", `/ifood/avaliacoes/${merchantId}/resumo`),
  listar: (merchantId, { pagina, tamanho, de, ate } = {}) =>
    requisicao("GET", `/ifood/avaliacoes/${merchantId}${query({ pagina, tamanho, de, ate })}`),
  detalhe: (merchantId, reviewId) => requisicao("GET", `/ifood/avaliacoes/${merchantId}/${reviewId}`),
  responder: (merchantId, reviewId, texto) =>
    requisicao("POST", `/ifood/avaliacoes/${merchantId}/${reviewId}/resposta`, { texto }),
  /** Cenários da homologação: devolve status e corpo como vieram, mesmo em erro. */
  testar: async (metodo, caminho, dados) => {
    const r = await fetch(`${API_BASE_URL}/ifood/avaliacoes/${caminho}`, {
      method: metodo,
      headers: getHeaders(),
      ...(dados !== undefined ? { body: JSON.stringify(dados) } : {}),
    });
    const texto = await r.text();
    let body = texto;
    try { body = texto ? JSON.parse(texto) : null; } catch { /* texto puro */ }
    return { status: r.status, body };
  },
};

export const superApi = {
  loja: (chave) => requisicao("GET", `/painel/super${query({ chave })}`),
  carteira: () => requisicao("GET", "/painel/super/carteira"),
  salvarNivel: (dados) => requisicao("PUT", "/painel/super/nivel", dados),
  coletarAvaliacoes: () => requisicao("POST", "/painel/super/avaliacoes/coletar"),
};

export const painelApi = {
  alteracaoCardapio: (dados) => requisicao("PUT", "/painel/alteracao-cardapio", dados),
  rqs: () => requisicao("GET", "/painel/rqs"),
  rqsLoja: (shopId) => requisicao("GET", `/painel/rqs/lojas/${encodeURIComponent(shopId)}`),
  salvarLeituraRqs: (shopId, dados) => requisicao("POST", `/painel/rqs/lojas/${encodeURIComponent(shopId)}/leituras`, dados),
  rqsCampanhas: () => requisicao("GET", "/painel/rqs/campanhas"),
  novosMentorados: (encerradas) => requisicao("GET", `/painel/novos-mentorados${query({ encerradas: encerradas || undefined })}`),
  novoMentorado: (chave, semana) => requisicao("GET", `/painel/novos-mentorados/${encodeURIComponent(chave)}${query({ semana })}`),
  salvarDiaAlteracao: (chave, dados) => requisicao("PUT", `/painel/novos-mentorados/${encodeURIComponent(chave)}/dia`, dados),
  salvarSemanaAcomp: (chave, inicio, dados) =>
    requisicao("PUT", `/painel/novos-mentorados/${encodeURIComponent(chave)}/semanas/${inicio}`, dados),
  ajustesCardapio: (chave, de, ate) => requisicao("GET", `/painel/ajustes-cardapio${query({ chave, de, ate })}`),
  criarAjusteCardapio: (dados) => requisicao("POST", "/painel/ajustes-cardapio", dados),
  editarAjusteCardapio: (id, dados) => requisicao("PUT", `/painel/ajustes-cardapio/${id}`, dados),
  excluirAjusteCardapio: (id) => requisicao("DELETE", `/painel/ajustes-cardapio/${id}`),
  carteira: (tipo, inicio, plataforma, inativas) =>
    requisicao("GET", `/painel/carteira${query({ tipo, inicio, plataforma, inativas: inativas ? "true" : undefined })}`),
  lojasInativas: () => requisicao("GET", "/painel/lojas-inativas"),
  marcarInativas: (chaves, inativa) => requisicao("POST", "/painel/lojas-inativas", { chaves, inativa }),
  loja: (chave, tipo, inicio, quantos, plataforma) =>
    requisicao("GET", `/painel/loja${query({ chave, tipo, inicio, quantos, plataforma })}`),
  custos: (chave, inicio, fim) => requisicao("GET", `/painel/custos${query({ chave, inicio, fim })}`),
  salvarManual: (dados) => requisicao("PUT", "/painel/manual", dados),
  salvarManual99: (dados) => requisicao("PUT", "/painel/manual99", dados),
  status: () => requisicao("GET", "/painel/status"),
  coletar: () => requisicao("POST", "/painel/coletar"),
  coletarLoja: (merchantId) => requisicao("POST", `/painel/coletar/${encodeURIComponent(merchantId)}`),
  importarBi: () => requisicao("POST", "/painel/importar-bi"),
  operacoesBi: () => requisicao("GET", "/painel/operacoes-bi"),
  vincularOperacao: (idOperacao, merchantId) => requisicao("PUT", `/painel/operacoes-bi/${idOperacao}`, { merchantId }),
  enviarRelatorio: (arquivo) => enviarArquivo("/painel/base/relatorio", arquivo),
};

// Visão do dia (ontem por padrão)
export const diaApi = {
  loja: (chave, dia) => requisicao("GET", `/painel/dia${query({ chave, dia: dia || undefined })}`),
  carteira: (dia) => requisicao("GET", `/painel/dia/carteira${query({ dia: dia || undefined })}`),
};

// Clientes (donos) e as lojas de cada um
export const clientesApi = {
  listar: () => requisicao("GET", "/painel/clientes"),
  criar: (nome, chaves) => requisicao("POST", "/painel/clientes", { nome, chaves }),
  atualizar: (id, dados) => requisicao("PUT", `/painel/clientes/${id}`, dados),
  apagar: (id) => requisicao("DELETE", `/painel/clientes/${id}`),
  importarBi: () => requisicao("POST", "/painel/clientes/importar-bi"),
};

// Base histórica (banco "pedidos")
export const baseApi = {
  status: () => requisicao("GET", "/painel/base/status"),
  metricas: (tipo, inicio) => requisicao("GET", `/painel/base/metricas${query({ tipo, inicio })}`),
  salvarMetrica: (dados) => requisicao("PUT", "/painel/base/metricas", dados),
  semOperacao: () => requisicao("GET", "/painel/base/sem-operacao"),
  operacoes: () => requisicao("GET", "/painel/base/operacoes"),
  cadastrarOperacao: (dados) => requisicao("POST", "/painel/base/operacoes", dados),
  consultar: (sql, limite) => requisicao("POST", "/painel/base/consulta", { sql, limite }),
  importarValoresPortal: (arquivo) => enviarArquivo("/painel/base/valores-portal", arquivo),
  reprocessar: (de, ate) => requisicao("POST", "/painel/base/reprocessar", { de, ate }),
};

export const food99Api = {
  situacao: () => requisicao("GET", "/painel/99food/situacao"),
  link: () => requisicao("POST", "/painel/99food/link-autorizacao"),
  diagnostico: () => requisicao("GET", "/painel/99food/diagnostico"),
  coletar: (de, ate) => requisicao("POST", `/painel/99food/coletar${query({ de, ate })}`),
  dias: (de, ate) => requisicao("GET", `/painel/99food/dias${query({ de, ate })}`),
  vinculos: () => requisicao("GET", "/painel/99food/vinculos"),
  vincular: (shopId, chave) => requisicao("PUT", `/painel/99food/vinculos/${encodeURIComponent(shopId)}`, { chave }),
  vincularAutomatico: () => requisicao("POST", "/painel/99food/vinculos/automatico"),
};

/** Financeiro iFood (módulo Financial). */
export const financeiroApi = {
  situacao: () => requisicao("GET", "/painel/ifood-fin/situacao"),
  coletar: (de, ate) => requisicao("POST", `/painel/ifood-fin/coletar${query({ de, ate })}`),
  resumo: (merchantId, de, ate) => requisicao("GET", `/painel/ifood-fin/resumo${query({ merchantId, de, ate })}`),
  pedirConciliacao: (merchantId, competencia) => requisicao("POST", "/painel/ifood-fin/conciliacao", { merchantId, competencia }),
  atualizarConciliacao: (merchantId, competencia) =>
    requisicao("POST", "/painel/ifood-fin/conciliacao/atualizar", { merchantId, competencia }),
  baixarCsv: (merchantId, tipo, de, ate) =>
    baixarArquivo(`/painel/ifood-fin/csv${query({ merchantId, tipo, de, ate })}`, `${tipo}-${de}-a-${ate}.csv`),
  baixarConciliacao: (merchantId, competencia) =>
    baixarArquivo(`/painel/ifood-fin/conciliacao.csv${query({ merchantId, competencia })}`, `conciliacao-${competencia}.csv`),
};

/** Baixa um arquivo autenticado e abre o "salvar como" do navegador. */
async function baixarArquivo(caminho, nome) {
  const response = await fetch(`${API_BASE_URL}${caminho}`, { headers: getHeaders() });
  if (!response.ok) {
    let msg = `Erro ${response.status} ao baixar`;
    try {
      const b = await response.json();
      msg = b.mensagem || b.erro || msg;
    } catch {
      /* corpo não é JSON */
    }
    throw new Error(msg);
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = nome;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}

/** Envia um arquivo (multipart). */
async function enviarArquivo(caminho, arquivo) {
  const form = new FormData();
  form.append("arquivo", arquivo);
  const token = getToken();
  const response = await fetch(`${API_BASE_URL}${caminho}`, {
    method: "POST",
    headers: token ? { Authorization: token } : {},
    body: form,
  });
  const texto = await response.text();
  let body = null;
  try {
    body = texto ? JSON.parse(texto) : null;
  } catch {
    body = texto;
  }
  if (!response.ok) {
    const mensagem = response.status === 413
      ? "Arquivo grande demais (máximo de 60 MB)"
      : (body && (body.mensagem || body.erro || body.message)) || `Erro ${response.status} ao enviar o arquivo`;
    throw new Error(typeof mensagem === "string" ? mensagem : JSON.stringify(mensagem));
  }
  return body;
}

export const authApi = {
  eu: () => requisicao("GET", "/auth/eu"),
  sair: () => requisicao("POST", "/auth/logout"),
  trocarSenha: (atual, nova) => requisicao("PUT", "/auth/senha", { atual, nova }),
};

// Rotas públicas (sem login)
export const conviteApi = {
  ver: (token) => requisicao("GET", `/convites/${encodeURIComponent(token)}`),
  aceitar: (token, dados) => requisicao("POST", `/convites/${encodeURIComponent(token)}/aceitar`, dados),
  verLinkSenha: (token) => requisicao("GET", `/senha/${encodeURIComponent(token)}`),
  novaSenha: (token, senha) => requisicao("POST", `/senha/${encodeURIComponent(token)}`, { senha }),
};

export const acessosApi = {
  lojas: () => requisicao("GET", "/acessos/lojas"),
  convites: () => requisicao("GET", "/acessos/convites"),
  criarConvite: (dados) => requisicao("POST", "/acessos/convites", dados),
  revogarConvite: (id) => requisicao("DELETE", `/acessos/convites/${id}`),
  usuarios: () => requisicao("GET", "/acessos/usuarios"),
  editarUsuario: (id, dados) => requisicao("PUT", `/acessos/usuarios/${id}`, dados),
  linkSenha: (id) => requisicao("POST", `/acessos/usuarios/${id}/link-senha`),
  adesao: () => requisicao("GET", "/acessos/adesao"),
  externos: () => requisicao("GET", "/acessos/externo"),
  criarExterno: (dados) => requisicao("POST", "/acessos/externo", dados),
  editarExterno: (id, dados) => requisicao("PUT", `/acessos/externo/${id}`, dados),
  novaChaveExterno: (id) => requisicao("POST", `/acessos/externo/${id}/nova-chave`),
  excluirExterno: (id) => requisicao("DELETE", `/acessos/externo/${id}`),
};
