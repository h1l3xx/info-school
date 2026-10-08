import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { Assignment } from "../../types";
import { Empty, ErrorAlert, StatusBadge } from "../../components/ui";
import { isOverdue } from "../../utils/date";
import PageIntro from "../../components/PageIntro";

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
      <PageIntro eyebrow="Практика / ЕГЭ" title="Домашние задания" description="Решайте задачи, следите за сроками и возвращайтесь к проверенным работам." />
      <ErrorAlert message={error} />
      <div className="assignment-list">
        {assignments.length === 0 ? (
          <div className="card"><Empty text="Заданий пока нет" /></div>
        ) : (
          assignments.map((a) => {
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
