import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import { filterAndSortAssignments, nextAssignmentDeadline } from "../../utils/assignmentList";
import type { AssignmentFilter } from "../../utils/assignmentList";
import PageIntro from "../../components/PageIntro";

export default function StudentAssignments() {
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<AssignmentFilter>("ALL");

  useEffect(() => {
    api<Assignment[]>("/api/student/assignments")
      .then(setAssignments)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  const visible = filterAndSortAssignments(assignments, filter);
  const upcoming = nextAssignmentDeadline(assignments);

  return (
    <>
      <PageIntro eyebrow="Практика / ЕГЭ" title="Домашние задания" description="Решайте задачи, следите за сроками и возвращайтесь к проверенным работам." />
      <ErrorAlert message={error} />
      {upcoming && <div className="assignment-deadline-reminder" role="status">
        <div><strong>Ближайший дедлайн</strong><span>ДЗ №{upcoming.homeworkNumber} «{upcoming.homeworkTitle}» · {formatDate(upcoming.dueDate)}</span></div>
        <Link to={`/student/assignments/${upcoming.id}/test`}>Открыть задание</Link>
      </div>}
      {assignments.length > 0 && <div className="assignment-toolbar">
        <label htmlFor="assignment-status-filter">Показать задания</label>
        <select id="assignment-status-filter" value={filter} onChange={(event) => setFilter(event.target.value as AssignmentFilter)}>
          <option value="ALL">Все</option>
          <option value="ACTIVE">Актуальные — скрыть выполненные</option>
          <option value="TO_DO">Требуют действий</option>
          <option value="REVIEW">На проверке</option>
          <option value="COMPLETED">Выполненные</option>
        </select>
        <span className="muted">{visible.length} из {assignments.length}</span>
      </div>}
      <div className="assignment-list">
        {assignments.length === 0 ? (
          <div className="card"><Empty text="Заданий пока нет" /></div>
        ) : visible.length === 0 ? (
          <div className="card"><Empty text="По выбранному статусу заданий нет" /></div>
        ) : (
          visible.map((a) => {
                  const overdue = isOverdue(a.dueDate) && a.status === "NOT_SUBMITTED";
                  return (
                    <article className={`assignment-card ${overdue ? "is-overdue" : ""}`} key={a.id}>
                      <div className="assignment-number">ДЗ №{a.homeworkNumber}</div>
                      <div className="assignment-main">
                        <h2>{a.homeworkTitle}</h2>
                        <div className="assignment-meta">
                          <span>Срок: {a.dueDate ? new Date(a.dueDate).toLocaleDateString("ru-RU") : "не ограничен"}{a.dueDateOverride ? " · индивидуальный" : ""}</span>
                          <StatusBadge status={a.status} />
                          {a.grade != null && <span>Оценка: {a.grade}{a.maxScore != null ? ` / ${a.maxScore}` : ""}</span>}
                        </div>
                        {a.correctionAvailable && <span className="badge yellow">Доступна работа над ошибками</span>}
                        {overdue && <span className="badge red">Просрочено</span>}
                      </div>
                      <Link className="assignment-link" to={`/student/assignments/${a.id}/test`}>
                        {a.correctionAvailable ? "Исправить ошибки" : a.status === "NOT_SUBMITTED" ? "Выполнить" : "Открыть"}<span aria-hidden="true">↗</span>
                      </Link>
                    </article>
                  );
                })
        )}
      </div>
    </>
  );
}
