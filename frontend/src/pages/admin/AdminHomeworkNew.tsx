import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import PageIntro from "../../components/PageIntro";
import { api, apiUpload } from "../../api";
import { Homework, QuestionFull, QuestionType, Topic } from "../../types";
import { ErrorAlert } from "../../components/ui";
import FilePicker from "../../components/FilePicker";
import QuestionAttachment from "../../components/QuestionAttachment";
import SearchSelect from "../../components/SearchSelect";

const QUESTION_FILE_ACCEPT = [
  "image/png", "image/jpeg", "image/webp", "image/gif",
  "video/mp4", "video/webm", "application/pdf",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  ".xls", ".xlsx", ".xlsm", ".xlsb", ".xlt", ".xltx", ".xltm", ".xla", ".xlam",
  ".csv", ".tsv", ".ods",
  ".doc", ".docx", ".docm", ".dot", ".dotx", ".dotm", ".rtf", ".odt", ".txt",
].join(",");

interface DraftQuestion {
  id?: number;
  type: QuestionType;
  text: string;
  options: string[];
  correctAnswer: string;
  points: number;
  file: File | null;
  existingFileUrl?: string | null;
  existingFileContentType?: string | null;
  keepExistingFile: boolean;
}

const TYPE_LABELS: Record<QuestionType, string> = {
  SINGLE_CHOICE: "Выбор варианта (автопроверка)",
  MULTIPLE_CHOICE: "Множественный выбор (автопроверка)",
  TEXT_AUTO: "Короткий ответ (автопроверка)",
  TEXT_OPEN: "Открытый вопрос (проверяет куратор)",
};

function newQuestion(type: QuestionType): DraftQuestion {
  return {
    type,
    text: "",
    options: type === "SINGLE_CHOICE" || type === "MULTIPLE_CHOICE" ? ["", ""] : [],
    correctAnswer: type === "SINGLE_CHOICE" ? "0" : type === "MULTIPLE_CHOICE" ? "" : "",
    points: 1,
    file: null,
    keepExistingFile: true,
  };
}

