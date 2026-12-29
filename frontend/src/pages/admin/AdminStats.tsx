import { useState } from "react";
import type { PeriodStatistics, SystemStats, StudentStatistics, Topic, User } from "../../types";
import { ErrorAlert } from "../../components/ui";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import { StatisticsSummary, TopicStrength } from "../../components/StatisticsSummary";
import { useApiResource } from "../../hooks/useApiResource";
import { formatPercent } from "../../utils/statistics";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

const moscowDate = (time: number) => new Date(time).toLocaleDateString("sv-SE", { timeZone: "Europe/Moscow" });
const initialTo = moscowDate(Date.now());
const initialFrom = moscowDate(Date.now() - 29 * 24 * 60 * 60 * 1000);

export default function AdminStats() {
  const [selectedTopicId, setSelectedTopicId] = useState("");
  const [selectedStudentId, setSelectedStudentId] = useState("");
  const [from, setFrom] = useState(initialFrom);
  const [to, setTo] = useState(initialTo);
  const systemResource = useApiResource<SystemStats>("/api/admin/stats");
  const topicResource = useApiResource<Topic[]>("/api/topics");
  const userResource = useApiResource<User[]>("/api/admin/users");
  const topics = topicResource.data ?? [];
  const students = (userResource.data ?? []).filter(u => u.role === "STUDENT");
  const endpoint = selectedStudentId ? `/api/statistics/student/${selectedStudentId}` : "/api/statistics/aggregated";
  const resource = useApiResource<StudentStatistics>(selectedTopicId ? `${endpoint}?topicId=${selectedTopicId}` : endpoint);
  const periodValid = Boolean(from && to && from <= to);
  const periodQuery = new URLSearchParams({ from, to });
  if (selectedStudentId) periodQuery.set("studentId", selectedStudentId);
  if (selectedTopicId) periodQuery.set("topicId", selectedTopicId);
  const periodResource = useApiResource<PeriodStatistics>(periodValid ? `/api/statistics/period?${periodQuery}` : null);
  const stats = resource.data;
  const system = systemResource.data;
  const items: [string, string | number][] = system ? [
    ["Пользователей", system.totalUsers], ["Учеников", system.totalStudents],
    ["Кураторов", system.totalCurators], ["Курсов", system.totalCourses],
    ["Лекций", system.totalLectures], ["Домашних заданий", system.totalHomeworks],
    ["Попыток сдано (с доработками)", system.totalSubmissions],
    ["Средний результат первых ДЗ", formatPercent(system.averageGrade)],
  ] : [];
  return <>
    <PageIntro eyebrow="Администрирование / аналитика" title="Статистика системы" description="Общая активность платформы и результаты домашних заданий." />
    <ErrorAlert message={resource.error ?? periodResource.error ?? systemResource.error ?? topicResource.error ?? userResource.error} />
    <h2>Платформа за всё время</h2>
    <div className="stats-grid">{items.map(([label, value]) => <div className="stat" key={label}>
      <div className="value">{value}</div><div className="label">{label}</div>
    </div>)}</div>
    <h2>Фильтры статистики</h2>
    <div className="card">
      <div className="row">
        <div className="field"><label>Ученик</label>
          <SearchSelect options={[{ value: "", label: "Все ученики" }, ...students.map(s => ({ value: String(s.id), label: `${s.fullName} (${s.email})` }))]}
            value={selectedStudentId} onChange={setSelectedStudentId} placeholder="Выберите ученика..." />
        </div>
        <div className="field"><label>Тема</label>
          <SearchSelect options={[{ value: "", label: "Все темы" }, ...topics.map(t => ({ value: String(t.id), label: t.name }))]}
            value={selectedTopicId} onChange={setSelectedTopicId} placeholder="Выберите тему..." />
        </div>
        <div className="field"><label htmlFor="stats-from">С даты</label>
          <input id="stats-from" type="date" value={from} max={to || undefined} onChange={(event) => setFrom(event.target.value)} />
        </div>
        <div className="field"><label htmlFor="stats-to">По дату включительно</label>
          <input id="stats-to" type="date" value={to} min={from || undefined} onChange={(event) => setTo(event.target.value)} />
        </div>
      </div>
      {(selectedStudentId || selectedTopicId || from !== initialFrom || to !== initialTo) && <button className="secondary" onClick={() => {
        setSelectedStudentId(""); setSelectedTopicId(""); setFrom(initialFrom); setTo(initialTo);
      }}>Сбросить фильтры</button>}
    </div>
    {!periodValid && <div className="alert error">Укажите обе даты; начало периода должно быть не позже конца.</div>}
    <h2>Сдачи за выбранный период</h2>
    <p className="muted">Период считается по дате отправки в московском времени. Фильтры ученика и темы применяются к этому блоку и к результатам ниже.</p>
    {periodResource.loading && <div className="muted" role="status">Загрузка статистики за период…</div>}
    {periodResource.data && <>
      <div className="stats-grid">{([
        ["Всего сдач, включая РНО", periodResource.data.totalSubmissions],
        ["Первых попыток", periodResource.data.firstSubmissions],
        ["Из них оценено", periodResource.data.assessedFirstSubmissions],
        ["Активных учеников", periodResource.data.activeStudents],
        ["Средний результат первых ДЗ", formatPercent(periodResource.data.averageTrialScore)],
      ] as const).map(([label, value]) => <div className="stat" key={label}>
        <div className="value">{value}</div><div className="label">{label}</div>
      </div>)}</div>
      {periodResource.data.trialHistory.length > 0 && <>
        <h3 className="chart-title">Первые оценённые попытки за период</h3>
        <HomeworkProgressChart data={periodResource.data.trialHistory} />
      </>}
    </>}
    <h2>Результаты ДЗ за всё время</h2>
    {resource.loading && <div className="muted" role="status">Загрузка…</div>}
    {stats && <>
      <StatisticsSummary stats={stats} />
      {!selectedTopicId && <TopicStrength stats={stats} />}
      <h2 className="chart-title">{selectedStudentId ? "Результаты первых попыток ученика" : "Средний результат первой попытки по каждому ДЗ"}</h2>
      {!selectedStudentId && <p className="muted">Точка графика — среднее по ученикам, сдавшим это ДЗ. Среднее в сводке считается по всем первым оценённым работам, а не по точкам графика.</p>}
      <HomeworkProgressChart data={stats.trialHistory} />
      {stats.topicStats.length > 0 && <>
        <h2 className="chart-title">Баллы за проверенные ответы по темам</h2>
        <TopicPerformanceChart data={stats.topicStats} />
      </>}
    </>}
  </>;
}
