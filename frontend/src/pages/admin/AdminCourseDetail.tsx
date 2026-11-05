import { FormEvent, useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { Link, useParams } from "react-router-dom";
import { api, apiUpload } from "../../api";
import { Course, Homework, Lecture, User } from "../../types";
import { Empty, ErrorAlert, SuccessAlert, formatSize } from "../../components/ui";
import FilePicker, { ProgressBar } from "../../components/FilePicker";
import SearchSelect from "../../components/SearchSelect";
import { isOverdue } from "../../utils/date";
import PageIntro from "../../components/PageIntro";

export default function AdminCourseDetail() {
  const { id } = useParams();
  const [course, setCourse] = useState<Course | null>(null);
  const [lectures, setLectures] = useState<Lecture[]>([]);
  const [homeworks, setHomeworks] = useState<Homework[]>([]);
  const [students, setStudents] = useState<User[]>([]);
  const [enrolledStudents, setEnrolledStudents] = useState<User[]>([]);
  const [curators, setCurators] = useState<User[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [lectureTitle, setLectureTitle] = useState("");
  const [lectureFile, setLectureFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadPercent, setUploadPercent] = useState(0);

  const [enrollStudent, setEnrollStudent] = useState("");

  const [assignHomework, setAssignHomework] = useState("");
  const [assignStudent, setAssignStudent] = useState("");
  const [assignCurator, setAssignCurator] = useState("");
  const [studentCurators, setStudentCurators] = useState<User[]>([]);

  const [bulkAssignHomework, setBulkAssignHomework] = useState("");
  const [showBulkModal, setShowBulkModal] = useState(false);
  const [studentsWithoutCurators, setStudentsWithoutCurators] = useState<{ student: User; selectedCurator: string }[]>([]);
  const [bulkAssigning, setBulkAssigning] = useState(false);

  async function load() {
    try {
      const [c, l, h, s, cu, enrolled] = await Promise.all([
        api<Course>(`/api/courses/${id}`),
        api<Lecture[]>(`/api/admin/courses/${id}/lectures`),
        api<Homework[]>(`/api/courses/${id}/homeworks`),
        api<User[]>("/api/admin/users?role=STUDENT"),
        api<User[]>("/api/admin/users?role=CURATOR"),
        api<User[]>(`/api/admin/courses/${id}/students`),
      ]);
      setCourse(c);
      setLectures(l);
      setHomeworks(h);
      setStudents(s);
      setCurators(cu);
      setEnrolledStudents(enrolled);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки");
    }
  }

  useEffect(() => {
    load();
  }, [id]);

  useEffect(() => {
    async function loadStudentCurators() {
      if (!assignStudent) {
        setStudentCurators([]);
        setAssignCurator("");
        return;
      }
      try {
        const details = await api<{ student: User; curators: User[] }>(`/api/admin/students/${assignStudent}/detail`);
        setStudentCurators(details.curators);
        if (details.curators.length > 0) {
          // Автоматически выбираем первого куратора
          setAssignCurator(String(details.curators[0].id));
        } else {
          setAssignCurator("");
        }
      } catch (e) {
        console.error("Ошибка загрузки кураторов студента:", e);
        setStudentCurators([]);
      }
    }
    loadStudentCurators();
  }, [assignStudent]);

  useEffect(() => {
    if (showBulkModal) {
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = '';
    }
    return () => {
      document.body.style.overflow = '';
    };
  }, [showBulkModal]);

  async function uploadLecture(e: FormEvent) {
    e.preventDefault();
    if (!lectureFile) return;
    setError(null);
    setSuccess(null);
    setUploading(true);
    try {
      const form = new FormData();
      form.append("title", lectureTitle || lectureFile.name);
      form.append("file", lectureFile);
      await apiUpload(`/api/admin/courses/${id}/lectures`, form);
      setSuccess("Лекция загружена");
      setLectureTitle("");
      setLectureFile(null);
      (e.target as HTMLFormElement).reset();
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка загрузки");
    } finally {
      setUploading(false);
    }
  }

  async function deleteLecture(lectureId: number) {
    if (!confirm("Удалить лекцию?")) return;
    try {
      await api(`/api/admin/lectures/${lectureId}`, { method: "DELETE" });
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function enroll(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    try {
      await api(`/api/admin/courses/${id}/enrollments`, {
        method: "POST",
        body: { studentId: Number(enrollStudent) },
      });
      setSuccess("Ученик записан на курс");
      setEnrollStudent("");
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function unenroll(student: User) {
    if (!window.confirm(`Удалить ${student.fullName} с курса? Доступ к курсу и текущим ДЗ закроется; оценки и история сохранятся.`)) return;
    setError(null);
    setSuccess(null);
    try {
      await api(`/api/admin/courses/${id}/enrollments/${student.id}`, { method: "DELETE" });
      setSuccess("Ученик удалён с курса, история работ сохранена");
      await load();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось удалить ученика с курса");
    }
  }

  async function assign(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    try {
      await api("/api/admin/homeworks/assign", {
        method: "POST",
        body: {
          homeworkId: Number(assignHomework),
          studentId: Number(assignStudent),
          curatorId: Number(assignCurator),
        },
      });
      setSuccess("Задание назначено");
      setAssignHomework("");
      setAssignStudent("");
      setAssignCurator("");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function deleteHomework(homeworkId: number) {
    if (!confirm("Удалить это домашнее задание? Будут удалены все назначения и решения.")) return;
    setError(null);
    setSuccess(null);
    try {
      await api(`/api/admin/homeworks/${homeworkId}`, { method: "DELETE" });
      setSuccess("Домашнее задание удалено");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка удаления");
    }
  }

  async function startBulkAssign(e: FormEvent) {
    e.preventDefault();
    if (!bulkAssignHomework) return;
    
    setError(null);
    setSuccess(null);
    setBulkAssigning(true);
    
    try {
      // Получаем студентов курса
      const enrolledStudents = await api<User[]>(`/api/admin/courses/${id}/students`);
      
      // Получаем кураторов для каждого студента
      const studentsWithCuratorsData = await Promise.all(
        enrolledStudents.map(async (student) => {
          try {
            const details = await api<{ student: User; curators: User[] }>(`/api/admin/students/${student.id}/detail`);
            return { student, curators: details.curators };
          } catch {
            return { student, curators: [] };
          }
        })
      );
      
      // Разделяем на тех, у кого есть куратор и у кого нет
      const withoutCurators = studentsWithCuratorsData.filter(s => s.curators.length === 0);
      const withCurators = studentsWithCuratorsData.filter(s => s.curators.length > 0);
      
      if (withoutCurators.length > 0) {
        // Показываем модальное окно для выбора кураторов
        setStudentsWithoutCurators(withoutCurators.map(s => ({ student: s.student, selectedCurator: "" })));
        setShowBulkModal(true);
      } else {
        // Все студенты имеют кураторов, назначаем сразу
        await performBulkAssign(studentsWithCuratorsData.map(s => ({
          studentId: s.student.id,
          curatorId: s.curators[0].id,
        })));
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    } finally {
      setBulkAssigning(false);
    }
  }

  async function performBulkAssign(assignments: { studentId: number; curatorId: number }[]) {
    try {
      await api("/api/admin/homeworks/bulk-assign", {
        method: "POST",
        body: {
          homeworkId: Number(bulkAssignHomework),
          assignments,
        },
      });
      setSuccess(`Задание назначено ${assignments.length} ученик${assignments.length === 1 ? 'у' : 'ам'}`);
      setBulkAssignHomework("");
      setShowBulkModal(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка массового назначения");
    }
  }

  async function submitBulkAssign() {
    // Проверяем что для всех студентов выбраны кураторы
    const incomplete = studentsWithoutCurators.find(s => !s.selectedCurator);
    if (incomplete) {
      setError("Выберите куратора для всех студентов");
      return;
    }
    
    setError(null);
    setBulkAssigning(true);
    
    try {
      // Получаем студентов с кураторами
      const enrolledStudents = await api<User[]>(`/api/admin/courses/${id}/students`);
      const studentsWithCuratorsData = await Promise.all(
        enrolledStudents.map(async (student) => {
          try {
            const details = await api<{ student: User; curators: User[] }>(`/api/admin/students/${student.id}/detail`);
            return { student, curators: details.curators };
          } catch {
            return { student, curators: [] };
          }
        })
      );
      
      const withCurators = studentsWithCuratorsData.filter(s => s.curators.length > 0);
      
      // Формируем список всех назначений
      const assignments = [
        ...withCurators.map(s => ({
          studentId: s.student.id,
          curatorId: s.curators[0].id,
        })),
        ...studentsWithoutCurators.map(s => ({
          studentId: s.student.id,
          curatorId: Number(s.selectedCurator),
        })),
      ];
      
      await performBulkAssign(assignments);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    } finally {
      setBulkAssigning(false);
    }
  }

  if (!course) return <div className="muted">Загрузка…</div>;

  return (
    <>
      <div className="back-link"><Link to="/admin/courses">← Все курсы</Link></div>
      <PageIntro eyebrow="Администрирование / курс" title={course.title} description={course.description || "Материалы, задания и назначения курса."} />
      <nav className="page-sections" aria-label="Разделы курса">
        <a href="#lectures">Лекции <span>{lectures.length}</span></a>
        <a href="#enrollment">Запись учеников</a>
        <a href="#homeworks">Домашние задания <span>{homeworks.length}</span></a>
        <a href="#assignments">Назначение</a>
      </nav>
      <ErrorAlert message={error} />
      <SuccessAlert message={success} />

      <h2 id="lectures">Лекции</h2>
      <div className="card">
        <form onSubmit={uploadLecture}>
          <div className="row">
            <div className="field">
              <label>Название</label>
              <input value={lectureTitle} onChange={(e) => setLectureTitle(e.target.value)} placeholder="Как в файле" />
            </div>
            <div className="field">
              <label>Файл (видео, PDF, до 2 ГБ)</label>
              <input type="file" onChange={(e) => setLectureFile(e.target.files?.[0] ?? null)} required />
            </div>
          </div>
          <button type="submit" disabled={uploading} style={{ minWidth: "165px" }}>{uploading ? "Загрузка…" : "Загрузить лекцию"}</button>
        </form>
      </div>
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
                    <td className="muted">{l.contentType}</td>
                    <td>{formatSize(l.sizeBytes)}</td>
                    <td style={{ textAlign: "right" }}>
                      <button className="danger small" onClick={() => deleteLecture(l.id)}>Удалить</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <h2 id="enrollment">Запись учеников</h2>
      <div className="card">
        <form onSubmit={enroll} className="row" style={{ alignItems: "flex-end" }}>
          <div className="field" style={{ marginBottom: 0 }}>
            <label>Ученик</label>
            <SearchSelect
              options={students.map((s) => ({ value: String(s.id), label: s.fullName, hint: s.email }))}
              value={enrollStudent}
              onChange={setEnrollStudent}
              placeholder="Начните вводить имя или email…"
              required
            />
          </div>
          <div style={{ flex: "0 0 auto" }}>
            <button type="submit">Записать на курс</button>
          </div>
        </form>
        <h3>Ученики на курсе</h3>
        {enrolledStudents.length === 0 ? <Empty text="Пока никто не записан" /> : (
          <div className="table-wrapper">
            <table>
              <thead><tr><th>Ученик</th><th>Email</th><th></th></tr></thead>
              <tbody>{enrolledStudents.map((student) => (
                <tr key={student.id}>
                  <td>{student.fullName}</td>
                  <td>{student.email}</td>
                  <td style={{ textAlign: "right" }}><button type="button" className="danger small" onClick={() => { void unenroll(student); }}>Удалить с курса</button></td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </div>

      <div className="toolbar">
        <h2 id="homeworks" style={{ margin: 0 }}>Домашние задания</h2>
        <Link to={`/admin/courses/${id}/homeworks/new`}>
          <button>+ Новое задание</button>
        </Link>
      </div>
      <div className="card" style={{ padding: 0 }}>
        {homeworks.length === 0 ? (
          <Empty text="Заданий пока нет" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Название</th><th>Вопросов</th><th>Срок</th><th></th></tr>
              </thead>
              <tbody>
                {homeworks.map((h) => {
                  const overdue = isOverdue(h.dueDate);
                  return (
                    <tr key={h.id}>
                      <td>
                        <span className="muted" style={{ marginRight: 6 }}>№{h.number}</span>{h.title}
                        {overdue && (
                          <span className="badge red" style={{ marginLeft: 8 }}>Просрочено</span>
                        )}
                      </td>
                      <td>{h.questionCount}</td>
                      <td className="muted">{h.dueDate ? new Date(h.dueDate).toLocaleDateString("ru-RU") : "—"}</td>
                      <td style={{ textAlign: "right" }}>
                        <Link to={`/admin/courses/${id}/homeworks/${h.id}/edit`}>
                          <button className="secondary small" style={{ marginRight: 8 }}>Редактировать</button>
                        </Link>
                        <button
                          className="secondary small"
                          onClick={() => deleteHomework(h.id)}
                        >
                          Удалить
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <h2 id="assignments">Назначить задание</h2>
      <div className="card">
        <form onSubmit={assign}>
          <div className="row">
            <div className="field">
              <label>Задание</label>
              <SearchSelect
                options={homeworks.map((h) => ({
                  value: String(h.id),
                  label: h.title,
                  hint: `${h.questionCount} вопр.${h.dueDate ? ` · до ${new Date(h.dueDate).toLocaleDateString("ru-RU")}` : ""}`,
                }))}
                value={assignHomework}
                onChange={setAssignHomework}
                placeholder="Начните вводить название…"
                required
              />
            </div>
            <div className="field">
              <label>Ученик</label>
              <SearchSelect
                options={students.map((s) => ({ value: String(s.id), label: s.fullName, hint: s.email }))}
                value={assignStudent}
                onChange={setAssignStudent}
                placeholder="Начните вводить имя или email…"
                required
              />
            </div>
            <div className="field">
              <label>Куратор (проверяющий)</label>
              {studentCurators.length > 0 ? (
                <>
                  <input
                    type="text"
                    value={`${studentCurators[0].fullName} (${studentCurators[0].email})`}
                    disabled
                    style={{ backgroundColor: "var(--surface)", cursor: "not-allowed" }}
                  />
                  <div className="muted" style={{ marginTop: 4, fontSize: "0.875rem" }}>
                    Куратор назначен автоматически
                  </div>
                </>
              ) : (
                <SearchSelect
                  options={curators.map((c) => ({ value: String(c.id), label: c.fullName, hint: c.email }))}
                  value={assignCurator}
                  onChange={setAssignCurator}
                  placeholder="Начните вводить имя или email…"
                  required
                />
              )}
            </div>
          </div>
          <button type="submit">Назначить</button>
        </form>
      </div>

      <h2>Назначить всем ученикам на курсе</h2>
      <div className="card">
        <form onSubmit={startBulkAssign}>
          <div className="field">
            <label>Задание</label>
            <SearchSelect
              options={homeworks.map((h) => ({
                value: String(h.id),
                label: h.title,
                hint: `${h.questionCount} вопр.${h.dueDate ? ` · до ${new Date(h.dueDate).toLocaleDateString("ru-RU")}` : ""}`,
              }))}
              value={bulkAssignHomework}
              onChange={setBulkAssignHomework}
              placeholder="Начните вводить название…"
              required
            />
          </div>
          <button type="submit" disabled={bulkAssigning}>
            {bulkAssigning ? "Назначение…" : "Назначить всем на курсе"}
          </button>
        </form>
      </div>

      {showBulkModal && createPortal(
        <div className="modal-overlay" onClick={() => setShowBulkModal(false)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <button 
              className="modal-close" 
              onClick={() => setShowBulkModal(false)}
              aria-label="Закрыть"
            >
              ×
            </button>
            <h2>Выберите кураторов</h2>
            <p className="muted">У следующих студентов нет назначенного куратора. Выберите куратора для каждого:</p>
            <div style={{ marginBottom: 16 }}>
              {studentsWithoutCurators.map((item, idx) => (
                <div key={item.student.id} style={{ marginBottom: 16, padding: 16, border: "1px solid var(--border)", borderRadius: 8 }}>
                  <div style={{ marginBottom: 8, fontWeight: 500 }}>{item.student.fullName}</div>
                  <div className="muted" style={{ marginBottom: 8, fontSize: "0.875rem" }}>{item.student.email}</div>
                  <SearchSelect
                    options={curators.map((c) => ({ value: String(c.id), label: c.fullName, hint: c.email }))}
                    value={item.selectedCurator}
                    onChange={(value) => {
                      const updated = [...studentsWithoutCurators];
                      updated[idx].selectedCurator = value;
                      setStudentsWithoutCurators(updated);
                    }}
                    placeholder="Выберите куратора…"
                  />
                </div>
              ))}
            </div>
            <div style={{ display: "flex", gap: 12, justifyContent: "flex-end" }}>
              <button className="secondary" onClick={() => setShowBulkModal(false)}>Отмена</button>
              <button onClick={submitBulkAssign} disabled={bulkAssigning}>
                {bulkAssigning ? "Назначение…" : "Назначить"}
              </button>
            </div>
          </div>
        </div>,
        document.body
      )}
    </>
  );
}
