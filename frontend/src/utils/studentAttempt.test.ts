import { describe, expect, it } from "vitest";
import { MAX_SOLUTION_IMAGES_PER_QUESTION, attachmentsForQuestion, formatRemaining, localDraftKey, readLocalDraft, secondsUntil, shouldRestoreLocalDraft, validateSolutionImage } from "./studentAttempt";
import type { Attachment } from "../types";

describe("student attempt helpers", () => {
  it("formats timer and clamps negative values", () => {
    expect(formatRemaining(3661)).toBe("01:01:01");
    expect(formatRemaining(-5)).toBe("00:00:00");
  });

  it("uses elapsed wall-clock time rather than number of interval callbacks", () => {
    const deadline = 100_000;
    expect(secondsUntil(deadline, 40_000)).toBe(60);
    expect(secondsUntil(deadline, 99_001)).toBe(1);
    expect(secondsUntil(deadline, 100_000)).toBe(0);
    expect(secondsUntil(deadline, 120_000)).toBe(0);
  });

  it("isolates local drafts by assignment and revision", () => {
    const currentKey = localDraftKey("42", 3);
    const storage = {
      getItem: (key: string) => key === currentKey ? JSON.stringify({
        revision: 3,
        answers: { 7: "ответ" },
        comment: "черновик",
        savedAt: "2026-09-20T10:01:00.000Z",
      }) : null,
    };
    const draft = readLocalDraft(storage, "42", 3);
    expect(draft?.answers[7]).toBe("ответ");
    expect(readLocalDraft(storage, "42", 4)).toBeNull();
    expect(shouldRestoreLocalDraft(draft, "2026-09-20T10:00:00.000Z")).toBe(true);
    expect(shouldRestoreLocalDraft(draft, "2026-09-20T10:02:00.000Z")).toBe(false);
    expect(shouldRestoreLocalDraft(draft, "2026-09-20T13:00:00+03:00")).toBe(true);
    expect(shouldRestoreLocalDraft(draft, "2026-09-20T13:02:00+03:00")).toBe(false);
  });

  it("ignores malformed browser data", () => {
    expect(readLocalDraft({ getItem: () => "not-json" }, "1", 1)).toBeNull();
  });

  it("validates solution image type and size before upload", () => {
    expect(validateSolutionImage({ name: "answer.webp", type: "image/webp", size: 1024 })).toBeNull();
    expect(validateSolutionImage({ name: "answer.svg", type: "image/svg+xml", size: 1024 })).toContain("не поддерживается");
    expect(validateSolutionImage({ name: "huge.png", type: "image/png", size: 11 * 1024 * 1024 })).toContain("10 МБ");
    expect(validateSolutionImage({ name: "empty.png", type: "image/png", size: 0 })).toContain("пустой");
  });

  it("keeps attachment counts separate for every question", () => {
    const attachments = [1, 1, 2].map((questionId, id) => ({ id, questionId } as Attachment));
    expect(attachmentsForQuestion(attachments, 1)).toHaveLength(2);
    expect(attachmentsForQuestion(attachments, 2)).toHaveLength(1);
    expect(MAX_SOLUTION_IMAGES_PER_QUESTION).toBe(5);
  });
});
