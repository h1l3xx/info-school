import { FormEvent, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Course } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";
import PageIntro from "../../components/PageIntro";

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
      <PageIntro eyebrow="Администрирование / обучение" title="Курсы" description="Создавайте учебные направления и управляйте материалами и заданиями." />
      <ErrorAlert message={error} />

      <details className="card admin-action-card admin-course-form">
        <summary>Создать курс <span aria-hidden="true">＋</span></summary>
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
      </details>

      <h2 className="section-heading">Список курсов <span className="section-count">{courses.length}</span></h2>
      {courses.length === 0 ? (
        <div className="card"><Empty text="Курсов пока нет" /></div>
      ) : (
        <div className="admin-course-grid">
          {courses.map((c) => (
            <div className="card admin-course-card" key={c.id}>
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
          ))}
        </div>
      )}
    </>
  );
}
