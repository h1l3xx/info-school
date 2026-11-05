import { Assignment } from "../types";

export function filterAssignments(
  assignments: Assignment[],
  homeworkId: string,
  status: string,
  hideGraded: boolean,
  studentId = "",
): Assignment[] {
  return assignments.filter((assignment) => {
    if (studentId && assignment.studentId !== Number(studentId)) return false;
    if (homeworkId && assignment.homeworkId !== Number(homeworkId)) return false;
    if (status && assignment.status !== status) return false;
    if (hideGraded && !status && (assignment.status === "GRADED" || assignment.masteryStatus === "MASTERED")) return false;
    return true;
  });
}
