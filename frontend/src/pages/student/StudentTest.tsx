import { FormEvent, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import { HomeworkDetails, Submission, SubmissionDetails } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import QuestionAttachment from "../../components/QuestionAttachment";

/** Прохождение теста и просмотр результатов предыдущих попыток. */
export default function StudentTest() {
  const { id } = useParams();
  const [homework, setHomework] = useState<HomeworkDetails | null>(null);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [answers, setAnswers] = useState<Record<number, string>>({});
  const [comment, setComment] = useState("");
  const [result, setResult] = useState<SubmissionDetails | null>(null);
  const [viewing, setViewing] = useState<SubmissionDetails | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function load() {
    try {
      const [hw, subs] = await Promise.all([
        api<HomeworkDetails>(`/api/student/assignments/${id}/homework`),
        api<Submission[]>(`/api/student/assignments/${id}/submissions`),
      ]);
      setHomework(hw);
      setSubmissions(subs);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  useEffect(() => {
    load();
  }, [id]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!homework) return;
    setError(null);
    setBusy(true);
    try {
      const res = await api<SubmissionDetails>(`/api/student/assignments/${id}/submissions`, {
        method: "POST",
        body: {
          comment,
          answers: homework.questions.map((q) => ({
            questionId: q.id,
            answer: answers[q.id] ?? "",
          })),
        },
      });
      setResult(res);
      setAnswers({});
      setComment("");
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка отправки");
    } finally {
      setBusy(false);
    }
  }

  async function viewSubmission(submissionId: number) {
    setError(null);
    try {
      setViewing(await api<SubmissionDetails>(`/api/student/submissions/${submissionId}`));
      setResult(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  if (error && !homework) return <><h1>Задание</h1><ErrorAlert message={error} /></>;
  if (!homework) return <div className="muted">Загрузка…</div>;

  const shown = result ?? viewing;
  // Проверка: есть ли непроверенная попытка
  const hasPendingSubmission = submissions.some(
    (s) => s.status === "SUBMITTED" || s.status === "IN_REVIEW"
  );

  return (
    <>
      <div className="muted"><Link to="/student/assignments">← Все задания</Link></div>
      <h1>{homework.title}</h1>
      {homework.description && <p className="muted">{homework.description}</p>}
      {homework.dueDate && <p className="muted">Срок сдачи: {formatDate(homework.dueDate)}</p>}
      <ErrorAlert message={error} />

      {shown ? (
        <>
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 8 }}>
              <strong>
                Результат автопроверки: {shown.submission.autoScore} / {shown.submission.autoMaxScore} баллов
              </strong>
              <StatusBadge status={shown.submission.status} />
            </div>
            {shown.submission.grade != null && (
              <div>Итоговая оценка куратора: <strong>{shown.submission.grade}</strong></div>
            )}
            {shown.submission.curatorComment && (
              <div className="muted">Комментарий куратора: {shown.submission.curatorComment}</div>
            )}
            {shown.answers.some((a) => a.isCorrect === null) && shown.submission.grade == null && (
              <div className="muted" style={{ marginTop: 6 }}>
                Открытые вопросы проверит куратор — итоговая оценка появится после проверки.
              </div>
            )}
          </div>

          {shown.answers.map((a, i) => (
            <div
              key={a.questionId}
              className={`question ${a.isCorrect === true ? "correct" : a.isCorrect === false ? "incorrect" : "pending"}`}
            >
              <div className="q-head">
                <span className="q-text">{i + 1}. {a.questionText}</span>
                {a.isCorrect === true && <span className="badge green">Верно · {a.score}/{a.maxPoints}</span>}
                {a.isCorrect === false && <span className="badge red">Неверно · 0/{a.maxPoints}</span>}
                {a.isCorrect === null && a.curatorScore == null && <span className="badge gray">Проверит куратор</span>}
                {a.isCorrect === null && a.curatorScore != null && (
                  <span className={`badge ${a.curatorScore > 0 ? "green" : "gray"}`}>
                    {a.curatorScore > 0 ? "Верно" : "Проверено"} · {a.curatorScore}/{a.maxPoints}
                  </span>
                )}
              </div>
              <div style={{ marginBottom: 8 }}>
                Ваш ответ: {
                  a.answer 
                    ? a.questionType === "SINGLE_CHOICE" 
                      ? `вариант №${Number(a.answer) + 1}`
                      : a.questionType === "MULTIPLE_CHOICE"
                      ? `варианты №${a.answer.split(",").map(idx => Number(idx.trim()) + 1).join(", ")}`
                      : a.answer
                    : <span className="muted">— нет ответа —</span>
                }
              </div>
              {a.curatorComment && (
                <div style={{ padding: "10px 12px", background: "var(--surface-2)", borderRadius: "8px", fontSize: "13px" }}>
                  <strong>Комментарий куратора:</strong> {a.curatorComment}
                </div>
              )}
            </div>
          ))}

          <button className="secondary" onClick={() => { setResult(null); setViewing(null); }} style={{ minWidth: "145px" }}>
            {result ? "Пройти ещё раз" : "Назад к тесту"}
          </button>
        </>
      ) : (
        <>
          {/* Список попыток вверху */}
          {submissions.length > 0 && (
            <>
              <h2>Мои попытки</h2>
              <div className="card" style={{ padding: 0 }}>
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
                          <button className="secondary small" onClick={() => viewSubmission(s.id)}>
                            Подробнее
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}

          {/* Форма теста - скрыта если есть непроверенная попытка */}
          {hasPendingSubmission ? (
            <div className="card" style={{ textAlign: "center", padding: "32px" }}>
              <div style={{ fontSize: "16px", marginBottom: 8 }}>
                У вас есть отправленное решение на проверке
              </div>
              <div className="muted">
                Дождитесь проверки куратором или просмотрите результаты предыдущих попыток выше
              </div>
            </div>
          ) : (
            <>
              <h2>{submissions.length > 0 ? "Пройти тест ещё раз" : "Тест"}</h2>
              <form onSubmit={submit}>
                {homework.questions.length === 0 ? (
                  <div className="card"><Empty text="В задании нет вопросов" /></div>
                ) : (
                  homework.questions.map((q, i) => (
                    <div className="question" key={q.id}>
                      <div className="q-head">
                        <span className="q-text">{i + 1}. {q.text}</span>
                        <span className="muted">{q.points} б.</span>
                      </div>
                      {q.fileUrl && (
                        <QuestionAttachment
                          url={q.fileUrl}
                          contentType={q.fileContentType}
                          alt={`Иллюстрация к вопросу ${i + 1}`}
                        />
                      )}
                      {q.type === "SINGLE_CHOICE" ? (
                        q.options.map((opt, oi) => (
                          <label
                            key={oi}
                            className={`option ${answers[q.id] === String(oi) ? "selected" : ""}`}
                          >
                            <input
                              type="radio"
                              name={`q-${q.id}`}
                              checked={answers[q.id] === String(oi)}
                              onChange={() => setAnswers((a) => ({ ...a, [q.id]: String(oi) }))}
                            />
                            {opt}
                          </label>
                        ))
                      ) : q.type === "MULTIPLE_CHOICE" ? (
                        q.options.map((opt, oi) => {
                          const selectedIndices = (answers[q.id] || "").split(",").map(s => s.trim()).filter(s => s !== "");
                          const isChecked = selectedIndices.includes(String(oi));
                          
                          return (
                            <label
                              key={oi}
                              className={`option ${isChecked ? "selected" : ""}`}
                            >
                              <input
                                type="checkbox"
                                checked={isChecked}
                                onChange={(e) => {
                                  let indices = selectedIndices.filter(idx => idx !== String(oi));
                                  if (e.target.checked) {
                                    indices.push(String(oi));
                                  }
                                  indices.sort((a, b) => Number(a) - Number(b));
                                  setAnswers((a) => ({ ...a, [q.id]: indices.join(",") }));
                                }}
                              />
                              {opt}
                            </label>
                          );
                        })
                      ) : q.type === "TEXT_AUTO" ? (
                        <input
                          placeholder="Краткий ответ"
                          value={answers[q.id] ?? ""}
                          onChange={(e) => setAnswers((a) => ({ ...a, [q.id]: e.target.value }))}
                        />
                      ) : (
                        <textarea
                          rows={4}
                          placeholder="Развёрнутый ответ (проверит куратор)"
                          value={answers[q.id] ?? ""}
                          onChange={(e) => setAnswers((a) => ({ ...a, [q.id]: e.target.value }))}
                        />
                      )}
                    </div>
                  ))
                )}

                <div className="card">
                  <div className="field">
                    <label>Комментарий к решению (необязательно)</label>
                    <textarea rows={2} value={comment} onChange={(e) => setComment(e.target.value)} />
                  </div>
                  <button type="submit" disabled={busy || homework.questions.length === 0} style={{ minWidth: "165px" }}>
                    {busy ? "Отправка…" : "Отправить решение"}
                  </button>
                </div>
              </form>
            </>
          )}
        </>
      )}
    </>
  );
}
