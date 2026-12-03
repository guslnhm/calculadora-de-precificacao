import { useEffect, useState } from "react";

const CONSULTA = "(max-width: 760px)";

/** true em telas de celular (até 760px). Atualiza ao girar o aparelho ou redimensionar a janela. */
export default function useMobile() {
  const [mobile, setMobile] = useState(() => typeof window !== "undefined" && window.matchMedia?.(CONSULTA).matches);
  useEffect(() => {
    const mq = window.matchMedia?.(CONSULTA);
    if (!mq) return undefined;
    const aoMudar = (e) => setMobile(e.matches);
    mq.addEventListener("change", aoMudar);
    return () => mq.removeEventListener("change", aoMudar);
  }, []);
  return mobile;
}
