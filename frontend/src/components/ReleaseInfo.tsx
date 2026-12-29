import { useEffect, useState } from "react";

type Release = { version: string; revision: string };

async function loadRelease(path: string, signal: AbortSignal): Promise<Release> {
  const response = await fetch(path, { cache: "no-store", signal });
  if (!response.ok) throw new Error("Release metadata unavailable");
  const data: unknown = await response.json();
  if (!data || typeof data !== "object" || !("version" in data) || !("revision" in data)
    || typeof data.version !== "string" || typeof data.revision !== "string") {
    throw new Error("Invalid release metadata");
  }
  return { version: data.version, revision: data.revision };
}

export default function ReleaseInfo() {
  const [releases, setReleases] = useState<[Release, Release] | null>(null);
  const [unavailable, setUnavailable] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    Promise.all([loadRelease("/version.json", controller.signal), loadRelease("/version", controller.signal)])
      .then((result) => { if (!controller.signal.aborted) setReleases(result); })
      .catch(() => { if (!controller.signal.aborted) setUnavailable(true); });
    return () => controller.abort();
  }, []);

  const synchronized = releases && releases[0].version === releases[1].version
    && releases[0].revision === releases[1].revision;

  return <section className="card release-version" aria-label="Установленная версия">
    <h2>Установленная версия</h2>
    <p className="muted">Эти сведения помогут при обращении в поддержку.</p>
    {!releases && <p role="status">{unavailable ? "Сведения о версии временно недоступны." : "Определяем версию…"}</p>}
    {releases && <>
      <dl className="release-version-details">
        {releases.map((release, index) => <div key={index}>
          <dt>{index === 0 ? "Интерфейс" : "Сервер"}</dt>
          <dd><strong>{release.version}</strong> · <code title={release.revision}>{release.revision.slice(0, 12)}</code></dd>
        </div>)}
      </dl>
      <p role="status">{synchronized ? "Компоненты одной сборки." : "Компоненты разных сборок. Если обновление уже завершилось, обратитесь в поддержку."}</p>
    </>}
  </section>;
}
