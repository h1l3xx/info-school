import { FormEvent, useCallback, useEffect, useState } from "react";
import { api, apiUpload } from "../../api";
import type { BankDifficulty, BankExam, BankTaskFull, BankTaskPageFull, BankVisibility, QuestionType, Topic } from "../../types";
import { Empty, ErrorAlert, SuccessAlert } from "../../components/ui";
import FilePicker from "../../components/FilePicker";
import QuestionAttachment from "../../components/QuestionAttachment";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

interface Draft {
  exam: BankExam;
  taskNumber: number;
  difficulty: BankDifficulty;
  visibility: BankVisibility;
  topicId: string;
  type: QuestionType;
  text: string;
  options: string[];
  correctAnswer: string;
}

const emptyDraft = (): Draft => ({ exam: "EGE", taskNumber: 1, difficulty: "EASY", visibility: "PRACTICE", topicId: "", type: "TEXT_AUTO", text: "", options: ["", ""], correctAnswer: "" });
const difficultyNames = { EASY: "Лёгкая", MEDIUM: "Средняя", HARD: "Гроб" };
const fileAccept = "image/png,image/jpeg,image/webp,image/gif,video/mp4,video/webm,.pdf,.txt,.py,.csv,.tsv,.xls,.xlsx,.ods,.odt,.odp,.docx";

