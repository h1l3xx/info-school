import { FormEvent, useState } from "react";
import { useAuth } from "../auth";
import { ErrorAlert } from "../components/ui";
import BrandMark from "../components/BrandMark";
import { useDesign } from "../design";

export default function LoginPage() {
  const { login } = useAuth();
  const { design, toggleDesign } = useDesign();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await login(email, password);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка входа");
    } finally {
      setBusy(false);
    }
  }

  if (design === "classic") return (
    <div className="login-wrap classic-login">
      <form className="login-card" onSubmit={onSubmit}>
        <h1>Вход</h1>
        <div className="sub">Платформа обучения</div>
        <ErrorAlert message={error} />
        <div className="field">
          <label htmlFor="email">Email</label>
          <input id="email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="username" required autoFocus />
        </div>
        <div className="field">
          <label htmlFor="password">Пароль</label>
          <input id="password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
        </div>
        <button type="submit" disabled={busy}>{busy ? "Вход…" : "Войти"}</button>
      </form>
      <button className="design-switch-login" type="button" onClick={toggleDesign} aria-pressed="false">Попробовать новый дизайн ↗</button>
    </div>
  );

  return (
    <main className="login-wrap">
      <section className="login-story" aria-label="О платформе">
        <div className="login-brand">
          <span className="login-brand-mark" aria-hidden="true">
            <BrandMark />
          </span>
          <span>Платформа обучения</span>
        </div>

        <div className="login-story-body">
          <h2>Каждый шаг<br />подготовки —<br />на виду.</h2>
          <p>Курсы по информатике и программированию, задания и результаты собраны в одном месте.</p>
        </div>

        <div className="login-route" aria-hidden="true">
          <div className="login-route-step"><span className="login-route-dot" />Материалы курса</div>
          <div className="login-route-step"><span className="login-route-dot" />Домашние задания</div>
          <div className="login-route-step"><span className="login-route-dot" />Результаты</div>
        </div>
      </section>

      <section className="login-panel" aria-labelledby="login-title">
        <div className="login-panel-inner">
          <div className="login-heading">
            <h1 id="login-title">Вход в платформу</h1>
            <p>Введите почту и пароль, чтобы продолжить.</p>
          </div>

          <form className="login-card" onSubmit={onSubmit}>
            <ErrorAlert message={error} />
            <div className="field">
              <label htmlFor="email">Электронная почта</label>
              <input
                id="email"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                autoComplete="username"
                placeholder="name@example.com"
                required
                autoFocus
              />
            </div>
            <div className="field">
              <label htmlFor="password">Пароль</label>
              <div className="login-password">
                <input
                  id="password"
                  type={showPassword ? "text" : "password"}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="current-password"
                  required
                />
                <button
                  className="login-password-toggle"
                  type="button"
                  onClick={() => setShowPassword((visible) => !visible)}
                  aria-label={showPassword ? "Скрыть пароль" : "Показать пароль"}
                  aria-pressed={showPassword}
                >
                  {showPassword ? "Скрыть" : "Показать"}
                </button>
              </div>
            </div>
            <button className="login-submit" type="submit" disabled={busy}>
              {busy ? "Входим…" : "Войти"}
            </button>
          </form>

          <p className="login-help">Нет доступа? Учётную запись создаёт администратор платформы.</p>
          <button className="design-switch-login" type="button" onClick={toggleDesign} aria-pressed="true">Вернуть прежний дизайн</button>
        </div>
      </section>
    </main>
  );
}
