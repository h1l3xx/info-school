import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../../api";
import type { ControlSession, Homework, Submission, SubmissionDetails } from "../../types";
import { ErrorAlert } from "../../components/ui";
import AttachmentGallery from "../../components/AttachmentGallery";
import QuestionAttachment from "../../components/QuestionAttachment";
import PageIntro from "../../components/PageIntro";

export default function CuratorControl() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [session, setSession] = useState<ControlSession | null>(null);
  const [original, setOriginal] = useState<SubmissionDetails | null>(null);
  const [correction, setCorrection] = useState<SubmissionDetails | null>(null);
  const [homeworks, setHomeworks] = useState<Homework[]>([]);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [followupHomeworkId, setFollowupHomeworkId] = useState("");
  const [decision, setDecision] = useState<"MASTERED" | "NEEDS_HELP">("MASTERED");
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api<ControlSession>(`/api/curator/controls/${id}`).then(async (control) => {
      setSession(control);
      setComment(control.curatorComment || "");
      if (control.status === "NEEDS_HELP") setDecision("NEEDS_HELP");
      const [first, rno, courseHomeworks, history] = await Promise.all([
        api<SubmissionDetails>(`/api/curator/submissions/${control.originalSubmissionId}`),
        api<SubmissionDetails>(`/api/curator/submissions/${control.correctionSubmissionId}`),
        api<Homework[]>(`/api/courses/${control.courseId}/homeworks`),
        api<Submission[]>(`/api/curator/assignments/${control.assignmentId}/submissions`),
      ]);
      setOriginal(first);
      setCorrection(rno);
      setHomeworks(courseHomeworks.filter((homework) => homework.id !== control.homeworkId));
      setSubmissions(history);
    }).catch((cause) => setError(cause instanceof Error ? cause.message : "Ошибка загрузки"));
  }, [id]);

  async function review(event: FormEvent) {
    event.preventDefault();
    if (decision === "NEEDS_HELP" && !comment.trim()) {
      setError("Опишите ученику, что сделать дальше");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/curator/controls/${id}/review`, { method: "POST", body: { status: decision, comment, followupHomeworkId: followupHomeworkId ? Number(followupHomeworkId) : null } });
      navigate("/curator/assignments");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось сохранить решение");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div className="back-link"><Link to="/curator/assignments">← К заданиям</Link></div>
      <PageIntro eyebrow="Проверка / закрепление" title="Контрольные задачи" description="Сопоставьте первоначальные ошибки, исправления и самостоятельное решение аналогов." />
      <ErrorAlert message={error} />
      {!session && !error && <div className="muted">Загрузка…</div>}
      {session && (
        <>
          <div className="card">
            <strong>Первое ДЗ: {original?.submission.grade ?? original?.submission.autoScore ?? "—"} баллов</strong>
            <p className="muted">РНО не меняет первоначальную оценку. Итог «усвоено / нужна помощь» сохраняется отдельно.</p>
            <p className="muted">Файлы ученика скачиваются без предпросмотра. Код Python открывайте как текст; не запускайте его на своём компьютере.</p>
            {session.status === "SUBMITTED" && <span className="badge yellow">Ожидает вашей проверки</span>}
            {session.status === "MASTERED" && <span className="badge green">Усвоено</span>}
            {session.status === "NEEDS_HELP" && <span className="badge red">Нужна помощь</span>}
          </div>
          <div className="card">
            <h2 style={{ marginTop: 0 }}>История попыток</h2>
            {submissions.map((submission, index) => (
              <div key={submission.id} className="toolbar" style={{ marginTop: 8 }}>
                <span>{index + 1}. {submission.isCorrection ? "РНО" : "Самостоятельное ДЗ"} · {submission.autoScore}/{submission.autoMaxScore} баллов</span>
                <Link to={`/curator/submissions/${submission.id}`}>Открыть решение</Link>
              </div>
            ))}
          </div>
          {session.questions.map((task, index) => {
            const first = original?.answers.find((answer) => answer.questionId === task.questionId);
            const corrected = correction?.answers.find((answer) => answer.questionId === task.questionId);
            return (
              <div className="question" key={task.questionId}>
                <div className="q-head"><span className="q-text">Ошибка {index + 1}: {task.originalQuestionText}</span></div>
                <p>Первоначальный ответ: <strong>{first?.answer || "—"}</strong></p>
                <p>После РНО: <strong>{corrected?.answer || "—"}</strong></p>
                <hr />
                <p><strong>Контрольный аналог:</strong> {task.text || "Не подготовлен"}</p>
                {task.expectedAnswer && <p><strong>Эталон для проверки:</strong> {task.expectedAnswer}</p>}
                {task.fileUrl && <QuestionAttachment url={task.fileUrl} contentType={task.fileContentType} alt={`Файл к контрольной задаче ${index + 1}`} />}
                <p><strong>Самостоятельное решение:</strong> {task.answer || "Ещё не отправлено"}</p>
                <AttachmentGallery attachments={task.attachments} />
              </div>
            );
          })}
          {(session.status === "SUBMITTED" || session.status === "NEEDS_HELP") && (
            <form className="card" onSubmit={review}>
              <h2 style={{ marginTop: 0 }}>Итог куратора</h2>
              <div className="field">
                <label>Результат</label>
                <select value={decision} onChange={(event) => setDecision(event.target.value as "MASTERED" | "NEEDS_HELP")}>
                  {session.status === "SUBMITTED" && <option value="MASTERED">Усвоено</option>}
                  <option value="NEEDS_HELP">Нужна дополнительная работа</option>
                </select>
              </div>
              <div className="field">
                <label>Комментарий ученику</label>
                <textarea rows={3} value={comment} onChange={(event) => setComment(event.target.value)} placeholder="Что получилось и что сделать дальше" />
              </div>
              {decision === "NEEDS_HELP" && <div className="field">
                <label>Дополнительное ДЗ (необязательно)</label>
                <select value={followupHomeworkId} onChange={(event) => setFollowupHomeworkId(event.target.value)}>
                  <option value="">Пока только комментарий</option>
                  {homeworks.map((homework) => <option key={homework.id} value={homework.id}>№{homework.number} · {homework.title}</option>)}
                </select>
                <p className="muted">Можно назначить другое ДЗ этого курса сразу после проверки. Если оно уже назначено ученику, выберите другое.</p>
              </div>}
              <button type="submit" disabled={busy}>{busy ? "Сохранение…" : "Сохранить итог"}</button>
            </form>
          )}
          {session.status === "MASTERED" && session.curatorComment && <div className="card">Комментарий: {session.curatorComment}</div>}
        </>
      )}
    </>
  );
}
