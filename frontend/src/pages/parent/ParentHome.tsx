import { useEffect, useState } from "react";
import { useApiResource } from "../../hooks/useApiResource";
import { StatisticsSummary, TopicStrength } from "../../components/StatisticsSummary";
import { Assignment, StudentStatistics, User } from "../../types";
import { Empty, ErrorAlert, StatusBadge } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import PageIntro from "../../components/PageIntro";

export default function ParentHome() {
  const [selected, setSelected] = useState<number | null>(null);
  const childrenResource = useApiResource<User[]>("/api/parent/children");
  const children = childrenResource.data ?? [];
  useEffect(() => { if (selected === null && children.length > 0) setSelected(children[0].id); }, [children, selected]);
  const statsResource = useApiResource<StudentStatistics>(selected === null ? null : `/api/statistics/student/${selected}`);
  const assignmentResource = useApiResource<Assignment[]>(selected === null ? null : `/api/parent/children/${selected}/assignments`);
  const stats = statsResource.data;
  const assignments = assignmentResource.data ?? [];
  const error = childrenResource.error ?? statsResource.error ?? assignmentResource.error;

  return (
    <>
      <PageIntro eyebrow="Семья / прогресс" title="Успеваемость ребёнка" description="Динамика занятий, сильные темы и ближайшие задания в одном месте." />
      <ErrorAlert message={error} />

      {childrenResource.loading ? <div className="muted" role="status">Загрузка…</div> : children.length === 0 ? (
        <div className="card"><Empty text="За вами не закреплено ни одного ученика" /></div>
      ) : (
        <>
          {children.length > 1 && (
            <div className="field" style={{ maxWidth: 320 }}>
              <label>Ребёнок</label>
              <select value={selected ?? ""} onChange={(e) => setSelected(Number(e.target.value))}>
                {children.map((c) => (
                  <option key={c.id} value={c.id}>{c.fullName}</option>
                ))}
              </select>
            </div>
          )}

          {statsResource.loading && <div className="muted" role="status">Загрузка статистики…</div>}
          {stats && (
            <>
              <h2 className="section-heading">{children.find((c) => c.id === selected)?.fullName}</h2>

              <StatisticsSummary stats={stats} />
              <TopicStrength stats={stats} />

              {/* Homework Progress Chart */}
              {stats.trialHistory.length > 0 && (
                <div>
                  <h3 className="chart-title">Динамика домашних заданий</h3>
                  <HomeworkProgressChart data={stats.trialHistory} />
                </div>
              )}

              {/* Topic Performance Chart */}
              {stats.topicStats.length > 0 && (
                <div>
                  <h3 className="chart-title">Успеваемость по темам</h3>
                  <TopicPerformanceChart data={stats.topicStats} />
                </div>
              )}
            </>
          )}

          <h2>Домашние задания</h2>
          {assignmentResource.loading && <div className="muted" role="status">Загрузка заданий…</div>}
          <div className="card" style={{ padding: 0 }}>
            {assignments.length === 0 ? (
              <Empty text="Заданий пока нет" />
            ) : (
              <div className="table-wrapper">
                <table>
                  <thead>
                    <tr><th>Задание</th><th>Срок сдачи</th><th>Статус</th><th>Оценка</th></tr>
                  </thead>
                  <tbody>
                    {assignments.map((a) => {
                      const overdue = isOverdue(a.dueDate) && a.status === "NOT_SUBMITTED";
                      return (
                        <tr key={a.id} style={overdue ? { background: "var(--danger-bg)" } : undefined}>
                          <td>
                            <span className="muted" style={{ marginRight: 6 }}>№{a.homeworkNumber}</span>{a.homeworkTitle}
                            {overdue && (
                              <span className="badge red" style={{ marginLeft: 8 }}>Просрочено</span>
                            )}
                          </td>
                          <td className="muted">
                            {a.dueDate ? new Date(a.dueDate).toLocaleDateString("ru-RU") : "—"}
                          </td>
                          <td><StatusBadge status={a.status} /></td>
                          <td>
                            {(() => {
                              if (a.grade == null) return "—";
                              if (a.maxScore == null) return `${a.grade} баллов`;
                              
                              return `${a.grade} / ${a.maxScore} баллов`;
                            })()}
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
      )}
    </>
  );
}
