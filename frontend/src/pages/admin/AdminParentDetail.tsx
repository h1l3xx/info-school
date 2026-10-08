import { Link, useParams } from "react-router-dom";
import { useApiResource } from "../../hooks/useApiResource";
import { ParentDetail, StudentStats } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";
import PageIntro from "../../components/PageIntro";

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
  const { data: detail, error } = useApiResource<ParentDetail>(`/api/admin/parents/${id}/detail`);

  if (error) return <><h1>Карточка родителя</h1><ErrorAlert message={error} /></>;
  if (!detail) return <div className="muted">Загрузка…</div>;

  return (
    <>
      <div className="back-link"><Link to="/admin/users">← К пользователям</Link></div>
      <PageIntro eyebrow="Пользователи / родитель" title={detail.parent.fullName} description="Связанные ученики и их учебный прогресс." />

      <div className="card profile-strip">
        <div><span>Email</span><strong>{detail.parent.email}</strong></div>
        <div><span>Роль</span><strong>Родитель</strong></div>
        <div><span>ID</span><strong>{detail.parent.id}</strong></div>
        <div><span>Детей</span><strong>{detail.children.length}</strong></div>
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
