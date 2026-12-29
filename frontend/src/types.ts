export type Role = "ADMIN" | "CURATOR" | "STUDENT" | "PARENT";

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: Role;
  active: boolean;
  targetScore?: number | null;
}

export interface Course {
  id: number;
  title: string;
  description: string;
}

export interface Lecture {
  id: number;
  courseId: number;
  title: string;
  description: string;
  contentType: string;
  sizeBytes: number;
}

export interface FileLink {
  url: string;
  expiresInSeconds: number;
}

export type QuestionType = "SINGLE_CHOICE" | "MULTIPLE_CHOICE" | "TEXT_AUTO" | "TEXT_OPEN";

export interface Question {
  id: number;
  type: QuestionType;
  text: string;
  options: string[];
  points: number;
  fileUrl?: string | null;
  fileContentType?: string | null;
}

export interface QuestionFull extends Question {
  correctAnswer: string;
  solutionStartSeconds?: number | null;
  analogText?: string;
  analogSource?: "MANUAL" | "BANK_TASK";
  analogBankTaskId?: number | null;
  analogExpectedAnswer?: string;
  analogFileUrl?: string | null;
  analogFileContentType?: string | null;
}

export interface SolutionVideo {
  url: string;
  contentType: string;
  startSecondsByQuestion: Record<number, number>;
}

export interface Homework {
  id: number;
  courseId: number;
  number: number;
  title: string;
  description: string;
  dueDate: string | null;
  topicId?: number | null;
  maxAttempts?: number | null;
  durationMinutes?: number | null;
  revision: number;
  questionCount: number;
}

export interface HomeworkDetails {
  id: number;
  courseId: number;
  number: number;
  title: string;
  description: string;
  dueDate: string | null;
  topicId?: number | null;
  maxAttempts?: number | null;
  durationMinutes?: number | null;
  revision: number;
  questions: Question[];
}

export interface Assignment {
  id: number;
  homeworkId: number;
  homeworkNumber: number;
  homeworkTitle: string;
  studentId: number;
  studentName: string;
  curatorId: number;
  status: string;
  grade: number | null;
  maxScore: number | null;
  dueDate: string | null;
  baseDueDate?: string | null;
  dueDateOverride?: string | null;
  correctionAvailable?: boolean;
  masteryStatus?: string | null;
  controlSessionId?: number | null;
}

export interface ControlQuestion {
  questionId: number;
  originalQuestionText: string;
  text: string;
  fileUrl: string | null;
  fileContentType: string | null;
  answer: string;
  expectedAnswer?: string | null;
  attachments: Attachment[];
}

export interface ControlSession {
  id: number;
  assignmentId: number;
  courseId: number;
  homeworkId: number;
  originalSubmissionId: number;
  correctionSubmissionId: number;
  status: "READY" | "SUBMITTED" | "MASTERED" | "NEEDS_HELP";
  curatorComment: string;
  questions: ControlQuestion[];
}

export type BankExam = "EGE" | "OGE";
export type BankDifficulty = "EASY" | "MEDIUM" | "HARD";
export type BankVisibility = "PRACTICE" | "CONTROL_ONLY";

export interface BankTask {
  id: number;
  exam: BankExam;
  taskNumber: number;
  difficulty: BankDifficulty;
  visibility: BankVisibility;
  topicId: number | null;
  topicName: string | null;
  type: QuestionType;
  text: string;
  options: string[];
  fileUrl: string | null;
  fileContentType: string | null;
  attemptCount: number;
  lastCorrect: boolean | null;
}

export interface BankTaskFull { task: BankTask; correctAnswer: string; }
export interface BankTaskPage { tasks: BankTask[]; total: number; page: number; pageSize: number; }
export interface BankTaskPageFull { tasks: BankTaskFull[]; total: number; page: number; pageSize: number; }
export interface BankAttempt { id: number; taskId: number; answer: string; isCorrect: boolean; correctAnswer: string; submittedAt: string; }
export interface BankTaskDetails { task: BankTask; attempts: BankAttempt[]; }
export interface BankTaskOption { id: number; exam: BankExam; taskNumber: number; difficulty: BankDifficulty; topicName: string | null; text: string; }

