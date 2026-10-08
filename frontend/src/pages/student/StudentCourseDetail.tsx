import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import { Course, FileLink, Lecture } from "../../types";
import { Empty, ErrorAlert, formatSize } from "../../components/ui";
import PageIntro from "../../components/PageIntro";

export default function StudentCourseDetail() {
  const { id } = useParams();
  const [course, setCourse] = useState<Course | null>(null);
  const [lectures, setLectures] = useState<Lecture[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([
      api<Course>(`/api/courses/${id}`),
      api<Lecture[]>(`/api/student/courses/${id}/lectures`),
    ])
      .then(([c, l]) => {
        setCourse(c);
        setLectures(l);
      })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  /** Backend выдаёт временную ссылку, файл открывается напрямую из хранилища. */
  async function openLecture(lectureId: number) {
    setError(null);
    try {
      const link = await api<FileLink>(`/api/student/lectures/${lectureId}/file`);
      window.open(link.url, "_blank");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  if (error && !course) return <><h1>Курс</h1><ErrorAlert message={error} /></>;
  if (!course) return <div className="muted">Загрузка…</div>;

  return (
    <>
      <div className="back-link"><Link to="/student/courses">← Мои курсы</Link></div>
      <PageIntro eyebrow="Материалы курса" title={course.title} description={course.description || "Лекции и материалы для подготовки."} />
      <ErrorAlert message={error} />

      <h2 className="section-heading">Лекции и материалы <span className="section-count">{lectures.length}</span></h2>
      <div className="lecture-list">
        {lectures.length === 0 ? (
          <div className="card"><Empty text="Лекций пока нет" /></div>
        ) : (
          lectures.map((l, index) => <article className="lecture-item" key={l.id}>
            <span className="lecture-index">{String(index + 1).padStart(2, "0")}</span>
            <div className="lecture-copy"><h3>{l.title}</h3><p>{l.contentType.startsWith("video/") ? "Видео" : l.contentType === "application/pdf" ? "PDF" : l.contentType} · {formatSize(l.sizeBytes)}</p></div>
            <button className="secondary small" onClick={() => openLecture(l.id)}>Открыть ↗</button>
          </article>)
        )}
      </div>
    </>
  );
}
