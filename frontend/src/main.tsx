import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import { AuthProvider } from "./auth";
import { applyDesign, DesignProvider, savedDesign } from "./design";
import "@fontsource-variable/inter";
import "./styles.css";
import "./classic-compat.css";

const root = ReactDOM.createRoot(document.getElementById("root")!);
void applyDesign(savedDesign()).catch((error) => {
  console.error("Не удалось загрузить новый дизайн", error);
  return applyDesign("classic", true);
}).then(() => root.render(
  <React.StrictMode>
    <BrowserRouter>
      <DesignProvider>
        <AuthProvider>
          <App />
        </AuthProvider>
      </DesignProvider>
    </BrowserRouter>
  </React.StrictMode>,
));
