import {
  LineChart,
  Line,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  ResponsiveContainer,
  Cell,
} from "recharts";
import type { HomeworkResult, TopicStats } from "../types";
import { formatPercent } from "../utils/statistics";

interface LineChartProps {
  data: HomeworkResult[];
}

export function HomeworkProgressChart({ data }: LineChartProps) {
  if (data.length === 0) {
    return <div className="chart-empty">Нет данных для отображения</div>;
  }

  const sorted = [...data].sort(
    (a, b) =>
      new Date(a.submittedAt).getTime() - new Date(b.submittedAt).getTime()
  );

  const chartData = sorted.map((result) => ({
    date: new Date(result.submittedAt).toLocaleDateString("ru", {
      day: "numeric",
      month: "short",
    }),
    score: result.score,
    title: result.homeworkTitle,
  }));

  return (
    <div className="chart-container">
      <ResponsiveContainer width="100%" height={350}>
        <LineChart
          data={chartData}
          margin={{ top: 20, right: 30, left: 20, bottom: 20 }}
        >
          <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" opacity={0.3} />
          <XAxis
            dataKey="date"
            stroke="var(--text-secondary)"
            style={{ fontSize: "12px" }}
          />
          <YAxis
            domain={[0, 100]}
            stroke="var(--text-secondary)"
            style={{ fontSize: "12px" }}
            label={{
              value: "Результат, %",
              angle: -90,
              position: "insideLeft",
              style: { fill: "var(--text-secondary)", fontSize: "12px" },
            }}
          />
          <Tooltip
            contentStyle={{
              backgroundColor: "var(--surface)",
              border: "1px solid var(--border)",
              borderRadius: "8px",
              color: "var(--text)",
            }}
            labelStyle={{ color: "var(--text)" }}
            formatter={(value: any, name: any, props: any) => [
              formatPercent(Number(value)),
              props.payload.title,
            ]}
          />
          <Legend
            wrapperStyle={{ fontSize: "12px", color: "var(--text-secondary)" }}
          />
          <Line
            type="linear"
            dataKey="score"
            stroke="var(--primary)"
            strokeWidth={3}
            dot={{ fill: "var(--primary)", r: 5 }}
            activeDot={{ r: 7 }}
            name="Результат первой попытки, %"
          />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}

interface TopicChartProps {
  data: TopicStats[];
}

export function TopicPerformanceChart({ data }: TopicChartProps) {
  if (data.length === 0) {
    return <div className="chart-empty">Нет данных по темам</div>;
  }

  const noData = data.filter(topic => topic.correctRate === null);
  const chartData = data.filter(topic => topic.correctRate !== null).map((topic) => ({
    name: topic.topic.name.length > 15 ? topic.topic.name.slice(0, 15) + "..." : topic.topic.name,
    fullName: topic.topic.name,
    correctRate: topic.correctRate!,
    evaluated: topic.evaluatedAnswers,
    completed: topic.completedAssignments,
    total: topic.totalAssignments,
  }));

  const getBarColor = (value: number) => {
    if (value >= 70) return "var(--success)";
    if (value >= 40) return "var(--warning)";
    return "var(--danger)";
  };

  return (
    <div className="chart-container">
      {noData.length > 0 && <p className="muted">Нет проверенных ответов: {noData.map(t => t.topic.name).join(", ")}. Эти темы не считаются слабыми.</p>}
      {chartData.length === 0 ? <div className="chart-empty">Пока нет проверенных ответов по темам</div> : <>
      <ResponsiveContainer width="100%" height={400}>
        <BarChart
          data={chartData}
          margin={{ top: 20, right: 30, left: 20, bottom: 80 }}
          barCategoryGap="20%"
        >
          <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" opacity={0.3} />
          <XAxis
            dataKey="name"
            stroke="var(--text-secondary)"
            style={{ fontSize: "11px" }}
            angle={-45}
            textAnchor="end"
            height={80}
          />
          <YAxis
            domain={[0, 100]}
            stroke="var(--text-secondary)"
            style={{ fontSize: "12px" }}
            label={{
              value: "Набранные баллы, %",
              angle: -90,
              position: "insideLeft",
              style: { fill: "var(--text-secondary)", fontSize: "12px" },
            }}
          />
          <Tooltip
            contentStyle={{
              backgroundColor: "var(--surface)",
              border: "1px solid var(--border)",
              borderRadius: "8px",
              color: "var(--text)",
            }}
            labelStyle={{ color: "var(--text)", fontWeight: 600 }}
            formatter={(value: any, name: any, props: any) => [
              `${formatPercent(Number(value))} · проверено ответов: ${props.payload.evaluated}`,
              "Баллы за проверенные ответы",
            ]}
            labelFormatter={(label: any, payload: any) =>
              payload && payload[0] ? payload[0].payload.fullName : label
            }
          />
          <Legend
            wrapperStyle={{ fontSize: "12px", color: "var(--text-secondary)" }}
          />
          <Bar
            dataKey="correctRate"
            radius={[8, 8, 0, 0]}
            name="Баллы за проверенные ответы"
            maxBarSize={120}
          >
            {chartData.map((entry, index) => (
              <Cell key={`cell-${index}`} fill={getBarColor(entry.correctRate)} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
      </>}
    </div>
  );
}
