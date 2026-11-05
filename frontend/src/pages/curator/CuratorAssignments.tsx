import { FormEvent, useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment, Submission } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import { filterAssignments } from "../../utils/assignmentFilters";
import PageIntro from "../../components/PageIntro";
import SearchSelect from "../../components/SearchSelect";

export default function CuratorAssignments() {
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [expanded, setExpanded] = useState<number | null>(null);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [hideGraded, setHideGraded] = useState(false);
  const [homeworkFilter, setHomeworkFilter] = useState("");
  const [studentFilter, setStudentFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [deadlineEditing, setDeadlineEditing] = useState<Assignment | null>(null);
  const [deadlineValue, setDeadlineValue] = useState("");
  const [deadlineBusy, setDeadlineBusy] = useState(false);

  const loadAssignments = useCallback(() => api<Assignment[]>("/api/curator/assignments").then(setAssignments), []);

  useEffect(() => {
    loadAssignments().catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [loadAssignments]);

  function editDeadline(assignment: Assignment) {
    setDeadlineEditing(assignment);
    setDeadlineValue((assignment.dueDateOverride ?? assignment.dueDate ?? "").slice(0, 16));
    setError(null);
  }

  async function updateDeadline(dueDate: string | null) {
    if (!deadlineEditing) return;
    setDeadlineBusy(true);
    setError(null);
    try {
      await api(`/api/curator/assignments/${deadlineEditing.id}/deadline`, {
        method: "PUT",
        body: { dueDate },
      });
      await loadAssignments();
      setDeadlineEditing(null);
      setDeadlineValue("");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Не удалось изменить срок");
    } finally {
      setDeadlineBusy(false);
    }
  }

  function submitDeadline(event: FormEvent) {
    event.preventDefault();
    if (!deadlineValue) {
      setError("Укажите новый срок или верните общий срок задания");
      return;
    }
    void updateDeadline(deadlineValue);
  }

  async function toggle(assignmentId: number) {
    setError(null);
    if (expanded === assignmentId) {
      setExpanded(null);
      return;
    }
    try {
      setSubmissions(await api<Submission[]>(`/api/curator/assignments/${assignmentId}/submissions`));
      setExpanded(assignmentId);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  const homeworkOptions = Array.from(
    new Map(assignments.map((assignment) => [assignment.homeworkId, {
      number: assignment.homeworkNumber,
      title: assignment.homeworkTitle,
    }])).entries(),
  ).sort((a, b) => a[1].number - b[1].number || a[0] - b[0]);
  const studentOptions = [
    { value: "", label: "Все ученики" },
    ...Array.from(new Map(assignments.map((assignment) => [assignment.studentId, assignment.studentName])).entries())
      .sort((a, b) => a[1].localeCompare(b[1], "ru") || a[0] - b[0])
      .map(([studentId, studentName]) => ({ value: String(studentId), label: studentName, hint: `ID ${studentId}` })),
  ];
  const filteredAssignments = filterAssignments(assignments, homeworkFilter, statusFilter, hideGraded, studentFilter);

  return (
    <>
      <PageIntro eyebrow="Куратор / рабочая очередь" title="Проверка заданий" description="Отслеживайте решения, сроки сдачи и работы, ожидающие проверки." />
      <div className="curator-queue-summary">
        <div><strong>{assignments.filter(a => a.status === "IN_REVIEW" || a.status === "SUBMITTED" || a.masteryStatus === "SUBMITTED").length}</strong><span>ждут проверки</span></div>
        <div><strong>{assignments.filter(a => a.status === "NOT_SUBMITTED").length}</strong><span>ещё не сданы</span></div>
        <div><strong>{assignments.length}</strong><span>всего назначений</span></div>
      </div>
      <div className="curator-filters">
        <div className="curator-filter-fields">
          <div className="curator-student-filter">
            <label>Ученик</label>
            <SearchSelect options={studentOptions} value={studentFilter} onChange={setStudentFilter} placeholder="Поиск по ФИО" />
          </div>
          <select value={homeworkFilter} onChange={(e) => setHomeworkFilter(e.target.value)} aria-label="Фильтр по ДЗ">
            <option value="">Все ДЗ</option>
            {homeworkOptions.map(([homeworkId, homework]) => (
              <option key={homeworkId} value={homeworkId}>ДЗ №{homework.number} · {homework.title}</option>
            ))}
          </select>
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} aria-label="Фильтр по статусу">
            <option value="">Все статусы</option>
            <option value="NOT_SUBMITTED">Не сдано</option>
            <option value="SUBMITTED">Сдано</option>
            <option value="IN_REVIEW">На проверке</option>
            <option value="GRADED">Оценено</option>
            <option value="RETURNED">На доработке</option>
            <option value="CORRECTED">РНО выполнена</option>
          </select>
          <label className="hide-graded-filter">
            <input type="checkbox" checked={hideGraded} onChange={(e) => setHideGraded(e.target.checked)} />
            <span>Скрыть оценённые</span>
          </label>
        </div>
      </div>
      <ErrorAlert message={error} />
      {deadlineEditing && (
        <div className="card">
          <div className="toolbar">
            <div>
              <h2 style={{ margin: 0 }}>Индивидуальный срок</h2>
              <div className="muted">{deadlineEditing.studentName} · ДЗ №{deadlineEditing.homeworkNumber}</div>
            </div>
            <button className="secondary small" type="button" onClick={() => setDeadlineEditing(null)}>Закрыть</button>
          </div>
          <form onSubmit={submitDeadline}>
            <div className="field">
              <label>Новый срок сдачи</label>
              <input type="datetime-local" value={deadlineValue} onChange={(event) => setDeadlineValue(event.target.value)} />
              <div className="muted">
                Общий срок: {deadlineEditing.baseDueDate ? formatDate(deadlineEditing.baseDueDate) : "не задан"}.
                Новый срок должен быть в будущем.
              </div>
            </div>
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
              <button type="submit" disabled={deadlineBusy}>{deadlineBusy ? "Сохранение…" : "Сохранить срок"}</button>
              {deadlineEditing.dueDateOverride && (
                <button className="secondary" type="button" disabled={deadlineBusy} onClick={() => void updateDeadline(null)}>
                  Вернуть общий срок
                </button>
              )}
            </div>
          </form>
        </div>
      )}
      <div className="card" style={{ padding: 0 }}>
        {filteredAssignments.length === 0 ? (
          <Empty text="По выбранным фильтрам заданий нет" />
        ) : (
          <div className="table-wrapper">
            <table className="responsive-records curator-table">
              <thead>
                <tr><th>Задание</th><th>Ученик</th><th>Срок сдачи</th><th>Статус</th><th>Оценка</th><th></th></tr>
              </thead>
              <tbody>
                {filteredAssignments.map((a) => {
                  const overdue = isOverdue(a.dueDate) && a.status === "NOT_SUBMITTED";
                  return (
                    <tr key={a.id} style={overdue ? { background: "var(--danger-bg)" } : undefined}>
                      <td data-label="Задание">
                        <span className="muted" style={{ marginRight: 6 }}>№{a.homeworkNumber}</span>{a.homeworkTitle}
                        {overdue && (
                          <span className="badge red" style={{ marginLeft: 8 }}>Просрочено</span>
                        )}
                      </td>
                      <td data-label="Ученик">{a.studentName}</td>
                      <td data-label="Срок" className="muted">
                        {a.dueDate ? new Date(a.dueDate).toLocaleDateString("ru-RU") : "—"}
                        {a.dueDateOverride && <div>Индивидуальный</div>}
                      </td>
                      <td data-label="Статус">
                        <StatusBadge status={a.status} />
                        {a.masteryStatus && <div className="muted" style={{ marginTop: 4 }}>
                          {a.masteryStatus === "READY" ? "Контрольные задачи выданы" : a.masteryStatus === "SUBMITTED" ? "Контрольные задачи ждут проверки" : a.masteryStatus === "MASTERED" ? "Тема усвоена" : "Нужна помощь"}
                        </div>}
                      </td>
                      <td data-label="Оценка">{a.grade ?? "—"}</td>
                      <td data-label="Действия">
                        <div style={{ display: "flex", justifyContent: "flex-end", gap: 6, flexWrap: "wrap" }}>
                          <button className="secondary small" onClick={() => editDeadline(a)}>Изменить срок</button>
                          {a.controlSessionId && <Link to={`/curator/controls/${a.controlSessionId}`} className="secondary small">Контроль</Link>}
                          <button
                            className="secondary small"
                            disabled={a.status === "NOT_SUBMITTED"}
                            onClick={() => toggle(a.id)}
                            style={{ minWidth: "85px" }}
                          >
                            {expanded === a.id ? "Скрыть" : "Решения"}
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {expanded !== null && (
        <>
          <h2>Решения</h2>
          <div className="card" style={{ padding: 0 }}>
            {submissions.length === 0 ? (
              <Empty text="Решений нет" />
            ) : (
              <div className="table-wrapper">
                <table>
                  <thead>
                    <tr><th>Отправлено</th><th>Автопроверка</th><th>Статус</th><th>Оценка</th><th></th></tr>
                  </thead>
                  <tbody>
                    {submissions.map((s) => (
                      <tr key={s.id}>
                        <td>{formatDate(s.submittedAt)}</td>
                        <td>{s.autoScore}/{s.autoMaxScore}</td>
                        <td><StatusBadge status={s.status} /></td>
                        <td>{s.grade ?? "—"}</td>
                        <td style={{ textAlign: "right" }}>
                          <Link to={`/curator/submissions/${s.id}`}>
                            <button className="small">{s.status === "SUBMITTED" || s.status === "IN_REVIEW" ? "Проверить" : "Посмотреть"}</button>
                          </Link>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </>
  );
}
