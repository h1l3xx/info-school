import { FormEvent, useState } from "react";
import { api } from "../api";
import { ErrorAlert } from "../components/ui";
import PageIntro from "../components/PageIntro";

export default function ChangePassword() {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState(false);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(false);

    if (newPassword.length < 8) {
      setError("Новый пароль должен быть не менее 8 символов");
      return;
    }

    if (newPassword !== confirmPassword) {
      setError("Новый пароль и подтверждение не совпадают");
      return;
    }

    if (currentPassword === newPassword) {
      setError("Новый пароль должен отличаться от текущего");
      return;
    }

    setBusy(true);
    try {
      await api("/api/change-password", {
        method: "POST",
        body: {
          currentPassword,
          newPassword,
        },
      });
      setSuccess(true);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка смены пароля");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <PageIntro eyebrow="Профиль / безопасность" title="Смена пароля" description="Обновите пароль для доступа к учебной платформе." />
      <ErrorAlert message={error} />
      {success && (
        <div className="alert success">
          Пароль успешно изменён
        </div>
      )}

      <div className="card" style={{ maxWidth: 500 }}>
        <form onSubmit={handleSubmit}>
          <div className="field">
            <label>Текущий пароль</label>
            <input
              type="password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              required
            />
          </div>
          <div className="field">
            <label>Новый пароль (минимум 8 символов)</label>
            <input
              type="password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              minLength={8}
              required
            />
          </div>
          <div className="field">
            <label>Подтвердите новый пароль</label>
            <input
              type="password"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              minLength={8}
              required
            />
          </div>
          <button type="submit" disabled={busy} style={{ minWidth: "155px" }}>
            {busy ? "Сохранение…" : "Изменить пароль"}
          </button>
        </form>
      </div>
    </>
  );
}
