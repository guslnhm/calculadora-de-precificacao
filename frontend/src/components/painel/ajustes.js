import { useCallback, useEffect, useState } from "react";
import { painelApi } from "../../services/api";
import { dataCurta } from "./fmt";

// Ajustes no cardápio: busca e marcas para os gráficos (o bloco de lançar fica em AjustesCardapio.jsx).

export function hojeIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** Ajustes da loja no intervalo dos gráficos. `ativo` = falso para o mentorado (não vê nem lança). */
export function useAjustes(chave, de, ate, ativo) {
  const [ajustes, setAjustes] = useState([]);
  const [versao, setVersao] = useState(0);
  useEffect(() => {
    if (!ativo || !chave || !de || !ate) return undefined;
    let vivo = true;
    painelApi.ajustesCardapio(chave, de, ate)
      .then((l) => { if (vivo) setAjustes(l || []); })
      .catch(() => { if (vivo) setAjustes([]); });
    return () => { vivo = false; };
  }, [chave, de, ate, ativo, versao]);
  const recarregar = useCallback(() => setVersao((v) => v + 1), []);
  return [ativo ? ajustes : [], recarregar];
}

/** Marcas para o GraficoLinha: uma por ajuste, no período que contém o dia. */
export function marcasDeAjustes(serie, ajustes) {
  const out = [];
  for (const a of ajustes) {
    const i = serie.findIndex((s) => s.periodo && a.dia >= s.periodo.inicio && a.dia <= s.periodo.fim);
    if (i >= 0) out.push({ indice: i, tipo: "ajuste", rotulo: `Ajuste em ${dataCurta(a.dia)}`, texto: a.descricao });
  }
  return out;
}

