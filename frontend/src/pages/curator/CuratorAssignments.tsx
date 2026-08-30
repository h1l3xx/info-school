import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment, Submission } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import { isOverdue } from "../../utils/date";

export default function CuratorAssignments() {
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [expanded, setExpanded] = useState<number | null>(null);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [hideGraded, setHideGraded] = useState(false);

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

  const filteredAssignments = hideGraded
    ? assignments.filter((a) => a.status !== "GRADED" && a.status !== "RETURNED")
    : assignments;

  return (
    <>
      <div className="toolbar">
        <h1 style={{ margin: 0 }}>Проверка заданий</h1>
        <label style={{ display: "flex", alignItems: "center", gap: 8, cursor: "pointer" }}>
          <input
            type="checkbox"
            checked={hideGraded}
            onChange={(e) => setHideGraded(e.target.checked)}
          />
          <span>Скрыть проверенные</span>
        </label>
      </div>
      <ErrorAlert message={error} />
      <div className="card" style={{ padding: 0 }}>
        {filteredAssignments.length === 0 ? (
          <Empty text={hideGraded ? "Все задания проверены" : "Назначенных заданий нет"} />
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
                        {a.homeworkTitle}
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
