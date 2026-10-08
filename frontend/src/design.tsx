import { createContext, useContext, useState, type ReactNode } from "react";
import platformCssUrl from "./platform.css?url";
import loginCssUrl from "./login.css?url";

export type Design = "classic" | "new";

const STORAGE_KEY = "designVariant";
const stylesheets = [
  { id: "new-platform-design", href: platformCssUrl },
  { id: "new-login-design", href: loginCssUrl },
];
let newStylesReady: Promise<void> | null = null;

export function savedDesign(): Design {
  return localStorage.getItem(STORAGE_KEY) === "new" ? "new" : "classic";
}

function prepareNewStyles(): Promise<void> {
  if (newStylesReady) return newStylesReady;
  newStylesReady = Promise.all(stylesheets.map(({ id, href }) => new Promise<void>((resolve, reject) => {
    const link = document.createElement("link");
    link.id = id;
    link.rel = "stylesheet";
    link.href = href;
    link.media = "not all";
    link.onload = () => resolve();
    link.onerror = () => reject(new Error(`Не удалось загрузить оформление: ${id}`));
    document.head.append(link);
  }))).then(() => undefined).catch((error) => {
    newStylesReady = null;
    stylesheets.forEach(({ id }) => document.getElementById(id)?.remove());
    throw error;
  });
  return newStylesReady;
}

export async function applyDesign(design: Design, persist = false) {
  if (design === "new") await prepareNewStyles();
  for (const { id } of stylesheets) {
    const link = document.getElementById(id) as HTMLLinkElement | null;
    if (link) link.media = design === "new" ? "all" : "not all";
  }
  document.documentElement.dataset.design = design;
  if (persist) localStorage.setItem(STORAGE_KEY, design);
}

const DesignContext = createContext<{
  design: Design;
  toggleDesign: () => void;
}>(null!);

export function DesignProvider({ children }: { children: ReactNode }) {
  const [design, setDesign] = useState<Design>(savedDesign);
  async function toggleDesign() {
    const next = design === "classic" ? "new" : "classic";
    try {
      await applyDesign(next, true);
      setDesign(next);
    } catch (error) {
      console.error(error);
    }
  }
  return <DesignContext.Provider value={{ design, toggleDesign }}>{children}</DesignContext.Provider>;
}

export function useDesign() {
  return useContext(DesignContext);
}
