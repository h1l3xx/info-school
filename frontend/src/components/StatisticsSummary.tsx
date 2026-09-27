import type { StudentStatistics } from "../types";
import { formatPercent } from "../utils/statistics";

export function StatisticsSummary({ stats }: { stats: StudentStatistics }) {
  return <>
    <div className="stats-summary">
      <div className="summary-card">
        <div className="value">{formatPercent(stats.averageTrialScore)}</div>
        <div className="label">Средний результат ДЗ</div>
        <div className="muted">Первых оценённых попыток: {stats.assessedAssignments}</div>
      </div>
      <div className="summary-card">
        <div className="value">{formatPercent(stats.completionRate)}</div>
        <div className="label">Сдано ДЗ</div>
        <div className="muted">{stats.submittedAssignments} из {stats.totalAssignments} назначенных</div>
      </div>
      <div className="summary-card">
        <div className="value">{formatPercent(stats.correctAnswersRate)}</div>
        <div className="label">Баллы за проверенные ответы</div>
        <div className="muted">Ответов первой попытки: {stats.evaluatedAnswers}</div>
      </div>
      {stats.targetScore != null && <div className="summary-card">
        <div className="value">{stats.targetScore}</div>
        <div className="label">Цель ЕГЭ (отдельная шкала)</div>
      </div>}
    </div>
    <p className="muted">Результаты — проценты от максимума ДЗ, включая открытые вопросы. Каждая первая оценённая работа имеет одинаковый вес. Доработки не повышают первоначальный результат; непроверенные ответы не считаются нулём.</p>
    <div className="stats-grid">
      {([
        ["Оценено", stats.gradedAssignments], ["На проверке", stats.pendingAssignments],
        ["На доработке", stats.returnedAssignments], ["Не сдано в срок", stats.overdueAssignments],
      ] as const).map(([label, value]) => <div className="stat" key={label}>
        <div className="value">{value}</div><div className="label">{label}</div>
      </div>)}
    </div>
    <p className="muted">Статусы — по последней попытке. Среди {stats.dueAssignments} ДЗ с наступившим сроком: сдано {formatPercent(stats.dueCompletionRate)}, вовремя {formatPercent(stats.onTimeRate)}. Учитывается индивидуальный дедлайн; будущие задания исключены из этих двух показателей.</p>
    {stats.unthemedAssignments > 0 && <p className="muted">Без темы: {stats.unthemedAssignments} назначений. Они входят в общие результаты, но не в сравнение тем.</p>}
  </>;
}

export function TopicStrength({ stats }: { stats: StudentStatistics }) {
  if (!stats.weakestTopic && !stats.strongestTopic) return <p className="muted">Для сравнения тем нужны разные результаты и минимум 3 проверенных ответа в каждой из двух тем.</p>;
  return <div className="weak-strong">
    {([
      ["weak", "Слабая тема", stats.weakestTopic], ["strong", "Сильная тема", stats.strongestTopic],
    ] as const).map(([style, label, topic]) => topic && <div className={`topic-badge ${style}`} key={style}>
      <div className="topic-label">{label}</div><div className="topic-name">{topic.topic.name}</div>
      <div className="topic-score">{formatPercent(topic.correctRate)}</div>
      <div className="muted">Проверено ответов: {topic.evaluatedAnswers}</div>
    </div>)}
  </div>;
}
