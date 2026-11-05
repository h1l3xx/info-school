import type { Attachment } from "../types";

export interface StoredDraft {
  revision: number;
  answers: Record<number, string>;
  comment: string;
  savedAt: string;
}

export function localDraftKey(assignmentId: string, revision: number): string {
  return `infoschool:draft:${assignmentId}:revision:${revision}`;
}

export function readLocalDraft(
  storage: Pick<Storage, "getItem">,
  assignmentId: string,
  revision: number,
): StoredDraft | null {
  try {
    const value = storage.getItem(localDraftKey(assignmentId, revision));
    if (!value) return null;
    const parsed = JSON.parse(value) as StoredDraft;
    return parsed.revision === revision ? parsed : null;
  } catch {
    return null;
  }
}

export function shouldRestoreLocalDraft(local: StoredDraft | null, serverUpdatedAt: string): local is StoredDraft {
  return Boolean(local && new Date(local.savedAt).getTime() > new Date(serverUpdatedAt).getTime());
}

export function formatRemaining(totalSeconds: number): string {
  const seconds = Math.max(0, Math.floor(totalSeconds));
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  const rest = seconds % 60;
  return [hours, minutes, rest].map((value) => String(value).padStart(2, "0")).join(":");
}

/** Wall-clock deadline keeps the countdown accurate when a background tab is throttled. */
export function secondsUntil(deadlineMillis: number, nowMillis: number): number {
  return Math.max(0, Math.ceil((deadlineMillis - nowMillis) / 1000));
}

const SOLUTION_IMAGE_TYPES = new Set(["image/png", "image/jpeg", "image/webp", "image/gif"]);
export const MAX_SOLUTION_IMAGE_BYTES = 10 * 1024 * 1024;
export const MAX_SOLUTION_IMAGES_PER_QUESTION = 5;
export const SOLUTION_FILE_ACCEPT = "image/png,image/jpeg,image/webp,image/gif,.py,.txt,.csv,.tsv,.xls,.xlsx,.ods,.odt,.odp,.pdf,.zip,.docx";
const SOLUTION_FILE_EXTENSIONS = new Set(["py", "txt", "csv", "tsv", "xls", "xlsx", "ods", "odt", "odp", "pdf", "zip", "docx"]);

export function attachmentsForQuestion(attachments: Attachment[], questionId: number): Attachment[] {
  return attachments.filter((attachment) => attachment.questionId === questionId);
}

export function validateSolutionImage(file: Pick<File, "name" | "type" | "size">): string | null {
  if (!SOLUTION_IMAGE_TYPES.has(file.type)) return `Формат файла «${file.name}» не поддерживается`;
  if (file.size <= 0) return `Файл «${file.name}» пустой`;
  if (file.size > MAX_SOLUTION_IMAGE_BYTES) return `Файл «${file.name}» превышает 10 МБ`;
  return null;
}

export function validateSolutionAttachment(file: Pick<File, "name" | "type" | "size">): string | null {
  const extension = file.name.split(".").pop()?.toLowerCase() ?? "";
  if (SOLUTION_IMAGE_TYPES.has(file.type)) return validateSolutionImage(file);
  if (!SOLUTION_FILE_EXTENSIONS.has(extension)) return `Формат файла «${file.name}» не поддерживается`;
  if (file.size <= 0) return `Файл «${file.name}» пустой`;
  if (file.size > MAX_SOLUTION_IMAGE_BYTES) return `Файл «${file.name}» превышает 10 МБ`;
  return null;
}
