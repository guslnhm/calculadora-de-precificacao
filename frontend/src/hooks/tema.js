import { useEffect, useState } from "react";

// Tema claro/escuro do site. As cores das telas são variáveis CSS (--rz-*) definidas no index.css;
// aqui só troca o atributo data-tema no <html> e guarda a escolha no navegador.

const CHAVE = "rizqTema";

export function temaSalvo() {
  try {
    const t = localStorage.getItem(CHAVE);
    if (t === "escuro" || t === "claro") return t;
  } catch {
    /* sem armazenamento */
  }
  return "claro";
}

export function aplicarTema(tema) {
  document.documentElement.dataset.tema = tema;
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute("content", tema === "escuro" ? "#1B1612" : "#509AD1");
}

export function useTema() {
  const [tema, setTema] = useState(temaSalvo);
  useEffect(() => {
    aplicarTema(tema);
    try {
      localStorage.setItem(CHAVE, tema);
    } catch {
      /* sem armazenamento */
    }
  }, [tema]);
  return [tema, () => setTema((t) => (t === "escuro" ? "claro" : "escuro"))];
}
