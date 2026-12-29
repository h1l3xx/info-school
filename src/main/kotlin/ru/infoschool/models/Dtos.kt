package ru.infoschool.models

import kotlinx.serialization.Serializable

// ---------- Auth ----------

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class TokenResponse(val accessToken: String, val refreshToken: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

// ---------- Users ----------

@Serializable
data class CreateUserRequest(
    val email: String,
    val password: String,
    val fullName: String,
    val role: String,
    val curatorId: Long? = null, // Для студентов: автоматическое назначение куратора
    val targetScore: Int? = null, // Целевой балл для студентов
)

@Serializable
data class UpdateUserRequest(
    val fullName: String? = null,
    val password: String? = null,
    val active: Boolean? = null,
    val targetScore: Int? = null,
    val clearTargetScore: Boolean = false,
)

@Serializable
data class UserDto(
    val id: Long,
    val email: String,
    val fullName: String,
    val role: String,
    val active: Boolean,
    val targetScore: Int? = null,
)

@Serializable
data class LinkParentRequest(val parentId: Long, val studentId: Long)

@Serializable
data class AssignCuratorRequest(val curatorId: Long, val studentId: Long)

@Serializable
data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String,
)

// ---------- Courses / lectures ----------

@Serializable
data class CourseRequest(val title: String, val description: String)

@Serializable
data class CourseDto(val id: Long, val title: String, val description: String)

@Serializable
data class EnrollRequest(val studentId: Long)

@Serializable
data class LectureDto(
    val id: Long,
    val courseId: Long,
    val title: String,
    val description: String,
    val contentType: String,
    val sizeBytes: Long,
)

@Serializable
data class FileLinkDto(val url: String, val expiresInSeconds: Long)

// ---------- Homework ----------

@Serializable
data class QuestionRequest(
    /** Передаётся при редактировании, чтобы сохранить существующее вложение. */
    val id: Long? = null,
    /** SINGLE_CHOICE | TEXT_AUTO | TEXT_OPEN */
    val type: String,
    val text: String,
    val options: List<String> = emptyList(),
    /** Для SINGLE_CHOICE — индекс правильного варианта, для TEXT_AUTO — эталонная строка. */
    val correctAnswer: String = "",
    val points: Int = 1,
    val keepExistingFile: Boolean = true,
    val solutionStartSeconds: Int? = null,
    val analogText: String = "",
    val analogSource: String = "MANUAL",
    val analogBankTaskId: Long? = null,
    val analogExpectedAnswer: String = "",
    val keepExistingAnalogFile: Boolean = true,
)

@Serializable
data class HomeworkRequest(
    val courseId: Long,
    val title: String,
    val description: String,
    /** Ревизия, которую редактировал администратор; защищает от перезаписи чужих правок. */
    val expectedRevision: Int? = null,
    val dueDate: String? = null,
    val topicId: Long? = null,
    val maxAttempts: Int? = null,
    /** null — обычное ДЗ без таймера. */
    val durationMinutes: Int? = null,
    val questions: List<QuestionRequest> = emptyList(),
    val keepExistingSolutionVideo: Boolean = true,
)

/** Вопрос для ученика — без эталонного ответа. */
@Serializable
data class QuestionDto(
    val id: Long,
    val type: String,
    val text: String,
    val options: List<String>,
    val points: Int,
    val fileUrl: String? = null,
    val fileContentType: String? = null,
)

/** Вопрос для админа/куратора — с эталонным ответом. */
@Serializable
data class QuestionFullDto(
    val id: Long,
    val type: String,
    val text: String,
    val options: List<String>,
    val correctAnswer: String,
    val points: Int,
    val fileUrl: String? = null,
    val fileContentType: String? = null,
    val solutionStartSeconds: Int? = null,
    val analogText: String = "",
    val analogSource: String = "MANUAL",
    val analogBankTaskId: Long? = null,
    val analogExpectedAnswer: String = "",
    val analogFileUrl: String? = null,
    val analogFileContentType: String? = null,
)

@Serializable
data class ControlQuestionDto(
    val questionId: Long,
    val originalQuestionText: String,
    val text: String,
    val fileUrl: String? = null,
    val fileContentType: String? = null,
    val answer: String = "",
    /** Заполняется только в ответе куратору. */
    val expectedAnswer: String? = null,
    val attachments: List<AttachmentDto> = emptyList(),
)

@Serializable
data class ControlSessionDto(
    val id: Long,
    val assignmentId: Long,
    val courseId: Long,
    val homeworkId: Long,
    val originalSubmissionId: Long,
    val correctionSubmissionId: Long,
    val status: String,
    val curatorComment: String = "",
    val questions: List<ControlQuestionDto>,
)

@Serializable
data class SubmitControlRequest(val answers: List<AnswerRequest>)

@Serializable
data class ReviewControlRequest(val status: String, val comment: String = "", val followupHomeworkId: Long? = null)

@Serializable
data class BankTaskRequest(
    val exam: String,
    val taskNumber: Int,
    val difficulty: String,
    val visibility: String = "PRACTICE",
    val topicId: Long? = null,
    val type: String,
    val text: String,
    val options: List<String> = emptyList(),
    val correctAnswer: String,
    val keepExistingFile: Boolean = true,
)

