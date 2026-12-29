# Информационная платформа обучения

Веб-система для организации образовательного процесса (см. `plan.md`).
Стек: **Kotlin + Ktor 3 (Netty)** backend, **React + Vite + TypeScript** frontend,
PostgreSQL, Redis, Garage (S3 в production), Nginx. Локальная среда использует MinIO.

Отчёты о развёртывании: [шесть лабораторных работ](docs/labs/README.md).

Учебный Kubernetes-контур: [Terraform, K3s и GitHub Actions](infra/README.md).
Отдельный [отчёт по кластеру](docs/cluster-report.md) содержит фактический статус
проверок и список доказательств для сдачи. Он разворачивается отдельно от
действующего Docker Compose, на двух KVM-машинах Control и Worker.

## Архитектура

```
Браузер ──HTTPS──> Caddy ──> Nginx ──┬──> React SPA (статика)
                                     ├──> Ktor Backend ──> PostgreSQL (данные)
                                     │        └──> Redis (кэш, сессии, rate limit)
                                     └──> Garage (S3) <── файлы по presigned-ссылкам
```

## Домашние задания

ДЗ — это тест из вопросов трёх типов:

- **Выбор варианта** (`SINGLE_CHOICE`) — проверяется автоматически;
- **Короткий ответ** (`TEXT_AUTO`) — сравнивается с эталоном автоматически
  (без учёта регистра и лишних пробелов);
- **Открытый вопрос** (`TEXT_OPEN`) — свободное поле, проверяется куратором.

При отправке решения закрытые вопросы проверяются сразу, ученик видит баллы
автопроверки. Куратор видит ответы, результаты автопроверки и эталоны,
проверяет открытые вопросы и выставляет **итоговую оценку** с комментарием.

- Ответы и комментарий автоматически сохраняются в серверный черновик и локально
  в браузере; после перезагрузки работа восстанавливается.
- Для ДЗ можно задать серверный таймер. Просроченный черновик автоматически
  отправляется, даже если вкладка закрыта.
- К решению можно приложить до пяти изображений PNG/JPEG/WebP/GIF по 10 МБ.
- К вопросу администратор может прикрепить файл: изображение, MP4/WebM, PDF, PPTX,
  форматы Excel и Word (включая книги и шаблоны с макросами), CSV/TSV,
  ODS/ODT, RTF или TXT. Для загрузки ДЗ действует предел 2 ГБ на запрос.
- Редактирование ДЗ создаёт новую ревизию вопросов: уже начатые и отправленные
  попытки продолжают использовать свою исходную ревизию.
- Куратор может фильтровать назначения по номеру ДЗ и статусу.

- **Авторизация**: JWT (access 30 мин) + refresh-токены с ротацией, хранятся в Redis.
- **RBAC**: роли `ADMIN`, `CURATOR`, `STUDENT`, `PARENT`; проверка на уровне маршрутов.
- **Пароли**: bcrypt (cost 10).
- **Файлы**: лекции и решения хранятся в S3-совместимом хранилище; backend проверяет
  права и выдаёт временную presigned-ссылку, файл отдаёт Nginx + Garage
  (backend не участвует в передаче).
- **Rate limiting**: Redis — 10 запросов входа/мин по IP и нарастающие паузы
  после неверных паролей; API — 300 запросов/мин на вошедшего пользователя,
  общий предел 1200/мин по IP; без токена — 300/мин по IP. Файлы и видео
  по presigned-ссылкам передаются без участия backend.
- **Кэш**: список курсов кэшируется в Redis на 5 минут.

## Запуск

### Docker (рекомендуется)

```bash
docker compose up -d --build
```

Поднимает backend, PostgreSQL 17, Redis 7, MinIO и Nginx с собранным фронтендом (порт 80).
Секреты задаются переменными окружения или файлом `.env`:

```
DB_PASSWORD=...
JWT_SECRET=...            # длинная случайная строка!
MINIO_USER=...
MINIO_PASSWORD=...
ADMIN_EMAIL=admin@example.com
ADMIN_PASSWORD=...
S3_PUBLIC_ENDPOINT=https://example.com/s3
```

При первом старте автоматически создаются таблицы, S3-бакеты и учётная запись администратора.
В production используется Garage с отдельными ключами приложения (чтение и запись)
и подписания ссылок (только чтение). Настройка и проверка описаны в
[инструкции по хранилищу](docs/storage.md). MinIO остаётся только в локальной
среде разработки.
Публичный маршрут `/s3/` разрешает только GET и HEAD.

### Локально (разработка)

Нужны запущенные PostgreSQL, Redis и MinIO (можно из compose: `docker compose up -d postgres redis minio`), затем:

```bash
./gradlew run                # backend на :8080
cd frontend && npm install && npm run dev   # frontend на :5173 (проксирует /api на :8080)
```

## Основные эндпоинты

