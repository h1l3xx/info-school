import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { api } from "../../api";
import type { BankTaskPage, Topic } from "../../types";
import { Empty, ErrorAlert } from "../../components/ui";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

const difficultyNames = { EASY: "Лёгкая", MEDIUM: "Средняя", HARD: "Гроб" };

export default function StudentTaskBank() {
  const [params, setParams] = useSearchParams();
  const exam = params.get("exam") === "OGE" ? "OGE" : "EGE";
  const number = params.get("taskNumber") ?? "";
  const difficulty = params.get("difficulty") ?? "";
  const topicId = params.get("topicId") ?? "";
  const page = Math.max(1, Number(params.get("page") || 1));
  const query = params.toString();
  const [data, setData] = useState<BankTaskPage | null>(null);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => { api<Topic[]>("/api/topics").then(setTopics).catch(console.error); }, []);
  useEffect(() => {
    setLoading(true);
    setError(null);
    api<BankTaskPage>(`/api/student/task-bank?${query || "exam=EGE"}`)
      .then(setData)
      .catch((cause) => setError(cause instanceof Error ? cause.message : "Ошибка загрузки"))
      .finally(() => setLoading(false));
  }, [query]);

  function update(key: string, value: string) {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value); else next.delete(key);
    next.delete("page");
    if (key === "exam") next.delete("taskNumber");
    setParams(next);
  }

  return (
    <>
      <PageIntro eyebrow="Практика" title="Банк заданий" description="Выбирайте экзамен, номер и сложность, решайте задачи в своём темпе. Тренировка не меняет оценку ДЗ." />
      <div className="card">
        <div className="toolbar" style={{ justifyContent: "flex-start", marginBottom: 16 }}>
          <button className={exam === "EGE" ? "" : "secondary"} onClick={() => update("exam", "EGE")}>ЕГЭ</button>
          <button className={exam === "OGE" ? "" : "secondary"} onClick={() => update("exam", "OGE")}>ОГЭ</button>
        </div>
        <div className="row">
          <div className="field">
            <label>Номер задачи</label>
            <select value={number} onChange={(event) => update("taskNumber", event.target.value)}>
              <option value="">Все номера</option>
              {Array.from({ length: exam === "EGE" ? 27 : 16 }, (_, index) => index + 1).map((value) => <option key={value} value={value}>№{value}</option>)}
            </select>
          </div>
          <div className="field">
            <label>Сложность</label>
            <select value={difficulty} onChange={(event) => update("difficulty", event.target.value)}>
              <option value="">Любая</option>
              {Object.entries(difficultyNames).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
          </div>
          <div className="field">
            <label>Тема</label>
            <SearchSelect options={[{ value: "", label: "Все темы" }, ...topics.map((topic) => ({ value: String(topic.id), label: topic.name }))]} value={topicId} onChange={(value) => update("topicId", value)} placeholder="Все темы" />
          </div>
        </div>
      </div>
      <ErrorAlert message={error} />
      {loading && <div className="muted">Загрузка…</div>}
      {!loading && data?.tasks.length === 0 && <div className="card"><Empty text="По выбранным фильтрам задач пока нет" /></div>}
      {!loading && data?.tasks.map((task) => (
        <div className="card" key={task.id}>
          <div className="toolbar">
            <div><strong>№{task.taskNumber} · {difficultyNames[task.difficulty]}</strong>{task.topicName && <span className="muted"> · {task.topicName}</span>}</div>
            <span className="badge gray">#{task.id}</span>
          </div>
          <p style={{ whiteSpace: "pre-wrap" }}>{task.text}</p>
          {task.fileUrl && <a href={task.fileUrl} target="_blank" rel="noreferrer" download>Скачать файл к задаче</a>}
          <div className="toolbar" style={{ marginTop: 14 }}>
            <span className="muted">{task.attemptCount ? `Попыток: ${task.attemptCount}` : "Ещё не решали"}{task.lastCorrect === true && " · последняя попытка верная"}</span>
            <Link to={`/student/task-bank/${task.id}`}><button>Решать</button></Link>
          </div>
        </div>
      ))}
      {data && data.total > data.pageSize && (
        <div className="toolbar" style={{ justifyContent: "center" }}>
          <button className="secondary" disabled={page <= 1} onClick={() => { const next = new URLSearchParams(params); next.set("page", String(page - 1)); setParams(next); }}>Назад</button>
          <span>Страница {page} из {Math.ceil(data.total / data.pageSize)}</span>
          <button className="secondary" disabled={page * data.pageSize >= data.total} onClick={() => { const next = new URLSearchParams(params); next.set("page", String(page + 1)); setParams(next); }}>Далее</button>
        </div>
      )}
    </>
  );
}
