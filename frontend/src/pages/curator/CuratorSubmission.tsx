import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../../api";
import { SubmissionDetails } from "../../types";
import { ErrorAlert, StatusBadge, formatDate } from "../../components/ui";
import AttachmentGallery from "../../components/AttachmentGallery";
import { attachmentsForQuestion } from "../../utils/studentAttempt";
import PageIntro from "../../components/PageIntro";

interface QuestionReview {
  questionId: number;
  curatorScore: string;
  curatorComment: string;
}

/** Проверка решения: ответы ученика, автопроверка, эталоны, итоговая оценка. */
export default function CuratorSubmission() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [details, setDetails] = useState<SubmissionDetails | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [comment, setComment] = useState("");
  const [status, setStatus] = useState("GRADED");
  const [busy, setBusy] = useState(false);
  const [questionReviews, setQuestionReviews] = useState<Map<number, QuestionReview>>(new Map());

  useEffect(() => {
    api<SubmissionDetails>(`/api/curator/submissions/${id}`)
      .then((d) => {
        setDetails(d);
        if (d.submission.curatorComment) setComment(d.submission.curatorComment);
        
        // Инициализировать оценки открытых вопросов
        const reviews = new Map<number, QuestionReview>();
        d.answers.forEach((a) => {
          if (a.questionType === "TEXT_OPEN") {
            reviews.set(a.questionId, {
              questionId: a.questionId,
              curatorScore: a.curatorScore != null ? String(a.curatorScore) : "",
              curatorComment: a.curatorComment || "",
            });
          }
        });
        setQuestionReviews(reviews);
      })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  function updateQuestionReview(questionId: number, field: "curatorScore" | "curatorComment", value: string, maxPoints?: number) {
    setQuestionReviews((prev) => {
      const updated = new Map(prev);
      const current = updated.get(questionId) || { questionId, curatorScore: "", curatorComment: "" };
      
      // Валидация баллов
      if (field === "curatorScore" && maxPoints !== undefined) {
        const numValue = Number(value);
        if (value !== "" && (isNaN(numValue) || numValue < 0 || numValue > maxPoints)) {
          return prev; // Не обновляем, если значение невалидно
        }
      }
      
      updated.set(questionId, { ...current, [field]: value });
      return updated;
    });
  }

  // Итоговая оценка = сумма всех набранных баллов
  const calculatedGrade = details
    ? details.submission.autoScore +
      Array.from(questionReviews.values()).reduce((sum, qr) => sum + (Number(qr.curatorScore) || 0), 0)
    : 0;

  const totalMaxScore = details
    ? details.submission.autoMaxScore +
      details.answers.filter((a) => a.questionType === "TEXT_OPEN").reduce((sum, a) => sum + a.maxPoints, 0)
    : 0;

  async function review(e: FormEvent) {
    e.preventDefault();
    setError(null);
    if (status === "GRADED" && Array.from(questionReviews.values()).some((qr) =>
      qr.curatorScore === null || qr.curatorScore === undefined || qr.curatorScore === "")) {
      setError("Для статуса «Оценено» укажите баллы за каждый открытый вопрос. Вернуть на доработку можно без итоговой оценки.");
      return;
    }
    setBusy(true);
    try {
      await api(`/api/curator/submissions/${id}/review`, {
        method: "POST",
        body: {
          status,
          comment,
          questionReviews: Array.from(questionReviews.values()).map((qr) => ({
            questionId: qr.questionId,
            curatorScore: qr.curatorScore !== null && qr.curatorScore !== undefined && qr.curatorScore !== "" ? Number(qr.curatorScore) : null,
            curatorComment: qr.curatorComment,
          })),
        },
      });
      navigate("/curator/assignments");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка");
    } finally {
      setBusy(false);
    }
  }

  if (error && !details) return <><h1>Решение</h1><ErrorAlert message={error} /></>;
  if (!details) return <div className="muted">Загрузка…</div>;

  const s = details.submission;

  return (
    <>
      <div className="back-link"><Link to="/curator/assignments">← К заданиям</Link></div>
      <PageIntro eyebrow="Проверка / работа ученика" title="Проверка решения" description="Сверьте ответы и оцените открытые вопросы перед сохранением результата." />
      <ErrorAlert message={error} />

      <div className="card">
        <div className="toolbar" style={{ marginBottom: 8 }}>
          <strong>Автопроверка: {s.autoScore} / {s.autoMaxScore} баллов</strong>
          <StatusBadge status={s.status} />
        </div>
        <div className="muted">Отправлено: {formatDate(s.submittedAt)}</div>
        {s.studentComment && <div className="muted">Комментарий ученика: {s.studentComment}</div>}
        {details.attachments.some((attachment) => attachment.questionId == null) && (
          <>
            <div style={{ marginTop: 12 }}><strong>Изображения без привязки к вопросу (старые решения)</strong></div>
            <AttachmentGallery attachments={details.attachments.filter((attachment) => attachment.questionId == null)} />
          </>
        )}
      </div>

      {details.answers.map((a, i) => {
        const isOpenQuestion = a.questionType === "TEXT_OPEN";
        const qReview = questionReviews.get(a.questionId);
        
        return (
          <div
            key={a.questionId}
            className={`question ${a.isCorrect === true ? "correct" : a.isCorrect === false ? "incorrect" : "pending"}`}
          >
            <div className="q-head">
              <span className="q-text">{i + 1}. {a.questionText}</span>
              {a.isCorrect === true && <span className="badge green">Верно · {a.score}/{a.maxPoints}</span>}
              {a.isCorrect === false && <span className="badge red">Неверно · 0/{a.maxPoints}</span>}
              {a.isCorrect === null && <span className="badge yellow">Открытый вопрос · до {a.maxPoints} б.</span>}
            </div>
            <div style={{ marginBottom: 8 }}>
              Ответ ученика: {
                a.answer 
                  ? <strong>
                      {a.questionType === "SINGLE_CHOICE" 
                        ? `вариант №${Number(a.answer) + 1}`
                        : a.questionType === "MULTIPLE_CHOICE"
                        ? `варианты №${a.answer.split(",").map(idx => Number(idx.trim()) + 1).join(", ")}`
                        : a.answer
                      }
                    </strong>
                  : <span className="muted">— нет ответа —</span>
              }
            </div>
            {attachmentsForQuestion(details.attachments, a.questionId).length > 0 && (
              <><div className="muted">Изображения к этому вопросу</div>
                <AttachmentGallery attachments={attachmentsForQuestion(details.attachments, a.questionId)} /></>
            )}
            {a.correctAnswer && a.questionType !== "TEXT_OPEN" && (
              <div className="muted" style={{ marginBottom: 8 }}>
                Эталон: {
                  a.questionType === "SINGLE_CHOICE" 
                    ? `вариант №${Number(a.correctAnswer) + 1}` 
                    : a.questionType === "MULTIPLE_CHOICE"
                    ? `варианты №${a.correctAnswer.split(",").map(idx => Number(idx.trim()) + 1).join(", ")}`
                    : a.correctAnswer
                }
              </div>
            )}
            
            {isOpenQuestion && qReview && !s.isCorrection && (s.status === "SUBMITTED" || s.status === "IN_REVIEW") && (
              <div style={{ marginTop: 12, padding: "12px 14px", background: "var(--surface-2)", borderRadius: "8px" }}>
                <div className="row" style={{ marginBottom: 0 }}>
                  <div className="field" style={{ flex: "0 0 140px", minWidth: 140, marginBottom: 8 }}>
                    <label style={{ fontSize: "12px" }}>Баллы (0–{a.maxPoints})</label>
                    <input
                      type="number"
                      min={0}
                      max={a.maxPoints}
                      step={1}
                      value={qReview.curatorScore}
                      onChange={(e) => updateQuestionReview(a.questionId, "curatorScore", e.target.value, a.maxPoints)}
                      placeholder="Не оценено"
                    />
                  </div>
                  <div className="field" style={{ marginBottom: 8 }}>
                    <label style={{ fontSize: "12px" }}>Комментарий куратора</label>
                    <input
                      value={qReview.curatorComment}
                      onChange={(e) => updateQuestionReview(a.questionId, "curatorComment", e.target.value)}
                      placeholder="Комментарий для ученика…"
                    />
                  </div>
                </div>
              </div>
            )}
          </div>
        );
      })}

      {s.isCorrection ? <div className="card">Это учебная работа над ошибками. Первоначальная оценка не меняется; проверьте контрольные задачи из списка назначений.</div> :
      (s.status === "GRADED" || s.status === "RETURNED" || !details.answers.some((answer) => answer.questionType === "TEXT_OPEN"))
        ? <div className="card">Результат зафиксирован. Дополнительная проверка этой работы не требуется.</div> : <>
      <h2>Баллы за проверенную часть</h2>
      <div className="card">
        <div style={{ padding: "14px 16px", background: "var(--surface-2)", borderRadius: "10px", marginBottom: 16 }}>
          <div style={{ fontSize: "28px", fontWeight: 800, marginBottom: 4 }}>
            {calculatedGrade} / {totalMaxScore} баллов
          </div>
          {Array.from(questionReviews.values()).some(qr => qr.curatorScore === "" || qr.curatorScore == null) &&
            <p className="muted">Не все открытые вопросы оценены. Итоговая оценка пока не назначена.</p>}
          <div className="muted" style={{ fontSize: "13px" }}>
            Автопроверка: {details?.submission.autoScore} б. + Куратор:{" "}
            {Array.from(questionReviews.values()).reduce((sum, qr) => sum + (Number(qr.curatorScore) || 0), 0)} б.
          </div>
        </div>

        <form onSubmit={review}>
          <div className="field">
            <label>Статус</label>
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="GRADED">Оценено</option>
              <option value="IN_REVIEW">На проверке</option>
              <option value="RETURNED">Вернуть на доработку</option>
            </select>
          </div>
          <div className="field">
            <label>Общий комментарий для ученика (необязательно)</label>
            <textarea rows={3} value={comment} onChange={(e) => setComment(e.target.value)} />
          </div>
          <button type="submit" disabled={busy} style={{ minWidth: "125px" }}>{busy ? "Сохранение…" : "Сохранить"}</button>
        </form>
      </div>
      </>}
    </>
  );
}
