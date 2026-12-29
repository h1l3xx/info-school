import { describe, expect, it } from "vitest";
import type { Assignment } from "../types";
import { filterAndSortAssignments, nextAssignmentDeadline } from "./assignmentList";

function assignment(id: number, status: string, dueDate: string | null, extra: Partial<Assignment> = {}): Assignment {
  return {
    id, homeworkId: id, homeworkNumber: id, homeworkTitle: `ДЗ ${id}`,
    studentId: 1, studentName: "Ученик", curatorId: 2, status, grade: null, maxScore: null, dueDate,
    ...extra,
  };
}

describe("student assignment list", () => {
  it("keeps correction and control work visible when completed work is hidden", () => {
    const items = [
      assignment(1, "GRADED", null),
      assignment(2, "GRADED", null, { correctionAvailable: true }),
      assignment(3, "CORRECTED", null, { masteryStatus: "READY" }),
      assignment(4, "SUBMITTED", null),
    ];
    expect(filterAndSortAssignments(items, "ACTIVE").map((item) => item.id)).toEqual([2, 3, 4]);
    expect(filterAndSortAssignments(items, "COMPLETED").map((item) => item.id)).toEqual([1]);
    expect(filterAndSortAssignments(items, "TO_DO").map((item) => item.id)).toEqual([2, 3]);
  });

  it("reminds about the nearest future deadline that still needs action", () => {
    const now = Date.parse("2026-10-15T10:00:00Z");
    const items = [
      assignment(1, "GRADED", "2026-10-16T10:00:00Z"),
      assignment(2, "NOT_SUBMITTED", "2026-10-15T09:00:00Z"),
      assignment(3, "NOT_SUBMITTED", "2026-10-20T10:00:00Z"),
      assignment(4, "RETURNED", "2026-10-17T10:00:00Z"),
    ];
    expect(nextAssignmentDeadline(items, now)?.id).toBe(4);
    expect(filterAndSortAssignments(items, "ALL").map((item) => item.id)).toEqual([2, 4, 3, 1]);
  });
});
