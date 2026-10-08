import { FormEvent, useEffect, useState } from "react";
import { api } from "../../api";
import { Topic } from "../../types";
import { Empty, ErrorAlert, SuccessAlert } from "../../components/ui";
import PageIntro from "../../components/PageIntro";

export default function AdminTopics() {
  const [topics, setTopics] = useState<Topic[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  const [showForm, setShowForm] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [color, setColor] = useState("");

  useEffect(() => {
    load();
  }, []);

  async function load() {
    setLoading(true);
    try {
      const data = await api<Topic[]>("/api/topics");
      setTopics(data);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки");
    } finally {
      setLoading(false);
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    try {
      if (editingId) {
        await api(`/api/admin/topics/${editingId}`, {
          method: "PUT",
          body: { name, description, color: color || null },
        });
        setSuccess("Тема обновлена");
      } else {
        await api("/api/admin/topics", {
          method: "POST",
          body: { name, description, color: color || null },
        });
        setSuccess("Тема создана");
      }
      resetForm();
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function deleteTopic(id: number) {
    if (!confirm("Удалить эту тему? Привязка к существующим ДЗ останется.")) return;
    setError(null);
    setSuccess(null);
    try {
      await api(`/api/admin/topics/${id}`, { method: "DELETE" });
      setSuccess("Тема удалена");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка удаления");
    }
  }

  function startEdit(topic: Topic) {
    setEditingId(topic.id);
    setName(topic.name);
    setDescription(topic.description);
    setColor(topic.color || "");
    setShowForm(true);
  }

  function resetForm() {
    setEditingId(null);
    setName("");
    setDescription("");
    setColor("");
    setShowForm(false);
  }

  if (loading) return <div>Загрузка...</div>;

  return (
    <>
      <PageIntro eyebrow="Администрирование / содержание" title="Темы заданий" description="Разделы помогают отслеживать прогресс по информатике и программированию." action={<button onClick={() => setShowForm(!showForm)}>{showForm ? "Отменить" : "+ Новая тема"}</button>} />

      {error && <ErrorAlert message={error} />}
      {success && <SuccessAlert message={success} />}

      {showForm && (
        <div className="card">
          <h2>{editingId ? "Редактировать тему" : "Создать тему"}</h2>
          <form onSubmit={submit}>
            <div className="field">
              <label>Название темы *</label>
              <input
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Например: Массивы в Python"
                required
              />
            </div>
            <div className="field">
              <label>Описание</label>
              <textarea
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Краткое описание темы..."
                rows={3}
              />
            </div>
            <div className="field">
              <label>Цвет (HEX)</label>
              <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
                <input
                  type="color"
                  value={color || "#0B497C"}
                  onChange={(e) => setColor(e.target.value)}
                  style={{ width: 60, height: 40 }}
                />
                <input
                  type="text"
                  value={color}
                  onChange={(e) => setColor(e.target.value)}
                  placeholder="#0B497C"
                  pattern="^#[0-9A-Fa-f]{6}$"
                  maxLength={7}
                />
              </div>
            </div>
            <div style={{ display: "flex", gap: 12 }}>
              <button type="submit">{editingId ? "Сохранить" : "Создать"}</button>
              {editingId && (
                <button type="button" className="secondary" onClick={resetForm}>
                  Отменить
                </button>
              )}
            </div>
          </form>
        </div>
      )}

      <div className="card" style={{ padding: 0 }}>
        {topics.length === 0 ? (
          <Empty text="Тем пока нет. Создайте первую тему для классификации домашних заданий." />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr>
                  <th>Тема</th>
                  <th>Описание</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {topics.map((t) => (
                  <tr key={t.id}>
                    <td>
                      <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                        {t.color && (
                          <span
                            style={{
                              display: "inline-block",
                              width: 16,
                              height: 16,
                              borderRadius: 4,
                              backgroundColor: t.color,
                              flexShrink: 0,
                            }}
                          />
                        )}
                        <strong>{t.name}</strong>
                      </div>
                    </td>
                    <td className="muted">{t.description || "—"}</td>
                    <td style={{ textAlign: "right", whiteSpace: "nowrap" }}>
                      <button
                        className="secondary small"
                        onClick={() => startEdit(t)}
                        style={{ marginRight: 8 }}
                      >
                        Изменить
                      </button>
                      <button
                        className="secondary small"
                        onClick={() => deleteTopic(t.id)}
                      >
                        Удалить
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  );
}
