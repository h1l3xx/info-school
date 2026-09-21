import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment, Submission } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import { filterAssignments } from "../../utils/assignmentFilters";

export default function CuratorAssignments() {
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [expanded, setExpanded] = useState<number | null>(null);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [hideGraded, setHideGraded] = useState(false);
  const [homeworkFilter, setHomeworkFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");

  useEffect(() => {
    api<Assignment[]>("/api/curator/assignments")
      .then(setAssignments)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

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
  const filteredAssignments = filterAssignments(assignments, homeworkFilter, statusFilter, hideGraded);

  return (
    <>
      <div className="toolbar">
        <h1 style={{ margin: 0 }}>Проверка заданий</h1>
        <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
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
          </select>
          <label style={{ display: "flex", alignItems: "center", gap: 8, cursor: "pointer" }}>
            <input type="checkbox" checked={hideGraded} onChange={(e) => setHideGraded(e.target.checked)} />
            <span>Скрыть оценённые</span>
          </label>
        </div>
      </div>
      <ErrorAlert message={error} />
      <div className="card" style={{ padding: 0 }}>
        {filteredAssignments.length === 0 ? (
          <Empty text="По выбранным фильтрам заданий нет" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Задание</th><th>Ученик</th><th>Срок сдачи</th><th>Статус</th><th>Оценка</th><th></th></tr>
              </thead>
              <tbody>
                {filteredAssignments.map((a) => {
                  const overdue = isOverdue(a.dueDate) && a.status === "NOT_SUBMITTED";
                  return (
                    <tr key={a.id} style={overdue ? { background: "var(--danger-bg)" } : undefined}>
                      <td>
                        <span className="muted" style={{ marginRight: 6 }}>№{a.homeworkNumber}</span>{a.homeworkTitle}
                        {overdue && (
                          <span className="badge red" style={{ marginLeft: 8 }}>Просрочено</span>
                        )}
                      </td>
                      <td>{a.studentName}</td>
                      <td className="muted">
                        {a.dueDate ? new Date(a.dueDate).toLocaleDateString("ru-RU") : "—"}
                      </td>
                      <td><StatusBadge status={a.status} /></td>
                      <td>{a.grade ?? "—"}</td>
                      <td style={{ textAlign: "right" }}>
                        <button
                          className="secondary small"
                          disabled={a.status === "NOT_SUBMITTED"}
                          onClick={() => toggle(a.id)}
                          style={{ minWidth: "85px" }}
                        >
                          {expanded === a.id ? "Скрыть" : "Решения"}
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
                            <button className="small">Проверить</button>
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