function AttachmentPreview({ file, questionNumber }: { file: File | null; questionNumber: number }) {
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);

  useEffect(() => {
    if (!file?.type.startsWith("image/")) {
      setPreviewUrl(null);
      return;
    }
    const url = URL.createObjectURL(file);
    setPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  if (!file || !previewUrl) return null;
  return (
    <QuestionAttachment
      url={previewUrl}
      contentType={file.type}
      alt={`Предпросмотр изображения к вопросу ${questionNumber}`}
      label="Так изображение увидит ученик"
    />
  );
}

export default function AdminHomeworkNew() {
  const { id, homeworkId } = useParams();
  const editing = Boolean(homeworkId);
  const navigate = useNavigate();
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [topicId, setTopicId] = useState("");
  const [maxAttempts, setMaxAttempts] = useState("");
  const [durationMinutes, setDurationMinutes] = useState("");
  const [expectedRevision, setExpectedRevision] = useState<number | null>(null);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [questions, setQuestions] = useState<DraftQuestion[]>([newQuestion("SINGLE_CHOICE")]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [loadingExisting, setLoadingExisting] = useState(Boolean(homeworkId));

  useEffect(() => {
    api<Topic[]>("/api/topics").then(setTopics).catch(console.error);
    if (!homeworkId || !id) return;
    Promise.all([
      api<Homework[]>(`/api/courses/${id}/homeworks`),
      api<QuestionFull[]>(`/api/admin/homeworks/${homeworkId}/questions`),
    ]).then(([homeworks, loadedQuestions]) => {
      const homework = homeworks.find((item) => item.id === Number(homeworkId));
      if (!homework) throw new Error("Домашнее задание не найдено");
      setTitle(homework.title);
      setDescription(homework.description);
      setDueDate(homework.dueDate?.slice(0, 10) ?? "");
      setTopicId(homework.topicId ? String(homework.topicId) : "");
      setMaxAttempts(homework.maxAttempts ? String(homework.maxAttempts) : "");
      setDurationMinutes(homework.durationMinutes ? String(homework.durationMinutes) : "");
      setExpectedRevision(homework.revision);
      setQuestions(loadedQuestions.map((question) => ({
        id: question.id,
        type: question.type,
        text: question.text,
        options: question.options,
        correctAnswer: question.correctAnswer,
        points: question.points,
        file: null,
        existingFileUrl: question.fileUrl,
        existingFileContentType: question.fileContentType,
        keepExistingFile: true,
      })));
    })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка загрузки"))
      .finally(() => setLoadingExisting(false));
  }, [homeworkId, id]);

  function updateQuestion(index: number, patch: Partial<DraftQuestion>) {
    setQuestions((qs) => qs.map((q, i) => (i === index ? { ...q, ...patch } : q)));
  }

  function updateOption(qIndex: number, oIndex: number, value: string) {
    setQuestions((qs) =>
      qs.map((q, i) =>
        i === qIndex ? { ...q, options: q.options.map((o, j) => (j === oIndex ? value : o)) } : q,
      ),
    );
  }

  function addOption(qIndex: number) {
    setQuestions((qs) => qs.map((q, i) => (i === qIndex ? { ...q, options: [...q.options, ""] } : q)));
  }

  function removeOption(qIndex: number, oIndex: number) {
    setQuestions((qs) =>
      qs.map((q, i) => {
        if (i !== qIndex) return q;
        const options = q.options.filter((_, j) => j !== oIndex);
        
        if (q.type === "SINGLE_CHOICE") {
          const correct = Number(q.correctAnswer);
          return {
            ...q,
            options,
            correctAnswer: String(correct >= options.length ? 0 : correct > oIndex ? correct - 1 : correct === oIndex ? 0 : correct),
          };
        } else if (q.type === "MULTIPLE_CHOICE") {
          // Для множественного выбора нужно обновить все индексы
          const selectedIndices = q.correctAnswer.split(",").map(s => s.trim()).filter(s => s !== "").map(Number);
          const newIndices = selectedIndices
            .filter(idx => idx !== oIndex)
            .map(idx => idx > oIndex ? idx - 1 : idx)
            .sort((a, b) => a - b);
          return {
            ...q,
            options,
            correctAnswer: newIndices.join(","),
          };
        } else {
          return { ...q, options };
        }
      }),
    );
  }

  function removeQuestion(index: number) {
    setQuestions((qs) => qs.filter((_, i) => i !== index));
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    if (loadingExisting) return;
    if (questions.length === 0) {
      setError("Добавьте хотя бы один вопрос");
      return;
    }
    // Валидация даты срока сдачи
    if (dueDate && !editing) {
      const selectedDate = new Date(`${dueDate}T23:59:59`);
      const now = new Date();
      if (selectedDate < now) {
        setError("Срок сдачи не может быть в прошлом");
        return;
      }
    }
    setBusy(true);
    try {
      const formData = new FormData();
      formData.append(
        "data",
        JSON.stringify({
          courseId: Number(id),
          expectedRevision: editing ? expectedRevision : null,
          title,
          description,
          dueDate: dueDate ? `${dueDate}T23:59:59` : null,
          topicId: topicId ? Number(topicId) : null,
          maxAttempts: maxAttempts ? Number(maxAttempts) : null,
          durationMinutes: durationMinutes ? Number(durationMinutes) : null,
          questions: questions.map((q) => ({
            id: q.id,
            type: q.type,
            text: q.text,
            options: q.options,
            correctAnswer: q.correctAnswer,
            points: q.points,
            keepExistingFile: q.keepExistingFile,
          })),
        })
      );
      // Добавляем файлы для каждого вопроса
      questions.forEach((q, index) => {
        if (q.file) {
          formData.append(`file_${index}`, q.file);
        }
      });

      await apiUpload(
        editing ? `/api/admin/homeworks/${homeworkId}` : "/api/admin/homeworks",
        formData,
        undefined,
        true,
        editing ? "PUT" : "POST",
      );
      navigate(`/admin/courses/${id}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div className="back-link"><Link to={`/admin/courses/${id}`}>← К курсу</Link></div>
      <PageIntro eyebrow="Администрирование / конструктор" title={editing ? "Редактирование задания" : "Новое домашнее задание"} description="Настройте условия, сроки и вопросы перед назначением ученикам." />
      <ErrorAlert message={error} />
      {loadingExisting && <div className="muted">Загрузка задания…</div>}

      <form onSubmit={submit}>
        <div className="card homework-settings">
          <h2>Параметры задания</h2>
          <div className="field">
            <label>Название</label>
            <input value={title} onChange={(e) => setTitle(e.target.value)} required />
          </div>
          <div className="field">
            <label>Описание / инструкции</label>
            <textarea rows={3} value={description} onChange={(e) => setDescription(e.target.value)} />
          </div>
          <div className="field" style={{ maxWidth: 220 }}>
            <label>Срок сдачи</label>
            <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
          </div>
        </div>
        <div className="card homework-settings">
          <h2>Доступ и условия</h2>
        <div className="field">
          <label>Тема / Раздел (опционально)</label>
          <SearchSelect
            options={topics.map((t) => ({
              value: String(t.id),
              label: t.name,
              hint: t.description || undefined,
            }))}
            value={topicId}
            onChange={setTopicId}
            placeholder="Выберите тему для классификации..."
          />
        </div>

        <div className="field">
          <label>Таймер на попытку, минут (опционально)</label>
          <input
            type="number"
            min="1"
            max="1440"
            value={durationMinutes}
            onChange={(e) => setDurationMinutes(e.target.value)}
            placeholder="Без таймера"
          />
          <p className="muted" style={{ marginTop: 4, fontSize: "14px" }}>
            Отсчёт начинается после нажатия «Начать работу» и не сбрасывается при перезагрузке.
          </p>
        </div>

        <div className="field">
          <label>Количество попыток (опционально)</label>
          <input
            type="number"
            min="1"
            value={maxAttempts}
            onChange={(e) => setMaxAttempts(e.target.value)}
            placeholder="Неограниченно"
          />
          <p className="muted" style={{ marginTop: 4, fontSize: "14px" }}>
            Оставьте пустым для неограниченного количества попыток
          </p>
        </div>
        </div>

        <h2>Вопросы</h2>
        {questions.map((q, qi) => (
          <div className="question" key={qi}>
            <div className="q-head">
              <span className="q-text">Вопрос {qi + 1}</span>
              <button type="button" className="danger small" onClick={() => removeQuestion(qi)}>
                Удалить
              </button>
            </div>
            <div className="row">
              <div className="field">
                <label>Тип</label>
                <select
                  value={q.type}
                  onChange={(e) => {
                    const type = e.target.value as QuestionType;
                    updateQuestion(qi, {
                      type,
                      options: type === "SINGLE_CHOICE" || type === "MULTIPLE_CHOICE" ? (q.options.length >= 2 ? q.options : ["", ""]) : [],
                      correctAnswer: type === "SINGLE_CHOICE" ? "0" : "",
                    });
                  }}
                >
                  {Object.entries(TYPE_LABELS).map(([value, label]) => (
                    <option key={value} value={value}>{label}</option>
                  ))}
                </select>
              </div>
              <div className="field" style={{ flex: "0 0 110px", minWidth: 110 }}>
                <label>Баллы</label>
                <input
                  type="number"
                  min={1}
                  value={q.points}
                  onChange={(e) => updateQuestion(qi, { points: Math.max(1, Number(e.target.value)) })}
                />
              </div>
            </div>
            <div className="field">
              <label>Текст вопроса</label>
              <textarea rows={2} value={q.text} onChange={(e) => updateQuestion(qi, { text: e.target.value })} required />
            </div>

            {q.type === "SINGLE_CHOICE" && (
              <div className="field">
                <label>Варианты (отметьте правильный)</label>
                {q.options.map((opt, oi) => (
                  <div key={oi} style={{ display: "flex", gap: 8, marginBottom: 7, alignItems: "center" }}>
                    <input
                      type="radio"
                      style={{ width: "auto" }}
                      name={`correct-${qi}`}
                      checked={q.correctAnswer === String(oi)}
                      onChange={() => updateQuestion(qi, { correctAnswer: String(oi) })}
                    />
                    <input
                      value={opt}
                      onChange={(e) => updateOption(qi, oi, e.target.value)}
                      placeholder={`Вариант ${oi + 1}`}
                      required
                    />
                    {q.options.length > 2 && (
                      <button type="button" className="secondary small" onClick={() => removeOption(qi, oi)}>✕</button>
                    )}
                  </div>
                ))}
                <button type="button" className="secondary small" onClick={() => addOption(qi)}>
                  + Вариант
                </button>
              </div>
            )}

            {q.type === "MULTIPLE_CHOICE" && (
              <div className="field">
                <label>Варианты (отметьте все правильные)</label>
                {q.options.map((opt, oi) => {
                  const selectedIndices = q.correctAnswer.split(",").map(s => s.trim()).filter(s => s !== "");
                  const isChecked = selectedIndices.includes(String(oi));
                  
                  return (
                    <div key={oi} style={{ display: "flex", gap: 8, marginBottom: 7, alignItems: "center" }}>
                      <input
                        type="checkbox"
                        style={{ width: "auto" }}
                        checked={isChecked}
                        onChange={(e) => {
                          let indices = selectedIndices.filter(idx => idx !== String(oi));
                          if (e.target.checked) {
                            indices.push(String(oi));
                          }
                          indices.sort((a, b) => Number(a) - Number(b));
                          updateQuestion(qi, { correctAnswer: indices.join(",") });
                        }}
                      />
                      <input
                        value={opt}
                        onChange={(e) => updateOption(qi, oi, e.target.value)}
                        placeholder={`Вариант ${oi + 1}`}
                        required
                      />
                      {q.options.length > 2 && (
                        <button type="button" className="secondary small" onClick={() => removeOption(qi, oi)}>✕</button>
                      )}
                    </div>
                  );
                })}
                <button type="button" className="secondary small" onClick={() => addOption(qi)}>
                  + Вариант
                </button>
              </div>
            )}

            {q.type === "TEXT_AUTO" && (
              <div className="field">
                <label>Эталонный ответ (сравнение без учёта регистра и лишних пробелов)</label>
                <input
                  value={q.correctAnswer}
                  onChange={(e) => updateQuestion(qi, { correctAnswer: e.target.value })}
                  required
                />
              </div>
            )}

            {q.type === "TEXT_OPEN" && (
              <div className="muted">Ответ ученика проверит куратор и учтёт его в итоговой оценке.</div>
            )}
            
            <div className="field">
              <label>Изображение или файл к вопросу (необязательно)</label>
              <FilePicker
                file={q.file}
                onChange={(file) => updateQuestion(qi, {
                  file,
                  keepExistingFile: file ? false : Boolean(q.existingFileUrl),
                })}
                accept={QUESTION_FILE_ACCEPT}
                hint="Изображения видны прямо в задании; поддерживаются также Excel, Word, TXT, CSV/TSV, PDF, PPTX и видео"
              />
              {q.existingFileUrl && q.keepExistingFile && !q.file && (
                <div style={{ marginTop: 10 }}>
                  <QuestionAttachment
                    url={q.existingFileUrl}
                    contentType={q.existingFileContentType}
                    alt={`Текущее вложение к вопросу ${qi + 1}`}
                    label="Текущее вложение"
                  />
                  <button
                    type="button"
                    className="secondary small"
                    onClick={() => updateQuestion(qi, { keepExistingFile: false })}
                  >
                    Убрать текущее вложение
                  </button>
                </div>
              )}
              <AttachmentPreview file={q.file} questionNumber={qi + 1} />
            </div>
          </div>
        ))}

        <div style={{ display: "flex", gap: 10, marginBottom: 24 }}>
          <button type="button" className="secondary" onClick={() => setQuestions((qs) => [...qs, newQuestion("SINGLE_CHOICE")])}>
            + Добавить вопрос
          </button>
          <button type="submit" disabled={busy || loadingExisting} style={{ minWidth: "175px" }}>{busy ? "Сохранение…" : editing ? "Сохранить изменения" : "Сохранить задание"}</button>
        </div>
      </form>
    </>
  );
}
