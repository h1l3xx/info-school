import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import PageIntro from "../../components/PageIntro";
import { ApiError, api, apiUpload } from "../../api";
import { BankTaskFull, BankTaskOption, Homework, QuestionFull, QuestionType, SolutionVideo, Topic } from "../../types";
import { ErrorAlert } from "../../components/ui";
import FilePicker from "../../components/FilePicker";
import QuestionAttachment from "../../components/QuestionAttachment";
import SearchSelect from "../../components/SearchSelect";

const QUESTION_FILE_ACCEPT = [
  "image/png", "image/jpeg", "image/webp", "image/gif",
  "video/mp4", "video/webm", "application/pdf",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  ".xls", ".xlsx", ".xlsm", ".xlsb", ".xlt", ".xltx", ".xltm", ".xla", ".xlam",
  ".csv", ".tsv", ".ods", ".odp",
  ".doc", ".docx", ".docm", ".dot", ".dotx", ".dotm", ".rtf", ".odt", ".txt", ".py",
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
  solutionTimecode: string;
  analogText: string;
  analogSource: "MANUAL" | "BANK_TASK";
  analogBankTaskId: number | null;
  analogExpectedAnswer: string;
  analogFile: File | null;
  existingAnalogFileUrl?: string | null;
  existingAnalogFileContentType?: string | null;
  keepExistingAnalogFile: boolean;
}

function formatTimecode(seconds: number | null | undefined): string {
  if (seconds == null) return "";
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;
}

function parseTimecode(value: string): number | null | undefined {
  if (!value.trim()) return null;
  const match = /^(\d+):([0-5]\d)$/.exec(value.trim());
  return match ? Number(match[1]) * 60 + Number(match[2]) : undefined;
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
    solutionTimecode: "",
    analogText: "",
    analogSource: "MANUAL",
    analogBankTaskId: null,
    analogExpectedAnswer: "",
    analogFile: null,
    keepExistingAnalogFile: true,
  };
}

