# Развёртывание на Ubuntu с доменом и HTTPS

Production-контур запускается из `docker-compose.prod.yml`. Caddy принимает
запросы на портах 80/443, автоматически получает TLS-сертификат и передаёт
трафик во внутренний Nginx. PostgreSQL, Redis и MinIO наружу не публикуются.

## 1. Проверить DNS и открыть порты

У домена должна быть A-запись на публичный IPv4 сервера. Если используется
IPv6, AAAA-запись также должна вести на этот сервер. Проверка с сервера:

```bash
getent ahostsv4 your-domain.ru
curl -4 ifconfig.me
```

Адреса должны совпасть. В firewall хостинга и в UFW откройте TCP 22, 80 и 443,
а также UDP 443 для HTTP/3:

```bash
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw allow 443/udp
sudo ufw enable
```

## 2. Проверить Docker Compose

```bash
sudo systemctl enable --now docker
docker --version
docker compose version
```

Если последняя команда отсутствует:

```bash
sudo apt update
sudo apt install -y docker-compose-v2
```

Чтобы запускать Docker без `sudo` (изменение применяется после нового входа в SSH):

```bash
sudo usermod -aG docker "$USER"
newgrp docker
```

## 3. Создать production-переменные

Из корня репозитория:

```bash
cp .env.production.example .env.production
chmod 600 .env.production
nano .env.production
```

Укажите реальный домен без `https://` и `/`. Секреты можно сгенерировать так:

```bash
openssl rand -hex 32
openssl rand -base64 36
```

Для `JWT_SECRET`, БД, MinIO и администратора используйте разные значения.

## 4. Собрать и запустить

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --build
docker compose --env-file .env.production -f docker-compose.prod.yml ps
```

Первая сборка скачивает Gradle/NPM-зависимости и образы, поэтому может занять
несколько минут. Таблицы, бакеты и первый администратор создаются backend при
первом запуске.

## 5. Проверить запуск и HTTPS

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml logs --tail=100 backend caddy
curl -i https://your-domain.ru/health
```

Для выпуска сертификата домен уже должен резолвиться на сервер, а порты 80/443
должны быть доступны из интернета. Статус `200` у `/health` означает, что цепочка
Caddy → Nginx → Ktor работает.

## Обновление приложения

```bash
git pull --ff-only
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --build
docker image prune -f
```

Docker volumes с PostgreSQL, Redis, MinIO и сертификатами при обновлении
сохраняются. Не запускайте `down -v`: ключ `-v` удалит данные.

## Диагностика

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml ps
docker compose --env-file .env.production -f docker-compose.prod.yml logs -f --tail=200
sudo ss -lntup | grep -E ':(22|80|443)\\b'
```

Если сертификат не выпускается, сначала проверьте DNS, firewall провайдера и
отсутствие Apache/Nginx на хосте, уже занимающего порты 80/443.

## Мониторинг

Добавьте отдельный сильный `GRAFANA_ADMIN_PASSWORD` в `.env.production`
(логин `admin`) до первого запуска Grafana. Из корня репозитория:

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml up -d \
  prometheus grafana node-exporter postgres-exporter redis-exporter blackbox-exporter
docker compose --env-file .env.production -f docker-compose.prod.yml build nginx
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --no-deps nginx
```

В админском меню появится кнопка «Мониторинг», открывающая
`https://<DOMAIN>/grafana/d/egepolis-infra/` в новой вкладке. Grafana требует
отдельного входа; доступ к прямому URL не определяется ролью в учебной платформе.
Дашборд создаётся автоматически. Prometheus и экспортёры доступны только внутри Docker-сети;
метрики Ktor на `/metrics` также не проксируются Nginx. Данные Prometheus
хранятся не более 14 дней и 8 ГБ. Том Grafana хранит пользователей и настройки.

Проверка источников данных:

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml exec -T prometheus \
  promtool check config /etc/prometheus/prometheus.yml
docker compose --env-file .env.production -f docker-compose.prod.yml ps
```
