import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { StatisticsSummary, TopicStrength } from "./StatisticsSummary";
import { formatPercent } from "../utils/statistics";
import type { StudentStatistics } from "../types";

const stats: StudentStatistics = {
  averageTrialScore: null, completionRate: 0, correctAnswersRate: null,
  weakestTopic: null, strongestTopic: null, topicStats: [], trialHistory: [], targetScore: 0,
  totalAssignments: 5, submittedAssignments: 0, gradedAssignments: 0, pendingAssignments: 0,
  returnedAssignments: 0, overdueAssignments: 2, assessedAssignments: 0, evaluatedAnswers: 0,
  dueAssignments: 2, dueCompletionRate: 0, onTimeRate: null, unthemedAssignments: 1,
};

describe("statistics presentation", () => {
  it("distinguishes no evidence, a true zero, and decimal percentages", () => {
    expect(formatPercent(null)).toBe("—");
    expect(formatPercent(NaN)).toBe("—");
    expect(formatPercent(Infinity)).toBe("—");
    expect(formatPercent(0)).toBe("0.0%");
    expect(formatPercent(100 / 3)).toBe("33.3%");
  });
  it("explains denominators, current states, historical attempts and separate EGE target", () => {
    const html = renderToStaticMarkup(<StatisticsSummary stats={stats} />);
    expect(html).toContain("0 из 5 назначенных");
    expect(html).toContain("Не сдано в срок");
    expect(html).toContain("Без темы: 1");
    expect(html).toContain("Цель ЕГЭ (отдельная шкала)");
    expect(html).not.toContain("NaN");
    expect(html).not.toContain("Средний балл пробников");
  });
  it("does not label insufficient topic evidence as a weakness", () => {
    const html = renderToStaticMarkup(<TopicStrength stats={stats} />);
    expect(html).toContain("минимум 3 проверенных ответа");
    expect(html).not.toContain("Слабая тема");
  });
});
