# Лабораторная работа 4. Docker Compose

**Студент:** Маликов Александр Максимович, M4111, ИСУ 368475.

**Дата проверки:** 10.11.2026.

**Статус:** сервисы, сеть, доступность БД и том проверены.

## Состав проекта

Локальный [`docker-compose.yml`](../../docker-compose.yml) и production
[`docker-compose.prod.yml`](../../docker-compose.prod.yml) описывают backend,
PostgreSQL, Redis, MinIO и Nginx. В production добавлены Caddy для HTTPS и
сервисы мониторинга: всего **12 работающих контейнеров**. React frontend
собирается в образ Nginx и раздаётся сервисом `nginx`, поэтому отдельного
контейнера с именем `frontend` нет.

`backend` получает `DATABASE_URL=jdbc:postgresql://postgres:5432/infoschool`.
Имя `postgres` разрешается внутренним DNS Compose. Порт PostgreSQL не
публикуется наружу; публичные 80/443 принимает Caddy.

## Проверка связи

```bash
cd /root/info-school
docker compose --env-file .env.production -f docker-compose.prod.yml ps
docker compose --env-file .env.production -f docker-compose.prod.yml exec -T backend getent hosts postgres
docker compose --env-file .env.production -f docker-compose.prod.yml exec -T postgres pg_isready -U infoschool
curl -fsS https://egepolis.ru/ready
```

Наблюдения: `backend` и `postgres` подключены к сети `info-school_default`;
из backend имя `postgres` разрешилось во внутренний адрес `172.18.0.3`.
`pg_isready` ответил `accepting connections`, а `/ready` вернул HTTP **200**.
В коде `/ready` дополнительно проверяет PostgreSQL, Redis и хранилище,
поэтому это подтверждает рабочее подключение backend к зависимостям.

## Данные в volume

У контейнера PostgreSQL проверен mount
`info-school_pgdata -> /var/lib/postgresql/data`. Redis и MinIO также
используют именованные тома `redisdata` и `miniodata` в Compose.
Данные PostgreSQL размещены вне файловой системы контейнера.
Разрушительную проверку пересозданием базы на production не проводили;
сохранность данных после такого действия следует проверять на тестовом стенде.

## Вывод

Все основные сервисы запущены, backend видит БД по внутренней сети,
проверка готовности проходит, данные БД смонтированы в именованный том.
