import { Assignment } from "../types";

export function filterAssignments(
  assignments: Assignment[],
  homeworkId: string,
  status: string,
  hideGraded: boolean,
): Assignment[] {
  return assignments.filter((assignment) => {
    if (homeworkId && assignment.homeworkId !== Number(homeworkId)) return false;
    if (status && assignment.status !== status) return false;
    if (hideGraded && !status && assignment.status === "GRADED") return false;
    return true;
  });
}