export default function AdminTaskBank() {
  const [tasks, setTasks] = useState<BankTaskPageFull | null>(null);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [examFilter, setExamFilter] = useState<BankExam>("EGE");
  const [numberFilter, setNumberFilter] = useState("");
  const [difficultyFilter, setDifficultyFilter] = useState("");
  const [page, setPage] = useState(1);
  const [draft, setDraft] = useState<Draft>(emptyDraft);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const [existingFileUrl, setExistingFileUrl] = useState<string | null>(null);
  const [existingFileContentType, setExistingFileContentType] = useState<string | null>(null);
  const [keepExistingFile, setKeepExistingFile] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const load = useCallback(async () => {
    const query = new URLSearchParams({ exam: examFilter, page: String(page) });
    if (numberFilter) query.set("taskNumber", numberFilter);
    if (difficultyFilter) query.set("difficulty", difficultyFilter);
    setTasks(await api<BankTaskPageFull>(`/api/admin/task-bank?${query}`));
  }, [examFilter, numberFilter, difficultyFilter, page]);

  useEffect(() => { api<Topic[]>("/api/topics").then(setTopics).catch(console.error); }, []);
  useEffect(() => { void load().catch((cause) => setError(cause instanceof Error ? cause.message : "Ошибка загрузки")); }, [load]);

  function patch(value: Partial<Draft>) { setDraft((current) => ({ ...current, ...value })); }

  function reset() {
    setEditingId(null);
    setDraft(emptyDraft());
    setFile(null);
    setExistingFileUrl(null);
    setExistingFileContentType(null);
    setKeepExistingFile(true);
  }

  function edit(item: BankTaskFull) {
    const task = item.task;
    setEditingId(task.id);
    setDraft({
      exam: task.exam, taskNumber: task.taskNumber, difficulty: task.difficulty, visibility: task.visibility,
      topicId: task.topicId ? String(task.topicId) : "",
      type: task.type as Draft["type"], text: task.text,
      options: task.options.length ? task.options : ["", ""], correctAnswer: item.correctAnswer,
    });
    setFile(null);
    setExistingFileUrl(task.fileUrl);
    setExistingFileContentType(task.fileContentType);
    setKeepExistingFile(true);
    setError(null);
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  async function save(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setSuccess(null);
    setBusy(true);
    try {
      const form = new FormData();
      form.append("data", JSON.stringify({
        ...draft,
        topicId: draft.topicId ? Number(draft.topicId) : null,
        options: draft.type === "SINGLE_CHOICE" || draft.type === "MULTIPLE_CHOICE" ? draft.options : [],
        keepExistingFile,
      }));
      if (file) form.append("file", file);
      await apiUpload(editingId ? `/api/admin/task-bank/${editingId}` : "/api/admin/task-bank", form, undefined, true, editingId ? "PUT" : "POST");
      setSuccess(editingId ? "Задача обновлена" : "Задача добавлена");
      reset();
      await load();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось сохранить задачу");
    } finally {
      setBusy(false);
    }
  }

  async function archive(item: BankTaskFull) {
    if (!window.confirm(`Убрать задачу #${item.task.id} из банка? История решений сохранится.`)) return;
    setError(null);
    try {
      await api(`/api/admin/task-bank/${item.task.id}`, { method: "DELETE" });
      setSuccess("Задача убрана из банка");
      await load();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Не удалось убрать задачу");
    }
  }

  return (
    <>
      <PageIntro eyebrow="Администрирование / практика" title="Банк заданий" description="Добавляйте задачи ЕГЭ и ОГЭ по темам, сложности и номерам." />
      <ErrorAlert message={error} />
      <SuccessAlert message={success} />
      <form className="card" onSubmit={save}>
        <div className="toolbar"><h2 style={{ margin: 0 }}>{editingId ? `Редактирование задачи #${editingId}` : "Новая задача"}</h2>{editingId && <button type="button" className="secondary small" onClick={reset}>Отмена</button>}</div>
        <div className="row">
          <div className="field"><label>Экзамен</label><select value={draft.exam} onChange={(event) => patch({ exam: event.target.value as BankExam, taskNumber: 1 })}><option value="EGE">ЕГЭ</option><option value="OGE">ОГЭ</option></select></div>
          <div className="field"><label>Номер</label><select value={draft.taskNumber} onChange={(event) => patch({ taskNumber: Number(event.target.value) })}>{Array.from({ length: draft.exam === "EGE" ? 27 : 16 }, (_, index) => index + 1).map((value) => <option key={value} value={value}>№{value}</option>)}</select></div>
          <div className="field"><label>Сложность</label><select value={draft.difficulty} onChange={(event) => patch({ difficulty: event.target.value as BankDifficulty })}>{Object.entries(difficultyNames).map(([value, name]) => <option key={value} value={value}>{name}</option>)}</select></div>
        </div>
        <div className="field"><label>Тема</label><SearchSelect options={[{ value: "", label: "Без темы" }, ...topics.map((topic) => ({ value: String(topic.id), label: topic.name }))]} value={draft.topicId} onChange={(value) => patch({ topicId: value })} placeholder="Выберите тему" /></div>
        <div className="field"><label>Доступ к задаче</label><select value={draft.visibility} onChange={(event) => {
          const visibility = event.target.value as BankVisibility;
          patch({ visibility, type: visibility === "PRACTICE" && draft.type === "TEXT_OPEN" ? "TEXT_AUTO" : draft.type });
        }}><option value="PRACTICE">Открытая практика</option><option value="CONTROL_ONLY">Только для контрольного РНО</option></select><p className="muted">Закрытые задачи не видны ученикам в банке; их можно выбрать как контрольный аналог в ДЗ.</p></div>
        <div className="field"><label>Тип ответа</label><select value={draft.type} onChange={(event) => patch({ type: event.target.value as Draft["type"], correctAnswer: "" })}><option value="TEXT_AUTO">Короткий ответ</option><option value="SINGLE_CHOICE">Один вариант</option><option value="MULTIPLE_CHOICE">Несколько вариантов</option>{draft.visibility === "CONTROL_ONLY" && <option value="TEXT_OPEN">Открытый ответ или файл</option>}</select></div>
        <div className="field"><label>Условие</label><textarea rows={5} value={draft.text} onChange={(event) => patch({ text: event.target.value })} required /></div>
        {draft.type !== "TEXT_AUTO" && <div className="field">
          <label>Варианты ответа</label>
          {draft.options.map((option, index) => <div key={index} className="row" style={{ alignItems: "center" }}>
            <input style={{ maxWidth: 70 }} type={draft.type === "SINGLE_CHOICE" ? "radio" : "checkbox"} name="correct-bank-option" checked={draft.correctAnswer.split(",").includes(String(index))} onChange={(event) => {
              if (draft.type === "SINGLE_CHOICE") patch({ correctAnswer: String(index) });
              else {
                const values = draft.correctAnswer.split(",").filter(Boolean).filter((value) => value !== String(index));
                if (event.target.checked) values.push(String(index));
                patch({ correctAnswer: values.sort((a, b) => Number(a) - Number(b)).join(",") });
              }
            }} />
            <input value={option} onChange={(event) => patch({ options: draft.options.map((value, at) => at === index ? event.target.value : value) })} placeholder={`Вариант ${index + 1}`} required />
            {draft.options.length > 2 && <button type="button" className="secondary small" onClick={() => patch({ options: draft.options.filter((_, at) => at !== index), correctAnswer: "" })}>✕</button>}
          </div>)}
          <button type="button" className="secondary small" onClick={() => patch({ options: [...draft.options, ""] })}>+ Вариант</button>
        </div>}
        {(draft.type === "TEXT_AUTO" || draft.type === "TEXT_OPEN") && <div className="field"><label>{draft.type === "TEXT_OPEN" ? "Эталон для куратора (необязательно)" : "Правильный ответ"}</label><input value={draft.correctAnswer} onChange={(event) => patch({ correctAnswer: event.target.value })} required={draft.type === "TEXT_AUTO"} /></div>}
        <div className="field"><label>Файл к задаче</label><FilePicker file={file} onChange={(value) => { setFile(value); setKeepExistingFile(value ? false : Boolean(existingFileUrl)); }} accept={fileAccept} hint="Изображение, PDF, TXT, Python, Excel или LibreOffice до 50 МБ" />
          {existingFileUrl && keepExistingFile && !file && <div><QuestionAttachment url={existingFileUrl} contentType={existingFileContentType} alt="Текущий файл задачи" /><button type="button" className="secondary small" onClick={() => setKeepExistingFile(false)}>Убрать файл</button></div>}
        </div>
        <button type="submit" disabled={busy}>{busy ? "Сохранение…" : editingId ? "Сохранить изменения" : "Добавить задачу"}</button>
      </form>
      <div className="card">
        <h2 style={{ marginTop: 0 }}>Задачи в банке</h2>
        <div className="row">
          <div className="field"><label>Экзамен</label><select value={examFilter} onChange={(event) => { setExamFilter(event.target.value as BankExam); setNumberFilter(""); setPage(1); }}><option value="EGE">ЕГЭ</option><option value="OGE">ОГЭ</option></select></div>
          <div className="field"><label>Номер</label><select value={numberFilter} onChange={(event) => { setNumberFilter(event.target.value); setPage(1); }}><option value="">Все</option>{Array.from({ length: examFilter === "EGE" ? 27 : 16 }, (_, index) => index + 1).map((value) => <option key={value} value={value}>№{value}</option>)}</select></div>
          <div className="field"><label>Сложность</label><select value={difficultyFilter} onChange={(event) => { setDifficultyFilter(event.target.value); setPage(1); }}><option value="">Любая</option>{Object.entries(difficultyNames).map(([value, name]) => <option key={value} value={value}>{name}</option>)}</select></div>
        </div>
        {!tasks && <div className="muted">Загрузка…</div>}
        {tasks?.tasks.length === 0 && <Empty text="Задач пока нет" />}
        {tasks?.tasks.map((item) => <div key={item.task.id} className="question">
          <div className="toolbar"><strong>{item.task.exam === "EGE" ? "ЕГЭ" : "ОГЭ"} №{item.task.taskNumber} · {difficultyNames[item.task.difficulty]} · #{item.task.id} · {item.task.visibility === "CONTROL_ONLY" ? "РНО" : "Практика"}</strong><div className="toolbar"><button className="secondary small" onClick={() => edit(item)}>Редактировать</button><button className="danger small" onClick={() => { void archive(item); }}>Убрать</button></div></div>
          <p style={{ whiteSpace: "pre-wrap" }}>{item.task.text}</p>
          {item.task.topicName && <span className="muted">Тема: {item.task.topicName}</span>}
        </div>)}
        {tasks && tasks.total > tasks.pageSize && <div className="toolbar" style={{ justifyContent: "center" }}><button className="secondary" disabled={page <= 1} onClick={() => setPage(page - 1)}>Назад</button><span>Страница {page} из {Math.ceil(tasks.total / tasks.pageSize)}</span><button className="secondary" disabled={page * tasks.pageSize >= tasks.total} onClick={() => setPage(page + 1)}>Далее</button></div>}
      </div>
    </>
  );
}
