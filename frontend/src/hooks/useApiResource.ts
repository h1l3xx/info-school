import { useEffect, useState } from "react";
import { api } from "../api";

/** A response belongs to its request key, not whichever child/filter is currently visible. */
export function useApiResource<T>(path: string | null) {
  const [state, setState] = useState<{
    path: string | null; data: T | null; error: string | null; loading: boolean;
  }>({ path: null, data: null, error: null, loading: false });

  useEffect(() => {
    if (path === null) return;
    const controller = new AbortController();
    let active = true;
    setState({ path, data: null, error: null, loading: true });
    api<T>(path, { signal: controller.signal }).then(
      (data) => { if (active) setState({ path, data, error: null, loading: false }); },
      (error) => {
        if (active) setState({ path, data: null, error: error instanceof Error ? error.message : "Ошибка", loading: false });
      },
    );
    return () => { active = false; controller.abort(); };
  }, [path]);

  // Hide old data in the very render that changed the key, even before effect cleanup.
  return state.path === path ? state : { path, data: null, error: null, loading: path !== null };
}