@Serializable
data class BankTaskDto(
    val id: Long,
    val exam: String,
    val taskNumber: Int,
    val difficulty: String,
    val visibility: String = "PRACTICE",
    val topicId: Long? = null,
    val topicName: String? = null,
    val type: String,
    val text: String,
    val options: List<String>,
    val fileUrl: String? = null,
    val fileContentType: String? = null,
    val attemptCount: Int = 0,
    val lastCorrect: Boolean? = null,
)

@Serializable
data class BankTaskFullDto(val task: BankTaskDto, val correctAnswer: String)

@Serializable
data class BankTaskPageDto(val tasks: List<BankTaskDto>, val total: Long, val page: Int, val pageSize: Int)

@Serializable
data class BankTaskPageFullDto(val tasks: List<BankTaskFullDto>, val total: Long, val page: Int, val pageSize: Int)

@Serializable
data class BankAttemptRequest(val answer: String)

@Serializable
data class BankAttemptDto(
    val id: Long,
    val taskId: Long,
    val answer: String,
    val isCorrect: Boolean,
    val correctAnswer: String,
    val submittedAt: String,
)

@Serializable
data class BankTaskDetailsDto(val task: BankTaskDto, val attempts: List<BankAttemptDto>)

@Serializable
data class BankTaskOptionDto(
    val id: Long,
    val exam: String,
    val taskNumber: Int,
    val difficulty: String,
    val topicName: String? = null,
    val text: String,
)

@Serializable
data class SolutionVideoDto(
    val url: String,
    val contentType: String,
    val startSecondsByQuestion: Map<Long, Int>,
)

@Serializable
data class HomeworkDto(
    val id: Long,
    val courseId: Long,
    val number: Int,
    val title: String,
    val description: String,
    val dueDate: String?,
    val topicId: Long? = null,
    val maxAttempts: Int? = null,
    val durationMinutes: Int? = null,
    val revision: Int = 1,
    val questionCount: Int = 0,
)

@Serializable
data class HomeworkDetailsDto(
    val id: Long,
    val courseId: Long,
    val number: Int,
    val title: String,
    val description: String,
    val dueDate: String?,
    val topicId: Long? = null,
    val maxAttempts: Int? = null,
    val durationMinutes: Int? = null,
    val revision: Int = 1,
    val questions: List<QuestionDto>,
)

// ---------- Ответы ученика ----------

@Serializable
data class AnswerRequest(
    val questionId: Long,
    /** Для SINGLE_CHOICE — индекс варианта строкой, иначе текст ответа. */
    val answer: String,
)

@Serializable
data class SubmitAnswersRequest(
    val answers: List<AnswerRequest>,
    val comment: String = "",
)

@Serializable
data class SaveDraftRequest(
    val revision: Int,
    val answers: List<AnswerRequest>,
    val comment: String = "",
    val saveVersion: Long = 0,
)

@Serializable
data class DraftSavedDto(val updatedAt: String, val saveVersion: Long)

@Serializable
data class AttachmentDto(
    val id: Long,
    val questionId: Long? = null,
    val originalName: String,
    val contentType: String,
    val sizeBytes: Long,
    val url: String,
)

@Serializable
data class AttemptStateDto(
    val assignmentId: Long,
    val homeworkRevision: Int,
    val isCorrection: Boolean = false,
    val startedAt: String,
    val expiresAt: String? = null,
    val serverNow: String,
    val remainingSeconds: Long? = null,
    val updatedAt: String,
    val saveVersion: Long = 0,
    val answers: List<AnswerRequest> = emptyList(),
    val comment: String = "",
    val attachments: List<AttachmentDto> = emptyList(),
)

@Serializable
data class AnswerResultDto(
    val questionId: Long,
    val questionText: String,
    val questionType: String,
    val answer: String,
    /** null — открытый вопрос, ждёт проверки куратором. */
    val isCorrect: Boolean? = null,
    val score: Int,
    val maxPoints: Int,
    /** Эталон показывается только куратору/админу. */
    val correctAnswer: String? = null,
    /** Оценка и комментарий куратора для открытых вопросов. */
    val curatorScore: Int? = null,
    val curatorComment: String = "",
)

@Serializable
data class AssignHomeworkRequest(
    val homeworkId: Long,
    val studentId: Long,
    val curatorId: Long,
)

@Serializable
data class BulkAssignHomeworkRequest(
    val homeworkId: Long,
    val assignments: List<Assignment>,
) {
    @Serializable
    data class Assignment(
        val studentId: Long,
        val curatorId: Long,
    )
}

@Serializable
data class AssignmentDto(
    val id: Long,
    val homeworkId: Long,
    val homeworkNumber: Int,
    val homeworkTitle: String,
    val studentId: Long,
    val studentName: String,
    val curatorId: Long,
    val status: String,
    val grade: Int?,
    val maxScore: Int?,
    /** Эффективный срок: индивидуальный, если он задан, иначе общий. */
    val dueDate: String?,
    val baseDueDate: String? = null,
    val dueDateOverride: String? = null,
    val correctionAvailable: Boolean = false,
    val masteryStatus: String? = null,
    val controlSessionId: Long? = null,
)

