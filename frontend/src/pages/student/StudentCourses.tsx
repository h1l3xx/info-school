import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Course } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";
import BrandMark from "../../components/BrandMark";

export default function StudentCourses() {
  const [courses, setCourses] = useState<Course[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api<Course[]>("/api/student/courses")
      .then(setCourses)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"))
      .finally(() => setLoading(false));
  }, []);

  return (
    <>
      <header className="course-page-head">
        <div>
          <h1>Мои курсы</h1>
          <p>Материалы для подготовки к экзамену по информатике и программированию.</p>
        </div>
        <Link className="course-page-action" to="/student/assignments">Домашние задания <span aria-hidden="true">↗</span></Link>
      </header>
      <ErrorAlert message={error} />
      {loading ? (
        <div className="muted" role="status">Загрузка курсов…</div>
      ) : error ? null : courses.length === 0 ? (
        <div className="card"><Empty text="Вы пока не записаны ни на один курс" /></div>
      ) : (
        <div className="course-grid">
          {courses.map((c) => (
            <Link className="course-tile" to={`/student/courses/${c.id}`} key={c.id}>
              <span className="course-tile-icon"><BrandMark /></span>
              <span className="course-tile-body">
                <strong>{c.title}</strong>
                <span>{c.description || "Откройте курс, чтобы посмотреть материалы."}</span>
              </span>
              <span className="course-tile-open">Открыть курс <span aria-hidden="true">↗</span></span>
            </Link>
          ))}
        </div>
      )}
    </>
  );
}
