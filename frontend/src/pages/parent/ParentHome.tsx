import { useEffect, useState } from "react";
import { api } from "../../api";
import { Assignment, StudentStatistics, User } from "../../types";
import { Empty, ErrorAlert, StatusBadge } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";

export default function ParentHome() {
  const [children, setChildren] = useState<User[]>([]);
  const [selected, setSelected] = useState<number | null>(null);
  const [stats, setStats] = useState<StudentStatistics | null>(null);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<User[]>("/api/parent/children")
      .then((list) => {
        setChildren(list);
        if (list.length > 0) setSelected(list[0].id);
      })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  useEffect(() => {
    if (selected == null) return;
    Promise.all([
      api<StudentStatistics>(`/api/statistics/student/${selected}`),
      api<Assignment[]>(`/api/parent/children/${selected}/assignments`),
    ])
      .then(([st, asg]) => {
        setStats(st);
        setAssignments(asg);
      })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [selected]);

  return (
    <>
      <h1>Успеваемость ребёнка</h1>
      <ErrorAlert message={error} />

      {children.length === 0 ? (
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

          {stats && (
            <>
              <h2>{children.find((c) => c.id === selected)?.fullName}</h2>

              {/* Overall Summary */}
              <div className="stats-summary">
                <div className="summary-card">
                  <div className="value">{stats.averageTrialScore?.toFixed(0) ?? "—"}</div>
                  <div className="label">Средний балл пробников</div>
                </div>
                <div className="summary-card">
                  <div className="value">{stats.completionRate.toFixed(0)}%</div>
                  <div className="label">Выполнение ДЗ</div>
                </div>
                <div className="summary-card">
                  <div className="value">{stats.correctAnswersRate.toFixed(0)}%</div>
                  <div className="label">Правильные ответы</div>
                </div>
                {stats.targetScore && (
                  <div className="summary-card">
                    <div className="value" style={{ color: "var(--success)" }}>{stats.targetScore}</div>
                    <div className="label">Целевой балл</div>
                  </div>
                )}
              </div>

              {/* Weakest and Strongest Topics */}
              {(stats.weakestTopic || stats.strongestTopic) && (
                <div className="weak-strong">
                  {stats.weakestTopic && (
                    <div className="topic-badge weak">
                      <div className="topic-label">Слабая тема</div>
                      <div className="topic-name">{stats.weakestTopic.topic.name}</div>
                      <div className="topic-score">{stats.weakestTopic.correctRate.toFixed(0)}%</div>
                    </div>
                  )}
                  {stats.strongestTopic && (
                    <div className="topic-badge strong">
                      <div className="topic-label">Сильная тема</div>
                      <div className="topic-name">{stats.strongestTopic.topic.name}</div>
                      <div className="topic-score">{stats.strongestTopic.correctRate.toFixed(0)}%</div>
                    </div>
                  )}
                </div>
              )}

              {/* Homework Progress Chart */}
              {stats.trialHistory.length > 0 && (
                <div>
                  <h3 className="chart-title">Динамика домашних заданий</h3>
                  <HomeworkProgressChart data={stats.trialHistory} targetScore={stats.targetScore} />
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
                              
                              // Если grade > maxScore, значит это старый процент (0-100), преобразуем обратно
                              const actualGrade = a.grade > a.maxScore 
                                ? Math.round((a.grade * a.maxScore) / 100)
                                : a.grade;
                              
                              return `${actualGrade} / ${a.maxScore} баллов`;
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