@Serializable
data class SubmissionDto(
    val id: Long,
    val assignmentId: Long,
    val status: String,
    val autoScore: Int,
    val autoMaxScore: Int,
    val grade: Int?,
    val studentComment: String,
    val curatorComment: String,
    val submittedAt: String,
    val gradedAt: String?,
    val hasFile: Boolean = false,
    val isCorrection: Boolean = false,
)

@Serializable
data class AttemptAvailabilityDto(
    val canStart: Boolean,
    val isCorrection: Boolean = false,
    val reasonCode: String? = null,
    val reason: String? = null,
)

@Serializable
data class UpdateAssignmentDeadlineRequest(val dueDate: String? = null)

@Serializable
data class SubmissionDetailsDto(
    val submission: SubmissionDto,
    val answers: List<AnswerResultDto>,
    val attachments: List<AttachmentDto> = emptyList(),
)

@Serializable
data class QuestionReview(
    val questionId: Long,
    val curatorScore: Int?,
    val curatorComment: String = "",
)

@Serializable
data class ReviewRequest(
    val status: String,
    val grade: Int? = null,
    val comment: String? = null,
    /** Оценки по открытым вопросам. */
    val questionReviews: List<QuestionReview> = emptyList(),
)

// ---------- Statistics ----------

@Serializable
data class StudentStatsDto(
    val studentId: Long,
    val studentName: String,
    val enrolledCourses: Long,
    val assignedHomeworks: Long,
    val submittedHomeworks: Long,
    val gradedHomeworks: Long,
    val averageGrade: Double?,
)

@Serializable
data class SystemStatsDto(
    val totalUsers: Long,
    val totalStudents: Long,
    val totalCurators: Long,
    val totalCourses: Long,
    val totalLectures: Long,
    val totalHomeworks: Long,
    val totalSubmissions: Long,
    val averageGrade: Double?,
)

@Serializable
data class StudentDetailDto(
    val student: UserDto,
    val parents: List<UserDto>,
    val curators: List<UserDto>,
    val courses: List<CourseDto>,
    val stats: StudentStatsDto,
    /** Полный список назначений; имя поля сохранено для совместимости с клиентами API. */
    val recentAssignments: List<AssignmentDto>,
)

@Serializable
data class CuratorDetailDto(
    val curator: UserDto,
    val students: List<UserDto>,
    val assignedHomeworks: Long,
    val pendingSubmissions: Long,
    val gradedSubmissions: Long,
    val recentAssignments: List<AssignmentDto>,
)

@Serializable
data class ParentChildStats(
    val student: UserDto,
    val stats: StudentStatsDto,
)

@Serializable
data class ParentDetailDto(
    val parent: UserDto,
    val children: List<ParentChildStats>,
)

@Serializable
data class TopicDto(
    val id: Long,
    val name: String,
    val description: String,
    val color: String?,
)

@Serializable
data class TopicRequest(
    val name: String,
    val description: String = "",
    val color: String? = null,
)

@Serializable
data class HomeworkResultDto(
    val id: Long,
    val homeworkTitle: String,
    /** Процент от полного максимума исторической версии ДЗ, без округления. */
    val score: Double,
    val submittedAt: String,
    val topicId: Long?,
    val assessedAssignments: Int = 1,
)

@Serializable
data class PeriodStatisticsDto(
    val from: String,
    val to: String,
    val totalSubmissions: Int,
    val firstSubmissions: Int,
    val assessedFirstSubmissions: Int,
    val averageTrialScore: Double?,
    val activeStudents: Int,
    val trialHistory: List<HomeworkResultDto>,
)

@Serializable
data class StudentStatisticsDto(
    val averageTrialScore: Double?,
    val completionRate: Double,
    /** Доля набранных баллов в проверенных ответах первой попытки, включая открытые. */
    val correctAnswersRate: Double?,
    val weakestTopic: TopicStatsDto?,
    val strongestTopic: TopicStatsDto?,
    val topicStats: List<TopicStatsDto>,
    val trialHistory: List<HomeworkResultDto>,
    val targetScore: Int?,
    val totalAssignments: Int = 0,
    val submittedAssignments: Int = 0,
    val gradedAssignments: Int = 0,
    val pendingAssignments: Int = 0,
    val returnedAssignments: Int = 0,
    val overdueAssignments: Int = 0,
    val assessedAssignments: Int = 0,
    val evaluatedAnswers: Int = 0,
    val dueAssignments: Int = 0,
    val dueCompletionRate: Double? = null,
    val onTimeRate: Double? = null,
    val unthemedAssignments: Int = 0,
)

@Serializable
data class TopicStatsDto(
    val topic: TopicDto,
    val totalAssignments: Int,
    val completedAssignments: Int,
    val averageScore: Double?,
    val correctRate: Double?,
    val evaluatedAnswers: Int = 0,
    val assessedAssignments: Int = 0,
)

@Serializable
data class ErrorResponse(val error: String)