function AnalogBankPicker({ selectedId, preview, onSelect }: {
  selectedId: number | null;
  preview: string;
  onSelect: (task: BankTaskFull) => void;
}) {
  const [query, setQuery] = useState("");
  const [options, setOptions] = useState<BankTaskOption[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setLoading(true);
      api<BankTaskOption[]>(`/api/admin/task-bank/control-options?q=${encodeURIComponent(query)}`)
        .then(setOptions)
        .catch((cause) => setError(cause instanceof Error ? cause.message : "Ошибка поиска"))
        .finally(() => setLoading(false));
    }, 250);
    return () => window.clearTimeout(timer);
  }, [query]);

  async function select(taskId: number) {
    try {
      setError(null);
      onSelect(await api<BankTaskFull>(`/api/admin/task-bank/${taskId}`));
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось выбрать задачу");
    }
  }

  return <div className="field">
    <label>Задача из закрытого банка</label>
    <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Поиск по ID или условию" />
    {loading && <span className="muted">Поиск…</span>}
    {error && <span className="error-text">{error}</span>}
    <div style={{ maxHeight: 220, overflowY: "auto" }}>
      {options.map((task) => <button key={task.id} type="button" className="secondary small" style={{ display: "block", width: "100%", textAlign: "left", marginTop: 6 }} onClick={() => void select(task.id)}>
        #{task.id} · {task.exam === "EGE" ? "ЕГЭ" : "ОГЭ"} №{task.taskNumber}{task.topicName ? ` · ${task.topicName}` : ""} — {task.text}
      </button>)}
    </div>
    {selectedId && <div className="question"><strong>Выбрана задача #{selectedId}</strong><p style={{ whiteSpace: "pre-wrap" }}>{preview}</p></div>}
    <p className="muted">Условие и файл сохранятся в версии ДЗ. Изменения задачи в банке позже не поменяют выданную работу.</p>
  </div>;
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
  const [solutionVideo, setSolutionVideo] = useState<File | null>(null);
  const [existingVideoUrl, setExistingVideoUrl] = useState<string | null>(null);
  const [keepExistingVideo, setKeepExistingVideo] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [loadingExisting, setLoadingExisting] = useState(Boolean(homeworkId));

  useEffect(() => {
    api<Topic[]>("/api/topics").then(setTopics).catch(console.error);
    if (!homeworkId || !id) return;
    Promise.all([
      api<Homework[]>(`/api/courses/${id}/homeworks`),
      api<QuestionFull[]>(`/api/admin/homeworks/${homeworkId}/questions`),
      api<SolutionVideo>(`/api/admin/homeworks/${homeworkId}/solution-video`).catch((error) => {
        if (error instanceof ApiError && error.status === 404) return null;
        throw error;
      }),
    ]).then(([homeworks, loadedQuestions, video]) => {
      const homework = homeworks.find((item) => item.id === Number(homeworkId));
      if (!homework) throw new Error("Домашнее задание не найдено");
      setTitle(homework.title);
      setDescription(homework.description);
      setDueDate(homework.dueDate?.slice(0, 10) ?? "");
      setTopicId(homework.topicId ? String(homework.topicId) : "");
      setMaxAttempts(homework.maxAttempts ? String(homework.maxAttempts) : "");
      setDurationMinutes(homework.durationMinutes ? String(homework.durationMinutes) : "");
      setExpectedRevision(homework.revision);
      setExistingVideoUrl(video?.url ?? null);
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
        solutionTimecode: formatTimecode(question.solutionStartSeconds),
        analogText: question.analogText ?? "",
        analogSource: question.analogSource ?? "MANUAL",
        analogBankTaskId: question.analogBankTaskId ?? null,
        analogExpectedAnswer: question.analogExpectedAnswer ?? "",
        analogFile: null,
        existingAnalogFileUrl: question.analogFileUrl,
        existingAnalogFileContentType: question.analogFileContentType,
        keepExistingAnalogFile: true,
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
    const starts = questions.map((question) => parseTimecode(question.solutionTimecode));
    if (starts.some((value) => value === undefined)) {
      setError("Тайм-код укажите в формате минуты:секунды, например 12:34");
      return;
    }
    if (questions.some((question) => question.analogSource === "BANK_TASK" && !question.analogBankTaskId)) {
      setError("Выберите задачу из закрытого банка для каждого такого аналога");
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
          keepExistingSolutionVideo: keepExistingVideo,
          questions: questions.map((q, index) => ({
            id: q.id,
            type: q.type,
            text: q.text,
            options: q.options,
            correctAnswer: q.correctAnswer,
            points: q.points,
            keepExistingFile: q.keepExistingFile,
            solutionStartSeconds: starts[index],
            analogText: q.analogText,
            analogSource: q.analogSource,
            analogBankTaskId: q.analogBankTaskId,
            analogExpectedAnswer: q.analogSource === "MANUAL" ? q.analogExpectedAnswer : "",
            keepExistingAnalogFile: q.keepExistingAnalogFile,
          })),
        })
      );
      // Добавляем файлы для каждого вопроса
      questions.forEach((q, index) => {
        if (q.file) {
          formData.append(`file_${index}`, q.file);
        }
        if (q.analogSource === "MANUAL" && q.analogFile) formData.append(`analog_file_${index}`, q.analogFile);
      });
      if (solutionVideo) formData.append("solution_video", solutionVideo);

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

        <div className="card homework-settings">
          <h2>Видеоразбор</h2>
          <p className="muted">Загрузите одно видео на всё ДЗ. У каждого вопроса ниже можно указать начало его решения. Ученику разбор откроется после первой сдачи во время работы над ошибками.</p>
          <FilePicker
            file={solutionVideo}
            onChange={(file) => {
              setSolutionVideo(file);
              setKeepExistingVideo(file ? false : Boolean(existingVideoUrl));
            }}
            accept="video/mp4,video/webm"
            hint="MP4 или WebM"
          />
          {existingVideoUrl && keepExistingVideo && !solutionVideo && (
            <div style={{ marginTop: 12 }}>
              <video controls src={existingVideoUrl} style={{ width: "100%", maxWidth: 560 }} />
              <div><button type="button" className="secondary small" onClick={() => setKeepExistingVideo(false)}>Убрать текущий разбор</button></div>
            </div>
          )}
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
            <div className="field" style={{ maxWidth: 180 }}>
              <label>Тайм-код разбора</label>
              <input value={q.solutionTimecode} onChange={(e) => updateQuestion(qi, { solutionTimecode: e.target.value })} placeholder="12:34" inputMode="numeric" />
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
            <div className="field">
              <label>Источник контрольного аналога</label>
              <select value={q.analogSource} onChange={(event) => updateQuestion(qi, {
                analogSource: event.target.value as DraftQuestion["analogSource"],
                analogBankTaskId: null, analogText: "", analogExpectedAnswer: "",
                analogFile: null, existingAnalogFileUrl: null, existingAnalogFileContentType: null,
                keepExistingAnalogFile: false,
              })}>
                <option value="MANUAL">Ввести вручную</option>
                <option value="BANK_TASK">Выбрать из закрытого банка</option>
              </select>
              <p className="muted">Контрольный аналог появится после РНО. Решение проверит куратор.</p>
            </div>
            {q.analogSource === "BANK_TASK" ? <AnalogBankPicker selectedId={q.analogBankTaskId} preview={q.analogText} onSelect={(task) => updateQuestion(qi, {
              analogBankTaskId: task.task.id,
              analogText: task.task.text,
              analogExpectedAnswer: task.correctAnswer,
              existingAnalogFileUrl: task.task.fileUrl,
              existingAnalogFileContentType: task.task.fileContentType,
            })} /> : <>
            <div className="field">
              <label>Контрольный аналог для закрепления</label>
              <textarea rows={3} value={q.analogText} onChange={(event) => updateQuestion(qi, { analogText: event.target.value })} placeholder="Похожая задача с другими исходными данными и без готового решения" required={!editing || !q.id} />
            </div>
            <div className="field"><label>Эталонный ответ для куратора (необязательно)</label><input value={q.analogExpectedAnswer} onChange={(event) => updateQuestion(qi, { analogExpectedAnswer: event.target.value })} /></div>
            <div className="field">
              <label>Файл к контрольному аналогу (необязательно)</label>
              <FilePicker
                file={q.analogFile}
                onChange={(file) => updateQuestion(qi, {
                  analogFile: file,
                  keepExistingAnalogFile: file ? false : Boolean(q.existingAnalogFileUrl),
                })}
                accept={QUESTION_FILE_ACCEPT}
              />
              {q.existingAnalogFileUrl && q.keepExistingAnalogFile && !q.analogFile && (
                <div style={{ marginTop: 10 }}>
                  <QuestionAttachment
                    url={q.existingAnalogFileUrl}
                    contentType={q.existingAnalogFileContentType}
                    alt={`Файл к контрольному аналогу ${qi + 1}`}
                  />
                  <button type="button" className="secondary small" onClick={() => updateQuestion(qi, { keepExistingAnalogFile: false })}>
                    Убрать файл
                  </button>
                </div>
              )}
            </div>
            </>}
            {q.analogSource === "BANK_TASK" && q.existingAnalogFileUrl && <QuestionAttachment url={q.existingAnalogFileUrl} contentType={q.existingAnalogFileContentType} alt={`Файл задачи РНО ${qi + 1}`} />}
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
