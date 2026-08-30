import { useEffect, useState } from "react";
import { api } from "../../api";
import { SystemStats, StudentStatistics, Topic, User } from "../../types";
import { ErrorAlert } from "../../components/ui";
import { HomeworkProgressChart, TopicPerformanceChart } from "../../components/charts";
import SearchSelect from "../../components/SearchSelect";

export default function AdminStats() {
  const [systemStats, setSystemStats] = useState<SystemStats | null>(null);
  const [aggregatedStats, setAggregatedStats] = useState<StudentStatistics | null>(null);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [students, setStudents] = useState<User[]>([]);
  const [selectedTopicId, setSelectedTopicId] = useState<string>("");
  const [selectedStudentId, setSelectedStudentId] = useState<string>("");
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    Promise.all([
      api<SystemStats>("/api/admin/stats"),
      api<Topic[]>("/api/topics"),
      api<User[]>("/api/admin/users"),
    ])
      .then(([stats, topicsData, usersData]) => {
        setSystemStats(stats);
        setTopics(topicsData);
        setStudents(usersData.filter((u) => u.role === "STUDENT"));
      })
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, []);

  useEffect(() => {
    // Загружаем статистику в зависимости от выбранного студента
    setLoading(true);
    setError(null);
    
    const endpoint = selectedStudentId
      ? `/api/statistics/student/${selectedStudentId}`
      : "/api/statistics/aggregated";
    
    const url = selectedTopicId ? `${endpoint}?topicId=${selectedTopicId}` : endpoint;

    api<StudentStatistics>(url)
      .then((data) => {
        setAggregatedStats(data);
        setLoading(false);
      })
      .catch((e) => {
        setError(e instanceof Error ? e.message : "Ошибка");
        setLoading(false);
      });
  }, [selectedTopicId, selectedStudentId]);

  if (error) return <><h1>Статистика</h1><ErrorAlert message={error} /></>;
  if (!systemStats || !aggregatedStats) return <div className="muted">Загрузка…</div>;

  // Показываем индикатор загрузки при смене фильтров
  const isLoadingStats = loading && aggregatedStats;

  const items: [string, string | number][] = [
    ["Пользователей", systemStats.totalUsers],
    ["Учеников", systemStats.totalStudents],
    ["Кураторов", systemStats.totalCurators],
    ["Курсов", systemStats.totalCourses],
    ["Лекций", systemStats.totalLectures],
    ["Домашних заданий", systemStats.totalHomeworks],
    ["Решений сдано", systemStats.totalSubmissions],
    ["Средняя оценка", systemStats.averageGrade != null ? systemStats.averageGrade.toFixed(1) : "—"],
  ];

  // Используем среднее значение с сервера (оно уже учитывает фильтры)
  const averageScore = aggregatedStats.averageTrialScore;

  return (
    <>
      <h1>Статистика системы</h1>
      
      {/* System Stats */}
      <div className="stats-grid">
        {items.map(([label, value]) => (
          <div className="stat" key={label}>
            <div className="value">{value}</div>
            <div className="label">{label}</div>
          </div>
        ))}
      </div>

      <h2 style={{ marginTop: 40 }}>
        Графики
        {isLoadingStats && <span className="muted" style={{ marginLeft: 12, fontSize: "14px" }}>Загрузка...</span>}
      </h2>

      {/* Filters */}
      <div className="card">
        <div className="row">
          <div className="field">
            <label>Фильтр по студенту</label>
            <SearchSelect
              options={[
                { value: "", label: "Все студенты (агрегированная статистика)" },
                ...students.map((s) => ({ value: String(s.id), label: `${s.fullName} (${s.email})` })),
              ]}
              value={selectedStudentId}
              onChange={setSelectedStudentId}
              placeholder="Выберите студента..."
            />
          </div>
          <div className="field">
            <label>Фильтр по теме</label>
            <SearchSelect
              options={[
                { value: "", label: "Все темы" },
                ...topics.map((t) => ({ value: String(t.id), label: t.name })),
              ]}
              value={selectedTopicId}
              onChange={setSelectedTopicId}
              placeholder="Выберите тему..."
            />
          </div>
        </div>
        {(selectedStudentId || selectedTopicId) && (
          <button
            className="secondary"
            onClick={() => {
              setSelectedStudentId("");
              setSelectedTopicId("");
            }}
            style={{ marginTop: 8 }}
          >
            Сбросить фильтры
          </button>
        )}
      </div>

      {/* Performance Summary */}
      <div className="stats-summary" style={{ opacity: isLoadingStats ? 0.5 : 1, transition: "opacity 0.2s" }}>
        <div className="summary-card">
          <div className="value">{averageScore != null ? averageScore.toFixed(0) : "—"}</div>
          <div className="label">
            {selectedTopicId
              ? "Средний балл по теме"
              : selectedStudentId
              ? "Средний балл студента"
              : "Средний балл всех студентов"}
          </div>
        </div>
        <div className="summary-card">
          <div className="value">{aggregatedStats.completionRate.toFixed(0)}%</div>
          <div className="label">Выполнение ДЗ</div>
        </div>
        <div className="summary-card">
          <div className="value">{aggregatedStats.correctAnswersRate.toFixed(0)}%</div>
          <div className="label">Правильные ответы</div>
        </div>
      </div>

      {/* Weakest and Strongest Topics */}
      {!selectedTopicId && (aggregatedStats.weakestTopic || aggregatedStats.strongestTopic) && (
        <div className="weak-strong">
          {aggregatedStats.weakestTopic && (
            <div className="topic-badge weak">
              <div className="topic-label">Слабая тема</div>
              <div className="topic-name">{aggregatedStats.weakestTopic.topic.name}</div>
              <div className="topic-score">{aggregatedStats.weakestTopic.correctRate.toFixed(0)}%</div>
            </div>
          )}
          {aggregatedStats.strongestTopic && (
            <div className="topic-badge strong">
              <div className="topic-label">Сильная тема</div>
              <div className="topic-name">{aggregatedStats.strongestTopic.topic.name}</div>
              <div className="topic-score">{aggregatedStats.strongestTopic.correctRate.toFixed(0)}%</div>
            </div>
          )}
        </div>
      )}

      {/* Homework Progress Chart */}
      {aggregatedStats.trialHistory.length > 0 && (
        <div>
          <h2 className="chart-title">
            {selectedTopicId && selectedStudentId
              ? `Динамика студента по теме: ${topics.find((t) => t.id === Number(selectedTopicId))?.name}`
              : selectedTopicId
              ? `Динамика всех студентов по теме: ${topics.find((t) => t.id === Number(selectedTopicId))?.name}`
              : selectedStudentId
              ? `Динамика студента ${students.find((s) => s.id === Number(selectedStudentId))?.fullName}`
              : "Общая динамика всех домашних заданий"}
          </h2>
          <HomeworkProgressChart
            data={aggregatedStats.trialHistory}
            targetScore={selectedStudentId ? aggregatedStats.targetScore : null}
          />
        </div>
      )}

      {/* Topic Performance Chart */}
      {!selectedTopicId && aggregatedStats.topicStats.length > 0 && (
        <div>
          <h2 className="chart-title">
            {selectedStudentId
              ? "Успеваемость студента по темам"
              : "Успеваемость всех студентов по темам"}
          </h2>
          <TopicPerformanceChart data={aggregatedStats.topicStats} />
        </div>
      )}

      {aggregatedStats.trialHistory.length === 0 && !isLoadingStats && (
        <div className="muted" style={{ textAlign: "center", marginTop: "40px" }}>
          {selectedTopicId || selectedStudentId
            ? "Нет данных по выбранным фильтрам"
            : "Нет данных для отображения графиков"}
        </div>
      )}
    </>
  );
}