| Метод | Путь | Роль | Описание |
|---|---|---|---|
| POST | `/api/auth/login` | — | Вход, выдача JWT + refresh |
| POST | `/api/auth/refresh` | — | Обновление токенов (с ротацией) |
| POST | `/api/auth/logout` | — | Отзыв refresh-токена |
| GET | `/api/auth/me` | любая | Текущий пользователь |
| GET/POST/PUT/DELETE | `/api/admin/users` | ADMIN | Управление пользователями |
| POST/DELETE | `/api/admin/parent-links` | ADMIN | Связь родитель—ученик |
| POST/PUT/DELETE | `/api/admin/courses` | ADMIN | Управление курсами |
| POST | `/api/admin/courses/{id}/lectures` | ADMIN | Загрузка лекции (multipart) |
| POST | `/api/admin/courses/{id}/enrollments` | ADMIN | Запись ученика на курс |
| POST | `/api/admin/homeworks` | ADMIN | Создание ДЗ с вопросами теста |
| PUT | `/api/admin/homeworks/{id}` | ADMIN | Новая ревизия существующего ДЗ |
| GET | `/api/admin/homeworks/{id}/questions` | ADMIN | Вопросы с эталонами |
| POST | `/api/admin/homeworks/assign` | ADMIN | Назначение ДЗ ученику + куратору |
| GET | `/api/admin/stats`, `/api/admin/stats/students/{id}` | ADMIN | Статистика |
| GET | `/api/courses`, `/api/courses/{id}`, `/api/courses/{id}/homeworks` | любая | Каталог курсов |
| GET | `/api/curator/assignments` | CURATOR | Назначенные на проверку ДЗ |
| GET | `/api/curator/assignments/{id}/submissions` | CURATOR | Решения по назначению |
| GET | `/api/curator/submissions/{id}` | CURATOR | Ответы + автопроверка + эталоны |
| GET | `/api/curator/submissions/{id}/file` | CURATOR | Ссылка на файл решения |
| POST | `/api/curator/submissions/{id}/review` | CURATOR | Итоговая оценка/статус/комментарий |
| GET | `/api/student/courses` | STUDENT | Мои курсы |
| GET | `/api/student/courses/{id}/lectures` | STUDENT | Лекции курса |
| GET | `/api/student/lectures/{id}/file` | STUDENT | Presigned-ссылка на лекцию |
| GET | `/api/student/assignments` | STUDENT | Мои ДЗ |
| GET | `/api/student/assignments/{id}/homework` | STUDENT | Вопросы теста (без эталонов) |
| POST | `/api/student/assignments/{id}/attempt/start` | STUDENT | Начать/продолжить попытку и таймер |
| GET/PUT | `/api/student/assignments/{id}/draft` | STUDENT | Загрузить/автосохранить черновик |
| POST/DELETE | `/api/student/assignments/{id}/attachments` | STUDENT | Изображения текущей попытки |
| POST | `/api/student/assignments/{id}/submissions` | STUDENT | Отправка ответов (JSON, автопроверка) |
| GET | `/api/student/submissions/{id}` | STUDENT | Детали своего решения |
| GET | `/api/student/stats` | STUDENT | Моя успеваемость |
| GET | `/api/parent/children` | PARENT | Мои дети |
| GET | `/api/parent/children/{id}/stats` | PARENT | Успеваемость ребёнка |
| GET | `/api/parent/children/{id}/assignments` | PARENT | ДЗ ребёнка |
| GET | `/health` | — | Проверка живости |
| GET | `/version` | — | Версия backend и SHA сборки; `/version.json` — frontend |

## Структура проекта

```
src/main/kotlin/ru/infoschool/   # backend
├── Application.kt          # точка входа, плагины, маршрутизация
├── config/AppConfig.kt     # типизированная конфигурация
├── db/                     # таблицы Exposed, HikariCP
├── models/Dtos.kt          # DTO запросов/ответов
├── redis/RedisService.kt   # сессии, кэш, rate limiting
├── routes/                 # маршруты по ролям
├── security/               # JWT, bcrypt, RBAC
├── services/               # бизнес-логика (автопроверка — HomeworkService)
└── storage/                # S3, валидация файлов

frontend/src/                    # frontend (React + Vite + TS)
├── api.ts                  # клиент API: JWT, авто-refresh токенов
├── auth.tsx                # контекст авторизации
├── App.tsx                 # роутинг и навигация по ролям
└── pages/
    ├── admin/               # пользователи, курсы, конструктор тестов, статистика
    ├── student/             # курсы, лекции, прохождение тестов, успеваемость
    ├── curator/             # проверка решений, итоговые оценки
    └── parent/              # успеваемость ребёнка
```

Рекомендуемая конфигурация сервера — в `SERVER.md`.

Перед выкладкой на существующую PostgreSQL сделайте резервную копию и примените миграцию
`scripts/migrations/2026-09-20_homework_workflow.sql` до запуска новой версии;
при чистой установке таблицы и колонки создаются автоматически. После миграции следует пересобрать одновременно
backend и frontend, поскольку контракт ДЗ и решения расширен ревизиями и вложениями.

Проверка перед релизом:

```bash
./gradlew test
cd frontend
npm test
npm run build
```
