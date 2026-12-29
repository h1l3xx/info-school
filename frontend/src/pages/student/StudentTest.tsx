import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import PageIntro from "../../components/PageIntro";
import { ApiError, api, apiUpload } from "../../api";
import { Attachment, AttemptAvailability, AttemptState, ControlSession, DraftSaved, HomeworkDetails, SolutionVideo, Submission, SubmissionDetails } from "../../types";
import { Empty, ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import QuestionAttachment from "../../components/QuestionAttachment";
import AttachmentGallery from "../../components/AttachmentGallery";
import StudentControlPanel from "../../components/StudentControlPanel";
import ConfirmSubmitDialog from "../../components/ConfirmSubmitDialog";
import { MAX_SOLUTION_IMAGES_PER_QUESTION, SOLUTION_FILE_ACCEPT, StoredDraft, attachmentsForQuestion, formatRemaining, localDraftKey, readLocalDraft, secondsUntil, shouldRestoreLocalDraft, validateSolutionAttachment } from "../../utils/studentAttempt";

function displayAnswer(type: string, answer: string): string {
  if (type === "SINGLE_CHOICE") return `вариант №${Number(answer) + 1}`;
  if (type === "MULTIPLE_CHOICE") {
    return `варианты №${answer.split(",").map((value) => Number(value.trim()) + 1).join(", ")}`;
  }
  return answer;
}

function SolutionVideoPanel({ video, homework }: { video: SolutionVideo; homework: HomeworkDetails }) {
  const player = useRef<HTMLVideoElement>(null);
  function seek(seconds: number) {
    if (!player.current) return;
    player.current.currentTime = seconds;
    void player.current.play();
  }
  return (
    <div className="card">
      <h2 style={{ marginTop: 0 }}>Видеоразбор ДЗ</h2>
      <p className="muted">Используйте разбор, чтобы понять ошибку. Первоначальная оценка не меняется после просмотра.</p>
      <video ref={player} controls src={video.url} style={{ width: "100%", maxWidth: 800 }} />
      <div className="toolbar" style={{ marginTop: 12 }}>
        {homework.questions.map((question, index) => {
          const seconds = video.startSecondsByQuestion[question.id];
          return seconds == null ? null : (
            <button key={question.id} type="button" className="secondary small" onClick={() => seek(seconds)}>
              Вопрос {index + 1} · {Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, "0")}
            </button>
          );
        })}
      </div>
    </div>
  );
}

