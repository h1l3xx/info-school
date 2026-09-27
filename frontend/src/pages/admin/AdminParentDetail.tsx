import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import { ParentDetail, StudentStats } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";

function StatsGrid({ stats }: { stats: StudentStats }) {
  const items: [string, string | number][] = [
    ["Курсов", stats.enrolledCourses],
    ["Назначено заданий", stats.assignedHomeworks],
    ["Сдано", stats.submittedHomeworks],
    ["Оценено (последние попытки)", stats.gradedHomeworks],
    ["Средний результат первых ДЗ", stats.averageGrade != null ? `${stats.averageGrade.toFixed(1)}%` : "—"],
  ];
  return (
    <div className="stats-grid">
      {items.map(([label, value]) => (
        <div className="stat" key={label}>
          <div className="value">{value}</div>
          <div className="label">{label}</div>
        </div>
      ))}
    </div>
  );
}

export default function AdminParentDetail() {
  const { id } = useParams();
  const [detail, setDetail] = useState<ParentDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<ParentDetail>(`/api/admin/parents/${id}/detail`)
      .then(setDetail)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  if (error) return <><h1>Карточка родителя</h1><ErrorAlert message={error} /></>;
  if (!detail) return <div className="muted">Загрузка…</div>;

  return (
    <>
      <div className="muted"><Link to="/admin/users">← К пользователям</Link></div>
      <h1>{detail.parent.fullName}</h1>

      <div className="card">
        <div><strong>Email:</strong> {detail.parent.email}</div>
        <div><strong>Роль:</strong> Родитель</div>
        <div><strong>ID:</strong> {detail.parent.id}</div>
        <div><strong>Детей:</strong> {detail.children.length}</div>
      </div>

      {detail.children.length === 0 ? (
        <>
          <h2>Дети</h2>
          <div className="card">
            <Empty text="Не привязано ни одного ученика" />
          </div>
        </>
      ) : (
        detail.children.map((child) => (
          <div key={child.student.id}>
            <div style={{ display: "flex", alignItems: "center", gap: 16, marginTop: 24 }}>
              <h2 style={{ margin: 0 }}>{child.student.fullName}</h2>
              <Link to={`/admin/students/${child.student.id}`}>
                <button className="small">Карточка ученика</button>
              </Link>
            </div>
            <div className="card" style={{ marginBottom: 8 }}>
              <div><strong>Email:</strong> {child.student.email}</div>
            </div>
            <h3>Статистика</h3>
            <StatsGrid stats={child.stats} />
          </div>
        ))
      )}
    </>
  );
}
