import { useEffect, useState } from "react";

// Faixa que convida a instalar o site como app na tela inicial do celular/computador.
// Android e Chrome: usa o pedido de instalação do próprio navegador.
// iPhone (Safari): o iOS não deixa o site instalar sozinho, então mostramos o passo a passo.

const CHAVE = "pwaConviteFechado";

function jaInstalado() {
  return window.matchMedia?.("(display-mode: standalone)").matches || window.navigator.standalone === true;
}

function ehIphone() {
  const ua = window.navigator.userAgent;
  const ios = /iPhone|iPad|iPod/.test(ua) || (ua.includes("Macintosh") && navigator.maxTouchPoints > 1);
  return ios && /Safari/.test(ua) && !/CriOS|FxiOS|EdgiOS/.test(ua);
}

function lerFechado() {
  try { return localStorage.getItem(CHAVE) === "1"; } catch { return false; }
}

export default function InstalarApp() {
  const [pedido, setPedido] = useState(null);
  const [fechado, setFechado] = useState(lerFechado);
  const [iphone] = useState(ehIphone);

  useEffect(() => {
    const aoOferecer = (e) => { e.preventDefault(); setPedido(e); };
    const aoInstalar = () => setPedido(null);
    window.addEventListener("beforeinstallprompt", aoOferecer);
    window.addEventListener("appinstalled", aoInstalar);
    return () => {
      window.removeEventListener("beforeinstallprompt", aoOferecer);
      window.removeEventListener("appinstalled", aoInstalar);
    };
  }, []);

  if (fechado || jaInstalado() || (!pedido && !iphone)) return null;

  function fechar() {
    try { localStorage.setItem(CHAVE, "1"); } catch { /* sem armazenamento */ }
    setFechado(true);
  }

  async function instalar() {
    pedido.prompt();
    await pedido.userChoice.catch(() => null);
    setPedido(null);
  }

  return (
    <div style={styles.faixa} role="dialog" aria-label="Instalar o app RIZQ">
      <img src="/pwa/icon-192.png" alt="" style={styles.icone} />
      <div style={styles.texto}>
        <strong style={styles.titulo}>Use a RIZQ como app</strong>
        {pedido ? (
          <span>Instale na tela inicial e abra o painel com um toque.</span>
        ) : (
          <span>
            No Safari, toque em <b>Compartilhar</b> <span aria-hidden="true">⬆︎</span> e depois em{" "}
            <b>Adicionar à Tela de Início</b>.
          </span>
        )}
      </div>
      {pedido && <button style={styles.instalar} onClick={instalar}>Instalar</button>}
      <button style={styles.fechar} onClick={fechar} aria-label="Fechar">×</button>
    </div>
  );
}

const styles = {
  faixa: {
    position: "fixed",
    left: 12,
    right: 12,
    bottom: "calc(12px + env(safe-area-inset-bottom) + var(--barra-app, 0px))",
    maxWidth: 520,
    margin: "0 auto",
    display: "flex",
    alignItems: "center",
    gap: 12,
    padding: "12px 14px",
    background: "var(--rz-card)",
    color: "#1F2A37",
    borderRadius: 14,
    boxShadow: "0 8px 28px rgba(0,0,0,0.18)",
    fontFamily: "Lexend, Arial, sans-serif",
    fontSize: 13,
    lineHeight: 1.4,
    zIndex: 1000,
  },
  icone: { width: 40, height: 40, borderRadius: 10, flexShrink: 0 },
  texto: { display: "flex", flexDirection: "column", gap: 2, flex: 1 },
  titulo: { fontSize: 14 },
  instalar: {
    background: "#509AD1",
    color: "#FFFFFF",
    border: "none",
    borderRadius: 8,
    padding: "8px 14px",
    fontWeight: 600,
    cursor: "pointer",
    flexShrink: 0,
  },
  fechar: {
    background: "transparent",
    border: "none",
    fontSize: 22,
    lineHeight: 1,
    color: "#6B7280",
    cursor: "pointer",
    padding: 4,
    flexShrink: 0,
  },
};
