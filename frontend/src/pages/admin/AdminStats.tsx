import { useState } from "react";
import type { SystemStats, StudentStatistics, Topic, User } from "../../types";
import { ErrorAlert } from "../../components/ui";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import { StatisticsSummary, TopicStrength } from "../../components/StatisticsSummary";
import { useApiResource } from "../../hooks/useApiResource";
import { formatPercent } from "../../utils/statistics";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

export default function AdminStats() {
  const [selectedTopicId, setSelectedTopicId] = useState("");
  const [selectedStudentId, setSelectedStudentId] = useState("");
  const systemResource = useApiResource<SystemStats>("/api/admin/stats");
  const topicResource = useApiResource<Topic[]>("/api/topics");
  const userResource = useApiResource<User[]>("/api/admin/users");
  const topics = topicResource.data ?? [];
  const students = (userResource.data ?? []).filter(u => u.role === "STUDENT");
  const endpoint = selectedStudentId ? `/api/statistics/student/${selectedStudentId}` : "/api/statistics/aggregated";
  const resource = useApiResource<StudentStatistics>(selectedTopicId ? `${endpoint}?topicId=${selectedTopicId}` : endpoint);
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
    <ErrorAlert message={resource.error ?? systemResource.error ?? topicResource.error ?? userResource.error} />
    <div className="stats-grid">{items.map(([label, value]) => <div className="stat" key={label}>
      <div className="value">{value}</div><div className="label">{label}</div>
    </div>)}</div>
    <h2>Результаты ДЗ</h2>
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
      </div>
      {(selectedStudentId || selectedTopicId) && <button className="secondary" onClick={() => {
        setSelectedStudentId(""); setSelectedTopicId("");
      }}>Сбросить фильтры</button>}
    </div>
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
