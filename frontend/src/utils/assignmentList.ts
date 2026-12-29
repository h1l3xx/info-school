import type { Assignment } from "../types";

export type AssignmentFilter = "ALL" | "ACTIVE" | "TO_DO" | "REVIEW" | "COMPLETED";

function needsAction(assignment: Assignment): boolean {
  return assignment.status === "NOT_SUBMITTED" || assignment.status === "RETURNED"
    || Boolean(assignment.correctionAvailable)
    || assignment.masteryStatus === "READY" || assignment.masteryStatus === "NEEDS_HELP";
}

function isCompleted(assignment: Assignment): boolean {
  return (assignment.status === "GRADED" || assignment.status === "CORRECTED")
    && !needsAction(assignment) && assignment.masteryStatus !== "SUBMITTED";
}

function isInReview(assignment: Assignment): boolean {
  return !needsAction(assignment) && !isCompleted(assignment);
}

function statusPriority(assignment: Assignment): number {
  return needsAction(assignment) ? 0 : isInReview(assignment) ? 1 : 2;
}

export function filterAndSortAssignments(assignments: Assignment[], filter: AssignmentFilter): Assignment[] {
  return assignments.filter((assignment) => {
    if (filter === "ACTIVE") return !isCompleted(assignment);
    if (filter === "TO_DO") return needsAction(assignment);
    if (filter === "REVIEW") return isInReview(assignment);
    if (filter === "COMPLETED") return isCompleted(assignment);
    return true;
  }).sort((a, b) => {
    const priority = statusPriority(a) - statusPriority(b);
    if (priority !== 0) return priority;
    const aDue = a.dueDate ? Date.parse(a.dueDate) : Number.POSITIVE_INFINITY;
    const bDue = b.dueDate ? Date.parse(b.dueDate) : Number.POSITIVE_INFINITY;
    return aDue - bDue || a.homeworkNumber - b.homeworkNumber;
  });
}

export function nextAssignmentDeadline(assignments: Assignment[], now = Date.now()): Assignment | null {
  return assignments
    .filter((assignment) => needsAction(assignment) && assignment.dueDate && Date.parse(assignment.dueDate) > now)
    .sort((a, b) => Date.parse(a.dueDate!) - Date.parse(b.dueDate!))[0] ?? null;
}
