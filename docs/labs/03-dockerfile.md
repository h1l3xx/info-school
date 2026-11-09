# Лабораторная работа 3. Dockerfile

**Студент:** Маликов Александр Максимович, M4111, ИСУ 368475.

**Дата проверки:** 10.11.2026.

**Статус:** Dockerfile, многоэтапная сборка и действующие образы проверены.

## Backend

Корневой [`Dockerfile`](../../Dockerfile) содержит два этапа:

1. `eclipse-temurin:17-jdk-jammy` — JDK и Gradle Wrapper собирают fat JAR
   командой `./gradlew buildFatJar --no-daemon`.
2. `eclipse-temurin:17-jre-jammy` — в итоговый образ копируется только JAR.
   Приложение работает от пользователя `infoschool` с UID 10001, порт 8080.

JDK нужен для компиляции, а JRE достаточно для запуска. Тяжёлые инструменты
сборки не попадают в runtime-образ. Семейство Jammy выбрано для обоих этапов,
чтобы сохранить совместимую Java 17 и предсказуемое системное окружение.

Перед копированием `src` Dockerfile копирует `gradlew`, `gradle/`,
`settings.gradle.kts` и `build.gradle.kts`, затем выполняет `gradlew dependencies`.
Если меняется только исходный код, слой с разрешёнными зависимостями может
взяться из кэша. Изменение Gradle-файлов инвалидирует этот слой.

## Frontend

[`nginx/Dockerfile`](../../nginx/Dockerfile) собирает React/Vite в
`node:22-alpine`, затем копирует `dist/` в `nginx:1.27-alpine`.
Слой `npm install` стоит после копирования `package*.json` и может
кэшироваться при изменении только исходников. Node.js и исходный код сборки
не остаются в образе для раздачи сайта.

## Проверка

Для воспроизведения сборки на сервере:

```bash
cd /root/info-school
docker compose --env-file .env.production -f docker-compose.prod.yml build backend nginx
docker image inspect info-school-backend:latest --format '{{.Size}}'
docker image inspect info-school-nginx:latest --format '{{.Size}}'
```

Действующие образы были собраны и запущены на production. `docker image inspect`
показал **138 124 967 байт** для backend (около 132 MiB) и
**21 440 002 байта** для frontend/Nginx (около 20 MiB).
Раздельные этапы и эти размеры подтверждают, что JDK/Node не включены
в runtime-образы; сравнение с одноэтапной сборкой не проводилось.

## Вывод

Оба Dockerfile используют multi-stage build, кэшируют зависимости до
копирования исходников и создают компактные образы для запуска.
