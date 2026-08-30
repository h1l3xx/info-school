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
  ReferenceLine,
  Cell,
} from "recharts";
import type { HomeworkResult, TopicStats } from "../types";

interface LineChartProps {
  data: HomeworkResult[];
  targetScore?: number | null;
}

export function HomeworkProgressChart({ data, targetScore }: LineChartProps) {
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
              value: "Баллы",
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
              `${value} б.`,
              props.payload.title,
            ]}
          />
          <Legend
            wrapperStyle={{ fontSize: "12px", color: "var(--text-secondary)" }}
          />
          {targetScore && targetScore > 0 && (
            <ReferenceLine
              y={targetScore}
              stroke="var(--success)"
              strokeDasharray="4 4"
              strokeWidth={2}
              label={{
                value: `Цель: ${targetScore}`,
                fill: "var(--success)",
                fontSize: 12,
                fontWeight: 600,
                position: "right",
              }}
            />
          )}
          <Line
            type="monotone"
            dataKey="score"
            stroke="var(--primary)"
            strokeWidth={3}
            dot={{ fill: "var(--primary)", r: 5 }}
            activeDot={{ r: 7 }}
            name="Балл"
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

  const chartData = data.map((topic) => ({
    name: topic.topic.name.length > 15 ? topic.topic.name.slice(0, 15) + "..." : topic.topic.name,
    fullName: topic.topic.name,
    correctRate: topic.correctRate,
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
              value: "Правильность (%)",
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
              `${Number(value).toFixed(1)}% (${props.payload.completed}/${props.payload.total})`,
              "Правильность",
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
            name="Правильность"
            maxBarSize={120}
          >
            {chartData.map((entry, index) => (
              <Cell key={`cell-${index}`} fill={getBarColor(entry.correctRate)} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}
