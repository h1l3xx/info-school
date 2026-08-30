/**
 * Проверяет, истёк ли срок сдачи задания
 */
export function isOverdue(dueDate: string | null): boolean {
  if (!dueDate) return false;
  return new Date(dueDate) < new Date();
}

/**
 * Возвращает цвет бейджа в зависимости от статуса и просрочки
 */
export function getAssignmentBadgeClass(status: string, dueDate: string | null): string {
  // Если задание уже оценено, показываем зелёный
  if (status === "GRADED") return "green";
  
  // Если просрочено и не сдано
  if (isOverdue(dueDate) && status === "NOT_SUBMITTED") return "red";
  
  // Остальные случаи
  return "gray";
}
