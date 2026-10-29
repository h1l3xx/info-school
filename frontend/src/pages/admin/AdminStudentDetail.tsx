import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import PageIntro from "../../components/PageIntro";
import { api } from "../../api";
import { useApiResource } from "../../hooks/useApiResource";
import { StudentDetail, User, StudentStats } from "../../types";
import { Empty, ErrorAlert, StatusBadge, SuccessAlert } from "../../components/ui";
import SearchSelect from "../../components/SearchSelect";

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

export default function AdminStudentDetail() {
  const { id } = useParams();
  const [reloadVersion, setReloadVersion] = useState(0);
  const detailResource = useApiResource<StudentDetail>(`/api/admin/students/${id}/detail?reload=${reloadVersion}`);
  const detail = detailResource.data;
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const usersResource = useApiResource<User[]>("/api/admin/users");
  const allUsers = usersResource.data ?? [];
  const [newCuratorId, setNewCuratorId] = useState("");
  const [targetScore, setTargetScore] = useState("");

  function load() { setReloadVersion(version => version + 1); }

  useEffect(() => {
    setError(null);
    setSuccess(null);
    setNewCuratorId("");
  }, [id]);
  useEffect(() => { if (detail) setTargetScore(detail.student.targetScore?.toString() ?? ""); }, [detail]);

  async function assignCurator() {
    if (!newCuratorId) return;
    setError(null);
    setSuccess(null);
    try {
      await api("/api/admin/assign-curator", {
        method: "POST",
        body: { curatorId: Number(newCuratorId), studentId: Number(id) },
      });
      setSuccess("Куратор назначен");
      setNewCuratorId("");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function removeCurator(curatorId: number) {
    if (!confirm("Открепить куратора от этого ученика?")) return;
    setError(null);
    setSuccess(null);
    try {
      await api("/api/admin/curator-assignments", {
        method: "DELETE",
        body: { curatorId, studentId: Number(id) },
      });
      setSuccess("Куратор откреплён");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function updateTargetScore() {
    setError(null);
    setSuccess(null);
    if (targetScore !== "" && (!Number.isInteger(Number(targetScore)) || Number(targetScore) < 0 || Number(targetScore) > 100)) {
      setError("Цель ЕГЭ должна быть целым числом от 0 до 100");
      return;
    }
    try {
      await api(`/api/admin/users/${id}`, {
        method: "PUT",
        body: { targetScore: targetScore !== "" ? Number(targetScore) : null, clearTargetScore: targetScore === "" },
      });
      setSuccess("Целевой балл обновлён");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  if (error || detailResource.error || usersResource.error) return <><h1>Карточка ученика</h1><ErrorAlert message={error ?? detailResource.error ?? usersResource.error} /></>;
  if (!detail) return <div className="muted">Загрузка…</div>;

  const curators = allUsers.filter((u) => u.role === "CURATOR");

  return (
    <>
      <div className="back-link"><Link to="/admin/users">← К пользователям</Link></div>
      <PageIntro eyebrow="Пользователи / ученик" title={detail.student.fullName} description="Курсы, наставники и учебный прогресс ученика." />

      <ErrorAlert message={error} />
      <SuccessAlert message={success} />

      <div className="card profile-strip">
        <div><span>Email</span><strong>{detail.student.email}</strong></div>
        <div><span>Роль</span><strong>Ученик</strong></div>
        <div><span>ID</span><strong>{detail.student.id}</strong></div>
      </div>

      <h2>Цель ЕГЭ</h2>
      <div className="card">
        <label>Целевой балл для студента (0-100)</label>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <input
            type="number"
            min="0"
            max="100"
            value={targetScore}
            onChange={(e) => setTargetScore(e.target.value)}
            placeholder="Целевой балл"
            style={{ flex: 1 }}
          />
          <button onClick={updateTargetScore} style={{ minWidth: "120px" }}>Сохранить</button>
        </div>
        <p className="muted" style={{ marginTop: 8, fontSize: "14px" }}>
          Цель ЕГЭ показывается отдельно: баллы ЕГЭ и проценты ДЗ имеют разные шкалы. Пустое поле убирает цель.
        </p>
      </div>

      <h2>Кураторы</h2>
      <div className="card">
        {detail.curators.length === 0 ? (
          <Empty text="Куратор не назначен" />
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8, marginBottom: 16 }}>
            {detail.curators.map((c) => (
              <div key={c.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
                <div>
                  <strong>{c.fullName}</strong> · {c.email}
                </div>
                <button className="secondary small" onClick={() => removeCurator(c.id)}>
                  Открепить
                </button>
              </div>
            ))}
          </div>
        )}
        <div style={{ borderTop: detail.curators.length > 0 ? "1px solid var(--border)" : "none", paddingTop: detail.curators.length > 0 ? 16 : 0 }}>
          <label>Назначить куратора</label>
          <div style={{ display: "flex", gap: 8 }}>
            <SearchSelect
              options={curators.map((c) => ({ value: String(c.id), label: `${c.fullName} (${c.email})` }))}
              value={newCuratorId}
              onChange={setNewCuratorId}
              placeholder="Выберите куратора..."
            />
            <button onClick={assignCurator}>Назначить</button>
          </div>
        </div>
      </div>

      <h2>Родители</h2>
      <div className="card">
        {detail.parents.length === 0 ? (
          <Empty text="Родители не привязаны" />
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {detail.parents.map((p) => (
              <div key={p.id}>
                <strong>{p.fullName}</strong> · {p.email}
              </div>
            ))}
          </div>
        )}
      </div>

      <h2>Статистика</h2>
      <StatsGrid stats={detail.stats} />

      <h2>Курсы</h2>
      <div className="card" style={{ padding: 0 }}>
        {detail.courses.length === 0 ? (
          <Empty text="Не записан ни на один курс" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Название</th><th>Описание</th></tr>
              </thead>
              <tbody>
                {detail.courses.map((c) => (
                  <tr key={c.id}>
                    <td>
                      <Link to={`/admin/courses/${c.id}`}>{c.title}</Link>
                    </td>
                    <td className="muted">{c.description || "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <h2>Все назначения <span className="section-count">{detail.recentAssignments.length}</span></h2>
      <div className="card" style={{ padding: 0 }}>
        {detail.recentAssignments.length === 0 ? (
          <Empty text="Нет назначенных заданий" />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr><th>Задание</th><th>Статус</th><th>Оценка</th></tr>
              </thead>
              <tbody>
                {detail.recentAssignments.map((a) => (
                  <tr key={a.id}>
                    <td><span className="muted" style={{ marginRight: 6 }}>№{a.homeworkNumber}</span>{a.homeworkTitle}</td>
                    <td><StatusBadge status={a.status} /></td>
                    <td>{a.grade ?? "—"}</td>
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