/** Прохождение теста, серверный черновик, таймер и история попыток. */
export default function StudentTest() {
  const { id = "" } = useParams();
  const [homework, setHomework] = useState<HomeworkDetails | null>(null);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [solutionVideo, setSolutionVideo] = useState<SolutionVideo | null>(null);
  const [control, setControl] = useState<ControlSession | null>(null);
  const [attempt, setAttempt] = useState<AttemptState | null>(null);
  const [availability, setAvailability] = useState<AttemptAvailability | null>(null);
  const [answers, setAnswers] = useState<Record<number, string>>({});
  const [comment, setComment] = useState("");
  const [result, setResult] = useState<SubmissionDetails | null>(null);
  const [viewing, setViewing] = useState<SubmissionDetails | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saveState, setSaveState] = useState<"idle" | "saving" | "saved" | "error">("idle");
  const [saveError, setSaveError] = useState<string | null>(null);
  const [remainingSeconds, setRemainingSeconds] = useState<number | null>(null);
  const [uploading, setUploading] = useState(false);
  const [confirmSubmission, setConfirmSubmission] = useState(false);
  const autoSubmitStarted = useRef(false);
  const submitting = useRef(false);
  const saveVersion = useRef(0);
  const deadlineMillis = useRef<number | null>(null);

  const applyAttempt = useCallback((state: AttemptState, hw: HomeworkDetails) => {
    const serverAnswers = Object.fromEntries(state.answers.map((answer) => [answer.questionId, answer.answer]));
    const local = readLocalDraft(localStorage, id, hw.revision);
    const useLocal = (state.remainingSeconds == null || state.remainingSeconds > 0)
      && shouldRestoreLocalDraft(local, state.updatedAt);
    setAttempt(state);
    setAnswers(useLocal ? local.answers : serverAnswers);
    setComment(useLocal ? local.comment : state.comment);
    setRemainingSeconds(state.remainingSeconds);
    deadlineMillis.current = state.remainingSeconds == null ? null : Date.now() + state.remainingSeconds * 1000;
    saveVersion.current = state.saveVersion;
    autoSubmitStarted.current = false;
  }, [id]);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [hw, subs, existingDraft, nextAvailability] = await Promise.all([
        api<HomeworkDetails>(`/api/student/assignments/${id}/homework`),
        api<Submission[]>(`/api/student/assignments/${id}/submissions`),
        api<AttemptState | undefined>(`/api/student/assignments/${id}/draft`),
        api<AttemptAvailability>(`/api/student/assignments/${id}/attempt/availability`),
      ]);
      setHomework(hw);
      setSubmissions(subs);
      if (subs.length > 0) {
        const video = await api<SolutionVideo>(`/api/student/assignments/${id}/solution-video`).catch((cause) => {
          if (cause instanceof ApiError && cause.status === 404) return null;
          throw cause;
        });
        setSolutionVideo(video);
        const controlSession = await api<ControlSession>(`/api/student/assignments/${id}/control`).catch((cause) => {
          if (cause instanceof ApiError && cause.status === 404) return null;
          throw cause;
        });
        setControl(controlSession);
      } else {
        setSolutionVideo(null);
        setControl(null);
      }
      setAvailability(nextAvailability);
      const pending = subs.some((submission) => submission.status === "SUBMITTED" || submission.status === "IN_REVIEW");
      let activeDraft = existingDraft;
      if (!activeDraft && subs.length === 0 && hw.durationMinutes == null && !pending && nextAvailability.canStart) {
        activeDraft = await api<AttemptState>(`/api/student/assignments/${id}/attempt/start`, { method: "POST" });
      }
      if (activeDraft) {
        const currentHomework = activeDraft.homeworkRevision === hw.revision
          ? hw : await api<HomeworkDetails>(`/api/student/assignments/${id}/homework`);
        if (currentHomework !== hw) setHomework(currentHomework);
        applyAttempt(activeDraft, currentHomework);
      }
      else {
        setAttempt(null);
        setRemainingSeconds(null);
        deadlineMillis.current = null;
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки");
    } finally {
      setLoading(false);
    }
  }, [id, applyAttempt]);

  useEffect(() => {
    void load();
  }, [load]);

  const answerPayload = useCallback(() => (
    homework?.questions.map((question) => ({
      questionId: question.id,
      answer: answers[question.id] ?? "",
    })) ?? []
  ), [homework, answers]);

  // Мгновенная локальная страховка + отложенное серверное автосохранение.
  useEffect(() => {
    if (!attempt || !homework) return;
    const local: StoredDraft = {
      revision: homework.revision,
      answers,
      comment,
      savedAt: new Date().toISOString(),
    };
    let localSaved = true;
    try {
      localStorage.setItem(localDraftKey(id, homework.revision), JSON.stringify(local));
    } catch {
      localSaved = false;
    }
    setSaveState("saving");
    setSaveError(null);
    const delay = deadlineMillis.current != null && secondsUntil(deadlineMillis.current, Date.now()) <= 10 ? 0 : 700;
    const timeout = window.setTimeout(async () => {
      const requestVersion = saveVersion.current + 1;
      saveVersion.current = requestVersion;
      try {
        const saved = await api<DraftSaved>(`/api/student/assignments/${id}/draft`, {
          method: "PUT",
          body: { revision: homework.revision, saveVersion: requestVersion, answers: answerPayload(), comment },
        });
        setAttempt((current) => current ? {
          ...current,
          updatedAt: saved.updatedAt,
          saveVersion: Math.max(current.saveVersion, saved.saveVersion),
        } : current);
        if (saved.saveVersion === saveVersion.current) setSaveState("saved");
      } catch {
        if (requestVersion === saveVersion.current) {
          setSaveState("error");
          setSaveError(localSaved
            ? "Нет связи — локальная копия сохранена в браузере"
            : "Не удалось сохранить черновик. Проверьте соединение и свободное место в браузере");
        }
      }
    }, delay);
    return () => window.clearTimeout(timeout);
  }, [answers, comment, attempt?.assignmentId, homework, id, answerPayload]);

  useEffect(() => {
    if (deadlineMillis.current == null) return;
    const interval = window.setInterval(() => {
      const deadline = deadlineMillis.current;
      setRemainingSeconds(deadline == null ? null : secondsUntil(deadline, Date.now()));
    }, 250);
    return () => window.clearInterval(interval);
  }, [attempt?.assignmentId]);

  async function beginAttempt() {
    if (!homework) return;
    setBusy(true);
    setError(null);
    try {
      const state = await api<AttemptState>(`/api/student/assignments/${id}/attempt/start`, { method: "POST" });
      const currentHomework = state.homeworkRevision === homework.revision
        ? homework : await api<HomeworkDetails>(`/api/student/assignments/${id}/homework`);
      if (currentHomework !== homework) setHomework(currentHomework);
      applyAttempt(state, currentHomework);
      setResult(null);
      setViewing(null);
      setAvailability({ canStart: true, isCorrection: state.isCorrection, reasonCode: null, reason: null });
    } catch (e) {
      setError(e instanceof Error ? e.message : "Не удалось начать работу");
    } finally {
      setBusy(false);
    }
  }

  const sendSubmission = useCallback(async () => {
    if (!homework || submitting.current) return;
    submitting.current = true;
    setConfirmSubmission(false);
    setError(null);
    setBusy(true);
    try {
      // Flush the latest keystroke before submitting. A lower-version debounce
      // request arriving later cannot overwrite this snapshot on the server.
      if (attempt && (deadlineMillis.current == null || secondsUntil(deadlineMillis.current, Date.now()) > 0)) {
        const requestVersion = ++saveVersion.current;
        try {
          await api<DraftSaved>(`/api/student/assignments/${id}/draft`, {
            method: "PUT",
            body: { revision: homework.revision, saveVersion: requestVersion, answers: answerPayload(), comment },
          });
        } catch {
          // Submission still gets the current form if time remains; after expiry
          // the server deliberately uses only the last saved draft.
        }
      }
      const response = await api<SubmissionDetails>(`/api/student/assignments/${id}/submissions`, {
        method: "POST",
        body: { comment, answers: answerPayload() },
      });
      localStorage.removeItem(localDraftKey(id, homework.revision));
      setResult(response);
      setViewing(null);
      setAttempt(null);
      setAnswers({});
      setComment("");
      setRemainingSeconds(null);
      deadlineMillis.current = null;
      await load();
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        // The background worker may already have submitted the expired attempt.
        // Refreshing shows that result instead of leaving an unusable form.
        await load();
      }
      setError(e instanceof Error ? e.message : "Ошибка отправки");
    } finally {
      submitting.current = false;
      setBusy(false);
    }
  }, [homework, id, comment, answerPayload, load, attempt]);

  useEffect(() => {
    if (remainingSeconds !== 0 || !attempt || autoSubmitStarted.current) return;
    autoSubmitStarted.current = true;
    void sendSubmission();
  }, [remainingSeconds, attempt, sendSubmission]);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!busy && !uploading) setConfirmSubmission(true);
  }

  async function uploadAttachments(questionId: number, files: FileList | null) {
    if (!files || !attempt) return;
    const available = MAX_SOLUTION_IMAGES_PER_QUESTION - attachmentsForQuestion(attempt.attachments, questionId).length;
    if (files.length > available || available <= 0) {
      setError(`К одному вопросу можно прикрепить не более ${MAX_SOLUTION_IMAGES_PER_QUESTION} файлов`);
      return;
    }
    setUploading(true);
    setError(null);
    try {
      for (const file of Array.from(files)) {
        const validationError = validateSolutionAttachment(file);
        if (validationError) throw new Error(validationError);
        const form = new FormData();
        form.append("file", file);
        const attachment = await apiUpload<Attachment>(`/api/student/assignments/${id}/questions/${questionId}/attachments`, form);
        setAttempt((current) => current ? {
          ...current,
          attachments: [...current.attachments, attachment],
        } : current);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки файла");
    } finally {
      setUploading(false);
    }
  }

  async function removeAttachment(attachmentId: number) {
    try {
      await api(`/api/student/assignments/${id}/attachments/${attachmentId}`, { method: "DELETE" });
      setAttempt((current) => current ? {
        ...current,
        attachments: current.attachments.filter((attachment) => attachment.id !== attachmentId),
      } : current);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка удаления изображения");
    }
  }

  async function viewSubmission(submissionId: number) {
    try {
      setViewing(await api<SubmissionDetails>(`/api/student/submissions/${submissionId}`));
      setResult(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  if (loading && !homework) return <div className="muted">Загрузка…</div>;
  if (error && !homework) return <><h1>Задание</h1><ErrorAlert message={error} /></>;
  if (!homework) return null;

  const shown = result ?? viewing;
  const hasPendingSubmission = submissions.some(
    (submission) => submission.status === "SUBMITTED" || submission.status === "IN_REVIEW",
  );
  const latestSubmissionId = submissions.length > 0 ? submissions[submissions.length - 1].id : null;

  return (
    <>
      <div className="back-link"><Link to="/student/assignments">← Все задания</Link></div>
      <PageIntro eyebrow={`Практика / ДЗ №${homework.number}`} title={homework.title} description={homework.description || "Выполните задания и отправьте решение на проверку."} />
      <div className="assignment-context">
        {homework.dueDate && <span>Срок сдачи: <strong>{formatDate(homework.dueDate)}</strong></span>}
        {homework.durationMinutes && !attempt && <span>Время на попытку: <strong>{homework.durationMinutes} мин.</strong></span>}
        <span>Вопросов: <strong>{homework.questions.length}</strong></span>
      </div>
      <ErrorAlert message={error} />
      {control && <StudentControlPanel session={control} onRefresh={load} />}
      {solutionVideo && (availability?.isCorrection || attempt?.isCorrection) && (
        <SolutionVideoPanel video={solutionVideo} homework={homework} />
      )}

      {shown ? (
        <>
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 8 }}>
              <strong>{shown.submission.isCorrection ? "РНО: ответы исправлены, исходная оценка сохранена" : `Результат автопроверки: ${shown.submission.autoScore} / ${shown.submission.autoMaxScore} баллов`}</strong>
              <StatusBadge status={shown.submission.status} />
            </div>
            {shown.submission.grade != null && <div>Итоговая оценка: <strong>{shown.submission.grade}</strong></div>}
            {shown.submission.curatorComment && <div className="muted">Комментарий куратора: {shown.submission.curatorComment}</div>}
            {shown.attachments.some((attachment) => attachment.questionId == null) && (
              <><div className="muted">Изображения без привязки к вопросу (старые решения)</div>
                <AttachmentGallery attachments={shown.attachments.filter((attachment) => attachment.questionId == null)} /></>
            )}
          </div>
          {shown.answers.map((answer, index) => (
            <div key={answer.questionId} className={`question ${answer.isCorrect === true ? "correct" : answer.isCorrect === false ? "incorrect" : "pending"}`}>
              <div className="q-head">
                <span className="q-text">{index + 1}. {answer.questionText}</span>
                {answer.isCorrect === true && <span className="badge green">Верно · {answer.score}/{answer.maxPoints}</span>}
                {answer.isCorrect === false && <span className="badge red">Неверно · 0/{answer.maxPoints}</span>}
                {answer.isCorrect === null && <span className="badge gray">{answer.curatorScore == null ? "Проверит куратор" : `${answer.curatorScore}/${answer.maxPoints}`}</span>}
              </div>
              <div>Ваш ответ: {answer.answer ? displayAnswer(answer.questionType, answer.answer) : <span className="muted">— нет ответа —</span>}</div>
              <AttachmentGallery attachments={attachmentsForQuestion(shown.attachments, answer.questionId)} />
              {answer.curatorComment && <div className="muted">Комментарий: {answer.curatorComment}</div>}
            </div>
          ))}
          {availability?.canStart && availability.isCorrection && shown.submission.id === latestSubmissionId && (
            <div className="card" style={{ textAlign: "center" }}>
              <strong>Работа над ошибками доступна</strong>
              <p className="muted">Предыдущие ответы уже перенесены — исправьте ошибки и отправьте работу повторно.</p>
              <button onClick={beginAttempt} disabled={busy}>{busy ? "Запуск…" : "Выполнить работу над ошибками"}</button>
            </div>
          )}
          <button className="secondary" onClick={() => { setResult(null); setViewing(null); }}>
            Назад к заданию
          </button>
        </>
      ) : (
        <>
          {submissions.length > 0 && (
            <>
              <h2>Мои попытки</h2>
              <div className="card" style={{ padding: 0 }}>
                <div className="table-wrapper">
                  <table>
                    <thead><tr><th>Отправлено</th><th>Автопроверка</th><th>Статус</th><th>Оценка</th><th></th></tr></thead>
                    <tbody>
                      {submissions.map((submission) => (
                        <tr key={submission.id}>
                          <td>{formatDate(submission.submittedAt)}</td>
                          <td>{submission.autoScore}/{submission.autoMaxScore}</td>
                          <td><StatusBadge status={submission.status} /></td>
                          <td>{submission.grade ?? "—"}{submission.isCorrection && <div className="muted">Работа над ошибками</div>}</td>
                          <td style={{ textAlign: "right" }}>
                            <button className="secondary small" onClick={() => viewSubmission(submission.id)}>Подробнее</button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </>
          )}

          {hasPendingSubmission ? (
            <div className="card" style={{ textAlign: "center", padding: 32 }}>
              <div style={{ fontSize: 16, marginBottom: 8 }}>У вас есть отправленное решение на проверке</div>
              <div className="muted">Дождитесь проверки куратора.</div>
            </div>
          ) : !attempt && availability?.canStart ? (
            <div className="card" style={{ textAlign: "center", padding: 32 }}>
              <h2 style={{ marginTop: 0 }}>
                {availability.isCorrection ? "Работа над ошибками" : homework.durationMinutes ? "Работа с таймером" : "Новая попытка"}
              </h2>
              {availability.isCorrection && <p>Предыдущие ответы будут перенесены в форму. Исправьте ошибки и отправьте решение повторно.</p>}
              {homework.durationMinutes && (
                <p>После начала у вас будет {homework.durationMinutes} минут. Таймер не остановится при закрытии страницы.</p>
              )}
              <button onClick={beginAttempt} disabled={busy}>
                {busy ? "Запуск…" : availability.isCorrection ? "Выполнить работу над ошибками" : "Начать работу"}
              </button>
            </div>
          ) : !attempt ? (
            <div className="card" style={{ textAlign: "center", padding: 32 }}>
              <strong>{availability?.reason ?? "Новая попытка сейчас недоступна"}</strong>
              {availability?.reasonCode === "DEADLINE_PASSED" && (
                <p className="muted">Если срок нужно продлить, обратитесь к своему куратору.</p>
              )}
            </div>
          ) : (
            <>
              <div className="card timer-panel">
                <div>
                  <strong>
                    {attempt.isCorrection ? "Работа над ошибками" : remainingSeconds == null ? "Работа без таймера" : "До автоматической отправки"}
                  </strong>
                  <div className="muted">
                    {saveState === "saving" && "Сохраняем…"}
                    {saveState === "saved" && "Все изменения сохранены"}
                    {saveState === "error" && saveError}
                  </div>
                </div>
                {remainingSeconds != null && <div className="timer-value">{formatRemaining(remainingSeconds)}</div>}
              </div>
              <form onSubmit={submit} onKeyDown={(event) => {
                if (event.key === "Enter" && event.target instanceof HTMLInputElement && event.target.type === "text") {
                  event.preventDefault();
                }
              }}>
                {homework.questions.length === 0 ? <div className="card"><Empty text="В задании нет вопросов" /></div> : homework.questions.map((question, index) => (
                  <div className="question" key={question.id}>
                    <div className="q-head"><span className="q-text">{index + 1}. {question.text}</span><span className="muted">{question.points} б.</span></div>
                    {question.fileUrl && <QuestionAttachment url={question.fileUrl} contentType={question.fileContentType} alt={`Иллюстрация к вопросу ${index + 1}`} />}
                    {question.type === "SINGLE_CHOICE" ? question.options.map((option, optionIndex) => (
                      <label key={optionIndex} className={`option ${answers[question.id] === String(optionIndex) ? "selected" : ""}`}>
                        <input type="radio" name={`q-${question.id}`} checked={answers[question.id] === String(optionIndex)} onChange={() => setAnswers((current) => ({ ...current, [question.id]: String(optionIndex) }))} />
                        {option}
                      </label>
                    )) : question.type === "MULTIPLE_CHOICE" ? question.options.map((option, optionIndex) => {
                      const selected = (answers[question.id] || "").split(",").filter(Boolean);
                      const checked = selected.includes(String(optionIndex));
                      return (
                        <label key={optionIndex} className={`option ${checked ? "selected" : ""}`}>
                          <input type="checkbox" checked={checked} onChange={(event) => {
                            const next = selected.filter((value) => value !== String(optionIndex));
                            if (event.target.checked) next.push(String(optionIndex));
                            next.sort((a, b) => Number(a) - Number(b));
                            setAnswers((current) => ({ ...current, [question.id]: next.join(",") }));
                          }} />
                          {option}
                        </label>
                      );
                    }) : question.type === "TEXT_AUTO" ? (
                      <input placeholder="Краткий ответ" value={answers[question.id] ?? ""} onChange={(event) => setAnswers((current) => ({ ...current, [question.id]: event.target.value }))} />
                    ) : (
                      <textarea rows={4} placeholder="Развёрнутый ответ" value={answers[question.id] ?? ""} onChange={(event) => setAnswers((current) => ({ ...current, [question.id]: event.target.value }))} />
                    )}
                    <div className="field" style={{ marginTop: 12 }}>
                      <label>Файлы к вопросу (до {MAX_SOLUTION_IMAGES_PER_QUESTION})</label>
                      <input
                        type="file"
                        multiple
                        accept={SOLUTION_FILE_ACCEPT}
                        disabled={uploading || attachmentsForQuestion(attempt.attachments, question.id).length >= MAX_SOLUTION_IMAGES_PER_QUESTION}
                        onChange={(event) => { void uploadAttachments(question.id, event.target.files); event.currentTarget.value = ""; }}
                      />
                      <div className="muted">Изображения, Python, TXT, Excel, LibreOffice, PDF и ZIP до 10 МБ каждый. Файлы сохраняются сразу.</div>
                      <AttachmentGallery attachments={attachmentsForQuestion(attempt.attachments, question.id)} onRemove={removeAttachment} />
                    </div>
                  </div>
                ))}
                <div className="card">
                  <div className="field">
                    <label>Комментарий к решению (необязательно)</label>
                    <textarea rows={2} value={comment} onChange={(event) => setComment(event.target.value)} />
                  </div>
                  <button type="submit" disabled={busy || uploading || homework.questions.length === 0}>
                    {busy ? "Отправка…" : attempt.isCorrection ? "Отправить исправления" : "Отправить решение"}
                  </button>
                </div>
              </form>
            </>
          )}
        </>
      )}
      <ConfirmSubmitDialog
        open={confirmSubmission && attempt != null}
        busy={busy}
        title="Вы действительно хотите сдать работу?"
        description="Проверьте ответы и прикреплённые файлы. После подтверждения эта попытка завершится."
        confirmLabel={attempt?.isCorrection ? "Отправить исправления" : "Сдать работу"}
        onCancel={() => setConfirmSubmission(false)}
        onConfirm={() => { void sendSubmission(); }}
      />
    </>
  );
}
