import { FormEvent, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Course } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";

export default function AdminCourses() {
  const [courses, setCourses] = useState<Course[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");

  async function load() {
    try {
      setCourses(await api<Course[]>("/api/courses"));
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function createCourse(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await api("/api/admin/courses", { method: "POST", body: { title, description } });
      setTitle("");
      setDescription("");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function removeCourse(id: number) {
    if (!confirm("Удалить курс вместе с лекциями?")) return;
    setError(null);
    try {
      await api(`/api/admin/courses/${id}`, { method: "DELETE" });
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  return (
    <>
      <h1>Курсы</h1>
      <ErrorAlert message={error} />

      <div className="card">
        <h2 style={{ marginTop: 0 }}>Новый курс</h2>
        <form onSubmit={createCourse}>
          <div className="field">
            <label>Название</label>
            <input value={title} onChange={(e) => setTitle(e.target.value)} required />
          </div>
          <div className="field">
            <label>Описание</label>
            <textarea rows={3} value={description} onChange={(e) => setDescription(e.target.value)} />
          </div>
          <button type="submit">Создать курс</button>
        </form>
      </div>

      {courses.length === 0 ? (
        <div className="card"><Empty text="Курсов пока нет" /></div>
      ) : (
        courses.map((c) => (
          <div className="card" key={c.id}>
            <div className="toolbar" style={{ marginBottom: 6 }}>
              <h2 style={{ margin: 0 }}>
                <Link to={`/admin/courses/${c.id}`}>{c.title}</Link>
              </h2>
              <div>
                <button className="danger small" onClick={() => removeCourse(c.id)}>Удалить</button>
              </div>
            </div>
            <div className="muted">{c.description || "Без описания"}</div>
          </div>
        ))
      )}
    </>
  );
}
