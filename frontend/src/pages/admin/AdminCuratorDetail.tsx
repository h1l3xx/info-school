import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import { CuratorDetail } from "../../types";
import { Empty, ErrorAlert, StatusBadge } from "../../components/ui";
import { isOverdue } from "../../utils/date";

export default function AdminCuratorDetail() {
  const { id } = useParams();
  const [detail, setDetail] = useState<CuratorDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<CuratorDetail>(`/api/admin/curators/${id}/detail`)
      .then(setDetail)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  if (error) return <><h1>Карточка куратора</h1><ErrorAlert message={error} /></>;
  if (!detail) return <div className="muted">Загрузка…</div>;

  return (
    <>
      <div className="muted"><Link to="/admin/users">← К пользователям</Link></div>
      <h1>{detail.curator.fullName}</h1>

      <div className="card">
        <div><strong>Email:</strong> {detail.curator.email}</div>
        <div><strong>Роль:</strong> Куратор</div>
        <div><strong>ID:</strong> {detail.curator.id}</div>
        <div><strong>Учеников в попечении:</strong> {detail.students.length}</div>
      </div>

      <h2>Ученики в попечении</h2>
      <div className="card">
        {detail.students.length === 0 ? (
          <Empty text="Нет закреплённых учеников" />
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {detail.students.map((s) => (
              <div key={s.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
                <div>
                  <strong>{s.fullName}</strong> · {s.email}
                </div>
                <Link to={`/admin/students/${s.id}`}>
                  <button className="small">Карточка</button>
                </Link>
              </div>
            ))}
          </div>
        )}
      </div>

      <h2>Текущие статусы назначений</h2>
      <p className="muted">По последним попыткам, включая автопроверку. Это не количество ручных проверок куратора.</p>
      <div className="stats-grid">
        <div className="stat">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginBottom: 8, opacity: 0.5 }}>
            <path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" />
            <path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" />
          </svg>
          <div className="value">{detail.assignedHomeworks}</div>
          <div className="label">Всего заданий</div>
        </div>
        <div className="stat">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginBottom: 8, opacity: 0.5 }}>
            <circle cx="12" cy="12" r="10" />
            <polyline points="12 6 12 12 16 14" />
          </svg>
          <div className="value">{detail.pendingSubmissions}</div>
          <div className="label">На проверке</div>
        </div>
        <div className="stat">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginBottom: 8, opacity: 0.5 }}>
            <polyline points="20 6 9 17 4 12" />
          </svg>
          <div className="value">{detail.gradedSubmissions}</div>
          <div className="label">Оценено (включая автоматически)</div>
        </div>
      </div>

      <h2>Назначенные задания</h2>
      <div className="card" style={{ padding: 0 }}>
        {detail.recentAssignments.length === 0 ? (
          <Empty text="Нет назначенных заданий" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Задание</th><th>Ученик</th><th>Срок сдачи</th><th>Статус</th><th>Оценка</th></tr>
              </thead>
              <tbody>
                {detail.recentAssignments.map((a) => {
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
