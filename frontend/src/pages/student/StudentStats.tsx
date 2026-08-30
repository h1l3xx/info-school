import { useEffect, useState } from "react";
import { api } from "../../api";
import { StudentStatistics, Topic } from "../../types";
import { ErrorAlert } from "../../components/ui";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import SearchSelect from "../../components/SearchSelect";

export default function StudentStatsPage() {
  const [stats, setStats] = useState<StudentStatistics | null>(null);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [selectedTopicId, setSelectedTopicId] = useState<string>("");
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  // Загружаем темы один раз
  useEffect(() => {
    api<Topic[]>("/api/topics")
      .then(setTopics)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  // Загружаем статистику с учетом фильтра по теме
  useEffect(() => {
    setLoading(true);
    setError(null);
    
    const url = selectedTopicId 
      ? `/api/statistics/my?topicId=${selectedTopicId}`
      : "/api/statistics/my";

    api<StudentStatistics>(url)
      .then((data) => {
        setStats(data);
        setLoading(false);
      })
      .catch((e) => {
        setError(e instanceof Error ? e.message : "Ошибка");
        setLoading(false);
      });
  }, [selectedTopicId]);

  if (error) return <><h1>Статистика</h1><ErrorAlert message={error} /></>;
  if (!stats) return <div className="muted">Загрузка…</div>;

  const isLoadingStats = loading && stats;
  const averageScore = stats.averageTrialScore;

  return (
    <>
      <h1>
        Статистика
        {isLoadingStats && <span className="muted" style={{ marginLeft: 12, fontSize: "14px" }}>Загрузка...</span>}
      </h1>

      {/* Topic Filter */}
      {topics.length > 0 && (
        <div className="card" style={{ marginBottom: 20 }}>
          <label>Фильтр по теме для графика</label>
          <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <SearchSelect
              options={[
                { value: "", label: "Все темы" },
                ...topics.map((t) => ({ value: String(t.id), label: t.name })),
              ]}
              value={selectedTopicId}
              onChange={setSelectedTopicId}
              placeholder="Выберите тему..."
            />
            {selectedTopicId && (
              <button className="secondary" onClick={() => setSelectedTopicId("")}>
                Сбросить
              </button>
            )}
          </div>
        </div>
      )}

      {/* Overall Summary */}
      <div className="stats-summary" style={{ opacity: isLoadingStats ? 0.5 : 1, transition: "opacity 0.2s" }}>
        <div className="summary-card">
          <div className="value">{averageScore != null ? averageScore.toFixed(0) : "—"}</div>
          <div className="label">
            {selectedTopicId
              ? `Средний балл по теме`
              : "Средний балл"}
          </div>
        </div>
        <div className="summary-card">
          <div className="value">{stats.completionRate.toFixed(0)}%</div>
          <div className="label">Выполнение ДЗ</div>
        </div>
        <div className="summary-card">
          <div className="value">{stats.correctAnswersRate.toFixed(0)}%</div>
          <div className="label">Правильные ответы</div>
        </div>
        {stats.targetScore && (
          <div className="summary-card">
            <div className="value" style={{ color: "var(--success)" }}>{stats.targetScore}</div>
            <div className="label">Целевой балл</div>
          </div>
        )}
      </div>

      {/* Weakest and Strongest Topics */}
      {(stats.weakestTopic || stats.strongestTopic) && (
        <div className="weak-strong">
          {stats.weakestTopic && (
            <div className="topic-badge weak">
              <div className="topic-label">Слабая тема</div>
              <div className="topic-name">{stats.weakestTopic.topic.name}</div>
              <div className="topic-score">{stats.weakestTopic.correctRate.toFixed(0)}%</div>
            </div>
          )}
          {stats.strongestTopic && (
            <div className="topic-badge strong">
              <div className="topic-label">Сильная тема</div>
              <div className="topic-name">{stats.strongestTopic.topic.name}</div>
              <div className="topic-score">{stats.strongestTopic.correctRate.toFixed(0)}%</div>
            </div>
          )}
        </div>
      )}

      {/* Homework Progress Chart */}
      {stats.trialHistory.length > 0 && (
        <div>
          <h2 className="chart-title">
            {selectedTopicId
              ? `Динамика по теме: ${topics.find((t) => t.id === Number(selectedTopicId))?.name}`
              : "Динамика всех домашних заданий"}
          </h2>
          <HomeworkProgressChart data={stats.trialHistory} targetScore={stats.targetScore} />
        </div>
      )}

      {/* Topic Performance Chart */}
      {stats.topicStats.length > 0 && (
        <div>
          <h2 className="chart-title">Успеваемость по темам</h2>
          <TopicPerformanceChart data={stats.topicStats} />
        </div>
      )}

      {stats.trialHistory.length === 0 && stats.topicStats.length === 0 && !isLoadingStats && (
        <div className="muted" style={{ textAlign: "center", marginTop: "40px" }}>
          {selectedTopicId
            ? "Нет данных по выбранной теме"
            : "Пока нет данных для отображения графиков"}
        </div>
      )}
    </>
  );
}
