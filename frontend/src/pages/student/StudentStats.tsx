import { useState } from "react";
import type { StudentStatistics, Topic } from "../../types";
import { ErrorAlert } from "../../components/ui";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import { StatisticsSummary, TopicStrength } from "../../components/StatisticsSummary";
import { useApiResource } from "../../hooks/useApiResource";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

export default function StudentStatsPage() {
  const [selectedTopicId, setSelectedTopicId] = useState("");
  const topicResource = useApiResource<Topic[]>("/api/topics");
  const topics = topicResource.data ?? [];
  const resource = useApiResource<StudentStatistics>(selectedTopicId
    ? `/api/statistics/my?topicId=${selectedTopicId}` : "/api/statistics/my");
  const stats = resource.data;
  return <>
    <PageIntro eyebrow="Мой прогресс" title="Успеваемость" description="Результаты первых попыток и темы, которым стоит уделить внимание." />
    <ErrorAlert message={resource.error ?? topicResource.error} />
    {topics.length > 0 && <div className="card" style={{ marginBottom: 20 }}>
      <label>Фильтр по теме</label>
      <SearchSelect options={[{ value: "", label: "Все темы" }, ...topics.map(t => ({ value: String(t.id), label: t.name }))]}
        value={selectedTopicId} onChange={setSelectedTopicId} placeholder="Выберите тему..." />
    </div>}
    {resource.loading && <div className="muted" role="status">Загрузка…</div>}
    {stats && <>
      <StatisticsSummary stats={stats} />
      {!selectedTopicId && <TopicStrength stats={stats} />}
      <h2 className="chart-title">Результаты первых попыток ДЗ</h2>
      <HomeworkProgressChart data={stats.trialHistory} />
      {stats.topicStats.length > 0 && <>
        <h2 className="chart-title">Баллы за проверенные ответы по темам</h2>
        <TopicPerformanceChart data={stats.topicStats} />
      </>}
    </>}
  </>;
}
