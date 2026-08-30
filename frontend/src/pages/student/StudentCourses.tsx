import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Course } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";

export default function StudentCourses() {
  const [courses, setCourses] = useState<Course[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<Course[]>("/api/student/courses")
      .then(setCourses)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  return (
    <>
      <h1>Мои курсы</h1>
      <ErrorAlert message={error} />
      {courses.length === 0 ? (
        <div className="card"><Empty text="Вы пока не записаны ни на один курс" /></div>
      ) : (
        courses.map((c) => (
          <div className="card" key={c.id}>
            <h2 style={{ margin: "0 0 6px" }}>
              <Link to={`/student/courses/${c.id}`}>{c.title}</Link>
            </h2>
            <div className="muted">{c.description || "Без описания"}</div>
          </div>
        ))
      )}
    </>
  );
}