export interface Submission {
  id: number;
  assignmentId: number;
  status: string;
  autoScore: number;
  autoMaxScore: number;
  grade: number | null;
  studentComment: string;
  curatorComment: string;
  submittedAt: string;
  gradedAt: string | null;
  hasFile: boolean;
  isCorrection?: boolean;
}

export interface AnswerResult {
  questionId: number;
  questionText: string;
  questionType: QuestionType;
  answer: string;
  isCorrect: boolean | null;
  score: number;
  maxPoints: number;
  correctAnswer: string | null;
  curatorScore: number | null;
  curatorComment: string;
}

export interface SubmissionDetails {
  submission: Submission;
  answers: AnswerResult[];
  attachments: Attachment[];
}

export interface Attachment {
  id: number;
  questionId: number | null;
  originalName: string;
  contentType: string;
  sizeBytes: number;
  url: string;
}

export interface AttemptState {
  assignmentId: number;
  homeworkRevision: number;
  isCorrection: boolean;
  startedAt: string;
  expiresAt: string | null;
  serverNow: string;
  remainingSeconds: number | null;
  updatedAt: string;
  saveVersion: number;
  answers: { questionId: number; answer: string }[];
  comment: string;
  attachments: Attachment[];
}

export interface AttemptAvailability {
  canStart: boolean;
  isCorrection: boolean;
  reasonCode: string | null;
  reason: string | null;
}

export interface DraftSaved {
  updatedAt: string;
  saveVersion: number;
}

export interface StudentStats {
  studentId: number;
  studentName: string;
  enrolledCourses: number;
  assignedHomeworks: number;
  submittedHomeworks: number;
  gradedHomeworks: number;
  averageGrade: number | null;
}

export interface StudentDetail {
  student: User;
  parents: User[];
  curators: User[];
  courses: Course[];
  stats: StudentStats;
  recentAssignments: Assignment[];
}

export interface CuratorDetail {
  curator: User;
  students: User[];
  assignedHomeworks: number;
  pendingSubmissions: number;
  gradedSubmissions: number;
  recentAssignments: Assignment[];
}

export interface ParentChildStats {
  student: User;
  stats: StudentStats;
}

export interface ParentDetail {
  parent: User;
  children: ParentChildStats[];
}

export interface SystemStats {
  totalUsers: number;
  totalStudents: number;
  totalCurators: number;
  totalCourses: number;
  totalLectures: number;
  totalHomeworks: number;
  totalSubmissions: number;
  averageGrade: number | null;
}

export interface PeriodStatistics {
  from: string;
  to: string;
  totalSubmissions: number;
  firstSubmissions: number;
  assessedFirstSubmissions: number;
  averageTrialScore: number | null;
  activeStudents: number;
  trialHistory: HomeworkResult[];
}

export const STATUS_LABELS: Record<string, string> = {
  NOT_SUBMITTED: "Не сдано",
  SUBMITTED: "Сдано",
  IN_REVIEW: "На проверке",
  GRADED: "Оценено",
  RETURNED: "На доработке",
  CORRECTED: "РНО выполнена",
};

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: "Администратор",
  CURATOR: "Куратор",
  STUDENT: "Ученик",
  PARENT: "Родитель",
};

export interface Topic {
  id: number;
  name: string;
  description: string;
  color: string | null;
}

export interface HomeworkResult {
  id: number;
  homeworkTitle: string;
  score: number;
  submittedAt: string;
  topicId?: number | null;
  assessedAssignments: number;
}

export interface TopicStats {
  topic: Topic;
  totalAssignments: number;
  completedAssignments: number;
  averageScore: number | null;
  correctRate: number | null;
  evaluatedAnswers: number;
  assessedAssignments: number;
}

export interface StudentStatistics {
  averageTrialScore: number | null;
  completionRate: number;
  correctAnswersRate: number | null;
  weakestTopic: TopicStats | null;
  strongestTopic: TopicStats | null;
  topicStats: TopicStats[];
  trialHistory: HomeworkResult[];
  targetScore: number | null;
  totalAssignments: number;
  submittedAssignments: number;
  gradedAssignments: number;
  pendingAssignments: number;
  returnedAssignments: number;
  overdueAssignments: number;
  assessedAssignments: number;
  evaluatedAnswers: number;
  dueAssignments: number;
  dueCompletionRate: number | null;
  onTimeRate: number | null;
  unthemedAssignments: number;
}
