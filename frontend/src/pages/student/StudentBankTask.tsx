import { FormEvent, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api } from "../../api";
import type { BankAttempt, BankTaskDetails } from "../../types";
import { ErrorAlert, formatDate } from "../../components/ui";
import QuestionAttachment from "../../components/QuestionAttachment";
import PageIntro from "../../components/PageIntro";

export default function StudentBankTask() {
  const { id } = useParams();
  const [details, setDetails] = useState<BankTaskDetails | null>(null);
  const [answer, setAnswer] = useState("");
  const [result, setResult] = useState<BankAttempt | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api<BankTaskDetails>(`/api/student/task-bank/${id}`)
      .then(setDetails)
      .catch((cause) => setError(cause instanceof Error ? cause.message : "Ошибка загрузки"));
  }, [id]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!answer.trim()) { setError("Введите ответ"); return; }
    setBusy(true);
    setError(null);
    try {
      const attempt = await api<BankAttempt>(`/api/student/task-bank/${id}/attempts`, { method: "POST", body: { answer } });
      setResult(attempt);
      setDetails((current) => current ? { ...current, attempts: [attempt, ...current.attempts] } : current);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось проверить ответ");
    } finally {
      setBusy(false);
    }
  }

  const task = details?.task;
  return (
    <>
      <div className="back-link"><Link to="/student/task-bank">← Банк заданий</Link></div>
      <PageIntro eyebrow="Банк заданий" title={task ? `${task.exam === "EGE" ? "ЕГЭ" : "ОГЭ"} · задача №${task.taskNumber}` : "Задача"} description={task?.topicName || "Решите задачу и проверьте ответ."} />
      <ErrorAlert message={error} />
      {!task && !error && <div className="muted">Загрузка…</div>}
      {task && (
        <>
          <div className="question">
            <p style={{ whiteSpace: "pre-wrap" }}>{task.text}</p>
            {task.fileUrl && <QuestionAttachment url={task.fileUrl} contentType={task.fileContentType} alt="Файл к задаче" />}
            <form onSubmit={submit}>
              {task.type === "SINGLE_CHOICE" && task.options.map((option, index) => (
                <label key={index} className={`option ${answer === String(index) ? "selected" : ""}`}>
                  <input type="radio" name="bank-answer" checked={answer === String(index)} onChange={() => setAnswer(String(index))} />{option}
                </label>
              ))}
              {task.type === "MULTIPLE_CHOICE" && task.options.map((option, index) => {
                const selected = answer.split(",").filter(Boolean);
                return <label key={index} className={`option ${selected.includes(String(index)) ? "selected" : ""}`}>
                  <input type="checkbox" checked={selected.includes(String(index))} onChange={(event) => {
                    const next = selected.filter((value) => value !== String(index));
                    if (event.target.checked) next.push(String(index));
                    next.sort((a, b) => Number(a) - Number(b));
                    setAnswer(next.join(","));
                  }} />{option}
                </label>;
              })}
              {task.type === "TEXT_AUTO" && <input value={answer} onChange={(event) => setAnswer(event.target.value)} placeholder="Ваш ответ" />}
              <button type="submit" disabled={busy} style={{ marginTop: 14 }}>{busy ? "Проверка…" : "Проверить ответ"}</button>
            </form>
          </div>
          {result && <div className="card">
            <strong>{result.isCorrect ? "Верно!" : "Пока неверно"}</strong>
            {!result.isCorrect && <p>Правильный ответ: {result.correctAnswer}</p>}
            <div className="muted">Можно решить задачу ещё раз.</div>
          </div>}
          {details.attempts.length > 0 && <div className="card">
            <h2 style={{ marginTop: 0 }}>История решений</h2>
            {details.attempts.map((attempt) => <div key={attempt.id} className="toolbar" style={{ marginTop: 8 }}>
              <span>{formatDate(attempt.submittedAt)} · {attempt.answer}</span>
              <span className={`badge ${attempt.isCorrect ? "green" : "red"}`}>{attempt.isCorrect ? "Верно" : "Ошибка"}</span>
            </div>)}
          </div>}
        </>
      )}
    </>
  );
}
