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
}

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

export const STATUS_LABELS: Record<string, string> = {
  NOT_SUBMITTED: "Не сдано",
  SUBMITTED: "Сдано",
  IN_REVIEW: "На проверке",
  GRADED: "Оценено",
  RETURNED: "На доработке",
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
