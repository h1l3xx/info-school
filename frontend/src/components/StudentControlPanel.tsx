import { FormEvent, useState } from "react";
import { api, apiUpload } from "../api";
import type { Attachment, ControlSession } from "../types";
import { ErrorAlert } from "./ui";
import AttachmentGallery from "./AttachmentGallery";
import QuestionAttachment from "./QuestionAttachment";
import { MAX_SOLUTION_IMAGES_PER_QUESTION, SOLUTION_FILE_ACCEPT, validateSolutionAttachment } from "../utils/studentAttempt";

export default function StudentControlPanel({ session, onRefresh }: { session: ControlSession; onRefresh: () => Promise<void> }) {
  const [answers, setAnswers] = useState<Record<number, string>>(
    Object.fromEntries(session.questions.map((question) => [question.questionId, question.answer])),
  );
  const [files, setFiles] = useState<Record<number, Attachment[]>>(
    Object.fromEntries(session.questions.map((question) => [question.questionId, question.attachments])),
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (session.questions.some((question) => !answers[question.questionId]?.trim() && !(files[question.questionId]?.length))) {
      setError("Добавьте текст решения или файл к каждой контрольной задаче");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/student/controls/${session.id}/submit`, {
        method: "POST",
        body: { answers: session.questions.map((question) => ({ questionId: question.questionId, answer: answers[question.questionId] })) },
      });
      await onRefresh();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось отправить работу");
    } finally {
      setBusy(false);
    }
  }

  async function upload(questionId: number, selected: FileList | null) {
    if (!selected?.length) return;
    if ((files[questionId]?.length ?? 0) + selected.length > MAX_SOLUTION_IMAGES_PER_QUESTION) {
      setError(`К задаче можно прикрепить не более ${MAX_SOLUTION_IMAGES_PER_QUESTION} файлов`);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      for (const file of Array.from(selected)) {
        const validation = validateSolutionAttachment(file);
        if (validation) throw new Error(validation);
        const form = new FormData();
        form.append("file", file);
        const uploaded = await apiUpload<Attachment>(`/api/student/controls/${session.id}/questions/${questionId}/attachments`, form);
        setFiles((current) => ({ ...current, [questionId]: [...(current[questionId] ?? []), uploaded] }));
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось загрузить файл");
    } finally {
      setBusy(false);
    }
  }

  async function remove(questionId: number, attachmentId: number) {
    setError(null);
    try {
      await api(`/api/student/controls/${session.id}/attachments/${attachmentId}`, { method: "DELETE" });
      setFiles((current) => ({ ...current, [questionId]: (current[questionId] ?? []).filter((item) => item.id !== attachmentId) }));
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось удалить файл");
    }
  }

  return (
    <section className="card">
      <h2 style={{ marginTop: 0 }}>Контрольные задачи</h2>
      {session.status === "READY" && <p className="muted">Решите похожие задачи самостоятельно. Видео с их решениями здесь не показывается. Проверит куратор.</p>}
      {session.status === "SUBMITTED" && <p>Контрольная работа отправлена куратору. Дождитесь проверки.</p>}
      {session.status === "MASTERED" && <p className="badge green">Тема усвоена</p>}
      {session.status === "NEEDS_HELP" && <p className="badge yellow">Нужна дополнительная работа</p>}
      {session.curatorComment && <p>{session.curatorComment}</p>}
      <ErrorAlert message={error} />
      <form onSubmit={submit}>
        {session.questions.map((question, index) => (
          <div className="question" key={question.questionId}>
            <div className="q-head"><span className="q-text">Контрольная задача {index + 1}</span></div>
            <p>{question.text || "Куратор подготовит дополнительную задачу"}</p>
            {question.fileUrl && <QuestionAttachment url={question.fileUrl} contentType={question.fileContentType} alt={`Файл к контрольной задаче ${index + 1}`} />}
            {session.status === "READY" ? (
              <>
                <textarea rows={4} value={answers[question.questionId] ?? ""} onChange={(event) => setAnswers((current) => ({ ...current, [question.questionId]: event.target.value }))} placeholder="Ваше решение (можно оставить пустым, если прикреплён файл)" />
                <div className="field" style={{ marginTop: 12 }}>
                  <label>Файлы к решению (до {MAX_SOLUTION_IMAGES_PER_QUESTION})</label>
                  <input type="file" multiple accept={SOLUTION_FILE_ACCEPT} disabled={busy || (files[question.questionId]?.length ?? 0) >= MAX_SOLUTION_IMAGES_PER_QUESTION} onChange={(event) => { void upload(question.questionId, event.target.files); event.currentTarget.value = ""; }} />
                  <div className="muted">Изображения, Python, TXT, Excel, LibreOffice, PDF и ZIP до 10 МБ каждый.</div>
                </div>
              </>
            ) : <p>Ответ: {question.answer || "—"}</p>}
            <AttachmentGallery attachments={files[question.questionId] ?? []} onRemove={session.status === "READY" ? (attachmentId) => { void remove(question.questionId, attachmentId); } : undefined} />
          </div>
        ))}
        {session.status === "READY" && <button type="submit" disabled={busy}>{busy ? "Отправка…" : "Отправить контрольные задачи"}</button>}
      </form>
    </section>
  );
}
