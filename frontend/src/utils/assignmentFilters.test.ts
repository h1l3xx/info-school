import { describe, expect, it } from "vitest";
import { Assignment } from "../types";
import { filterAssignments } from "./assignmentFilters";

const assignments: Assignment[] = [
  { id: 1, homeworkId: 100, homeworkNumber: 10, homeworkTitle: "ДЗ 10", studentId: 1, studentName: "А", curatorId: 2, status: "GRADED", grade: 5, maxScore: 5, dueDate: null },
  { id: 2, homeworkId: 100, homeworkNumber: 10, homeworkTitle: "ДЗ 10", studentId: 3, studentName: "Б", curatorId: 2, status: "RETURNED", grade: 2, maxScore: 5, dueDate: null },
  { id: 3, homeworkId: 101, homeworkNumber: 11, homeworkTitle: "ДЗ 11", studentId: 4, studentName: "В", curatorId: 2, status: "SUBMITTED", grade: null, maxScore: 5, dueDate: null },
  { id: 4, homeworkId: 102, homeworkNumber: 10, homeworkTitle: "ДЗ другого курса", studentId: 5, studentName: "Г", curatorId: 2, status: "RETURNED", grade: 1, maxScore: 5, dueDate: null },
];

describe("filterAssignments", () => {
  it("combines homework and status filters", () => {
    expect(filterAssignments(assignments, "100", "RETURNED", false).map((item) => item.id)).toEqual([2]);
  });

  it("hide graded keeps returned work visible", () => {
    expect(filterAssignments(assignments, "", "", true).map((item) => item.id)).toEqual([2, 3, 4]);
  });

  it("explicit graded status overrides the convenience checkbox", () => {
    expect(filterAssignments(assignments, "", "GRADED", true).map((item) => item.id)).toEqual([1]);
  });

  it("shows only the selected student's work together with other filters", () => {
    expect(filterAssignments(assignments, "100", "RETURNED", false, "3").map((item) => item.id)).toEqual([2]);
    expect(filterAssignments(assignments, "100", "RETURNED", false, "4")).toEqual([]);
  });
});
