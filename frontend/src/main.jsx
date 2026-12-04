import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import InstalarApp from "./components/InstalarApp";
import "./index.css";
import { aplicarTema, temaSalvo } from "./hooks/tema";

// aplica o tema antes de desenhar, para não piscar claro ao abrir no escuro
aplicarTema(temaSalvo());

ReactDOM.createRoot(document.getElementById("root")).render(
  <React.StrictMode>
    <BrowserRouter>
      <App />
      <InstalarApp />
    </BrowserRouter>
  </React.StrictMode>
);

// App instalável (PWA): o service worker só entra no site publicado, não no modo dev.
if (import.meta.env.PROD && "serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("/sw.js").catch(() => {});
  });
}
