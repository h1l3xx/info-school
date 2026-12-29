# Объектное хранилище production

Production использует Garage 2.5.0 как S3-совместимое хранилище. Приложение пишет
файлы во внутренний `http://garage:3900`, а Nginx выдаёт только GET/HEAD по
временным подписанным ссылкам через `/s3/`. На хосте порты Garage не опубликованы.
Бакеты: `lectures`, `submissions`, `homeworks`. Для подписания ссылок используется
отдельный ключ только с правом чтения; ключ приложения имеет права чтения, записи
и управления бакетами.

Конфигурация `/root/info-school/garage/garage.toml` и ключи в
`/root/info-school/.env.production` создаются на сервере с правами 600. В Git
секреты не сохраняются. Данные и метаданные Garage лежат в именованных томах
`garagedata` и `garagemeta`; для восстановления нужны **оба** тома.

## Проверка после изменения

```bash
cd /root/info-school
docker compose -f docker-compose.prod.yml --env-file .env.production ps garage backend nginx
docker exec info-school-garage-1 /garage status
curl -fsS https://egepolis.ru/health
curl -fsS https://egepolis.ru/ready
```

Проверять загрузку, скачивание и перемотку видео (HTTP Range 206) через сайт.
Анонимный или неподписанный GET к `/s3/` должен вернуть 403, запись через
публичный маршрут — 403. Для студенческих файлов Nginx выставляет `attachment`,
`nosniff` и CSP `sandbox`.

## Резервное копирование

После полной сверки 751 объекта старый том MinIO удалён: второй копии файлов на
сервере нет. Garage использует два тома, `garagedata` и `garagemeta`; оба нужны
для восстановления. Дамп PostgreSQL не содержит файлов.

Garage на одном сервере использует `replication_factor = 1`: отказ диска или
хоста может привести к потере данных. Регулярную внешнюю копию обоих томов в
независимом хранилище ещё нужно настроить. Снимок метаданных Garage можно
создать командой `docker exec info-school-garage-1 /garage meta snapshot`;
он не заменяет копию данных.
