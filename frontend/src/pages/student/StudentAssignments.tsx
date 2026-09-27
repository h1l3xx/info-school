import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment } from "../../types";
import { Empty, ErrorAlert, StatusBadge } from "../../components/ui";
import { isOverdue } from "../../utils/date";

export default function StudentAssignments() {
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<Assignment[]>("/api/student/assignments")
      .then(setAssignments)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  return (
    <>
      <h1>Домашние задания</h1>
      <ErrorAlert message={error} />
      <div className="card" style={{ padding: 0 }}>
        {assignments.length === 0 ? (
          <Empty text="Заданий пока нет" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Задание</th><th>Срок сдачи</th><th>Статус</th><th>Оценка</th><th></th></tr>
              </thead>
              <tbody>
                {assignments.map((a) => {
                  const overdue = isOverdue(a.dueDate) && a.status === "NOT_SUBMITTED";
                  return (
                    <tr key={a.id} style={overdue ? { background: "var(--danger-bg)" } : undefined}>
                      <td>
                        <span className="muted" style={{ marginRight: 6 }}>№{a.homeworkNumber}</span>{a.homeworkTitle}
                        {a.correctionAvailable && (
                          <span className="badge yellow" style={{ marginLeft: 8 }}>Доступна работа над ошибками</span>
                        )}
                        {overdue && (
                          <span className="badge red" style={{ marginLeft: 8 }}>Просрочено</span>
                        )}
                      </td>
                      <td className="muted">
                        {a.dueDate ? new Date(a.dueDate).toLocaleDateString("ru-RU") : "—"}
                        {a.dueDateOverride && <div>Индивидуальный срок</div>}
                      </td>
                      <td><StatusBadge status={a.status} /></td>
                      <td>{a.grade ?? "—"}</td>
                      <td style={{ textAlign: "right" }}>
                        <Link to={`/student/assignments/${a.id}/test`}>
                          <button className="small">
                            {a.correctionAvailable ? "Исправить ошибки" : a.status === "NOT_SUBMITTED" ? "Выполнить" : "Открыть"}
                          </button>
                        </Link>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  );
}
