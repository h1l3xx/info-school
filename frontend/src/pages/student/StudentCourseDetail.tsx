import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import { Course, FileLink, Lecture } from "../../types";
import { Empty, ErrorAlert, formatSize } from "../../components/ui";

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
      <div className="muted"><Link to="/student/courses">← Мои курсы</Link></div>
      <h1>{course.title}</h1>
      <p className="muted">{course.description}</p>
      <ErrorAlert message={error} />

      <h2>Лекции</h2>
      <div className="card" style={{ padding: 0 }}>
        {lectures.length === 0 ? (
          <Empty text="Лекций пока нет" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Название</th><th>Тип</th><th>Размер</th><th></th></tr>
              </thead>
              <tbody>
                {lectures.map((l) => (
                  <tr key={l.id}>
                    <td>{l.title}</td>
                    <td className="muted">{l.contentType.startsWith("video/") ? "Видео" : l.contentType === "application/pdf" ? "PDF" : l.contentType}</td>
                    <td>{formatSize(l.sizeBytes)}</td>
                    <td style={{ textAlign: "right" }}>
                      <button className="small" onClick={() => openLecture(l.id)}>Открыть</button>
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
