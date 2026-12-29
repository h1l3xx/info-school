# Info School: Terraform, Kubernetes и CI/CD

**Студент:** Маликов Александр Максимович. **Группа:** M4111. **ИСУ:** 368475.

**Подготовка и проверка:** 28–30.12.2026 (MSK).

**Git:** [github.com/h1l3xx/info-school](https://github.com/h1l3xx/info-school).

Стенд развёрнут: две отдельные KVM-машины с K3s, приложение, БД и мониторинг.
Оба узла `Ready`. Deploy runner зарегистрирован и находится `online`.
Исходники и инфраструктура отправлены в `main`. Оба pipeline успешно
развернули версии 1.1.0 и 1.2.0. Обновление 1.2.0 после изменения кода и push
прошло без ручного вмешательства в приложение или кластер.

## 1. Архитектура и работа приложения

Info School — платформа обучения с ролями администратора, куратора, ученика
и родителя. Администратор создаёт курсы и задания, ученик проходит тесты,
куратор проверяет открытые ответы, родитель просматривает успеваемость.

```mermaid
flowchart LR
    Browser[Браузер] --> Tunnel[SSH-туннель]
    Tunnel --> Frontend[Nginx и React SPA]
    Frontend --> Backend[Kotlin и Ktor]
    Backend --> DB[(PostgreSQL)]
    Backend --> Redis[(Redis)]
    Backend --> Garage[(Garage S3)]
    Frontend -->|подписанные GET и HEAD| Garage
    Prometheus[Prometheus] -->|ServiceMonitor| Backend
    Prometheus --> Exporters[node-exporter на двух VM]
    Prometheus --> KSM[Kubernetes API и kube-state-metrics]
    Grafana[Grafana] --> Prometheus
    Prometheus --> Alertmanager[Alertmanager]
```

| Компонент | Технологии и запуск |
|---|---|
| Frontend | React, TypeScript, Vite; многоэтапный Dockerfile, Nginx, Deployment с 2 репликами |
| Backend | Kotlin, Ktor 3, Java 17, Exposed/HikariCP; Deployment, `/health`, `/ready`, `/metrics`, `/version` |
| БД | PostgreSQL 17, StatefulSet и PVC `local-path` |
| Кэш и сессии | Redis 7, StatefulSet, AOF и PVC |
| Файлы | Garage 2.5.0, StatefulSet, PVC для данных и метаданных |
| Инфраструктура | Terraform 1.10.5, libvirt 0.8.3, Ubuntu 24.04.5, K3s v1.36.8+k3s1 |
| CI/CD | GitHub Actions, GitHub-hosted сборки, GHCR, deploy runner внутри учебной VM |
| Мониторинг | kube-prometheus-stack 96.11.1: Prometheus, Grafana, Alertmanager, node-exporter, kube-state-metrics |

Подробности: [README приложения](../README.md), [инструкция стенда](../infra/README.md).
Тестовый курс создан в новой учебной БД до обновления обоих образов по digest.
После rollout запись с `id=1` сохранилась — это проверено через API и интерфейс.
Production-база для демонстрации не копировалась.

![Учебный курс после обновления образов](cluster-evidence/05-application.jpg)

## 2. Git и инфраструктурный код

В ветке `main` находятся исходники и вся конфигурация:

- [Terraform и cloud-init](../infra/terraform/main.tf), lock-файл провайдера;
- [Kubernetes manifests](../infra/k8s/base/kustomization.yaml): Deployment, StatefulSet, Service, PVC, ConfigMap, probes, requests/limits;
- [workflow GitHub Actions](../.github/workflows/cluster.yml);
- [Helm values](../infra/monitoring/values.yaml), ServiceMonitor и dashboard Grafana;
- [скрипты](../infra/scripts/) начальной настройки, рендеринга, выкладки и сбора результатов.

Исходники и конфигурация опубликованы в `main`; теги `v1.1.0` и `v1.2.0`
указывают на автоматически развёрнутые релизы. Репозиторий приватный:
для сдачи преподавателю потребуется доступ. Контейнерные образы открыты
для публичного скачивания. Секреты, tfvars/state, kubeconfig и локальные
артефакты исключены из Git и Docker build context.

## 3. Окружение из двух машин

Существующий физический сервер `5.182.4.120` (Egepolis) имеет 12 логических CPU,
31 GiB RAM и поддержку `/dev/kvm`. До подготовки было около 19 GiB доступной RAM
и 329 GiB свободного диска. Учебный каталог — `/root/info-school-cluster`.

| VM | Назначение | IP | vCPU / RAM | Диск |
|---|---|---|---|---|
| school-control | K3s server / Control | 10.77.0.10 | 2 / 4 GiB | 20 GiB |
| school-worker | K3s agent / Worker | 10.77.0.11 | 4 / 8 GiB | 50 GiB |

Terraform создаёт сеть NAT `10.77.0.0/24`, storage pool, два диска, два cloud-init
ISO и два домена. Ubuntu cloud image проверен по официальному SHA256:

```text
8b30889c4dd7210ebb9a875fb57ea0a678064afcbeea2c73fc921352dacf8757
```

Финальный `terraform plan -detailed-exitcode` завершился с кодом **0**:

```text
No changes. Your infrastructure matches the configuration.
```

Реальные пути дисков и QCOW2-драйвер проверены по XML libvirt. Провайдер 0.8.3
читает `file` обратно как `volume_id` того же managed volume; из сравнения
attachment исключены только эти два поля, а диски управляются `libvirt_volume`.
Произвольное ручное переназначение attachment такой проверкой не обнаруживается.

```text
school-control  Ready  control-plane  v1.36.8+k3s1  10.77.0.10
school-worker   Ready  <none>         v1.36.8+k3s1  10.77.0.11
```

Worker запущен именно как K3s agent и имеет label `infoschool/role=worker`.
`<none>` в стандартной колонке ROLES не означает отсутствие Worker.

На том же сервере продолжает работать `https://egepolis.ru` в Docker Compose.
Его `.env.production`, БД, S3-тома и конфигурация Caddy не менялись.
Публичные 80/443 не переданы Kubernetes; стенд доступен через SSH-туннель.
На хост установлены KVM/libvirt; при первоначальной установке apt обновил часть
зависимостей ОС. Docker и production-контейнеры не перезапускались, сервер
не перезагружался. После запуска VM и нескольких rollout `/health` и `/ready`
production отвечали HTTP **200**, счётчики рестартов контейнеров остались **0**.
Это точечные проверки, непрерывный SLA ими не доказывается.

Две VM на одном физическом сервере не защищают от отказа этого сервера.
PostgreSQL, Redis и Garage однорепличные, PVC локальны. Это учебная конфигурация,
без отказоустойчивости БД и автоматического восстановления при потере Worker.

## 4. Контейнеры и CI/CD

Схема pipeline:

```text
PR → backend tests + frontend tests/build + Terraform/Kustomize/Helm validation
push main → те же проверки → build backend и frontend → GHCR
          → deploy по digest → rollout status → /ready → обе /version
```

Каждый образ получает тег полного Git SHA, OCI metadata и версию из `VERSION`.
В Deployment передаётся immutable digest, а не изменяемый `latest`.
Deploy job работает на runner `infoschool-k8s-control` внутри Control VM,
под пользователем `runner` без sudo. На production Docker host runner не установлен.

Service account `github-deployer` ограничен namespace `info-school`.
Проверки `can-i get secrets -n info-school` и `can-i get nodes` вернули **no**.
Сценарий `deploy.sh` успешно прошёл с этими правами: apply, rollout обоих
Deployment, проверка readiness и совпадения ревизий backend/frontend.
GitHub runner имеет статус **online**, label `infoschool-k8s`.
Environment `cluster-lab` создан без обязательного ручного gate.

### Два релиза через GitHub Actions

| Версия | Коммит | Pipeline | Результат |
|---|---|---|---|
| 1.1.0 | [`ba183e4`](https://github.com/h1l3xx/info-school/commit/ba183e4b894d75683d322dc9af2ca16b5bbc2cb5) | [52623310622, attempt 2](https://github.com/h1l3xx/info-school/actions/runs/52623310622/attempts/2) | Все 5 jobs успешны, `/ready` и обе ревизии проверены |
| 1.2.0 | [`42ee848`](https://github.com/h1l3xx/info-school/commit/42ee848e97b241725061241c4c87dddda75cc7f1) | [52625151263](https://github.com/h1l3xx/info-school/actions/runs/52625151263) | Все 5 jobs успешны с первой попытки, автоматическое обновление |

Скриншоты интерфейса GitHub Actions показывают статус `Success`, SHA коммита
и успешное завершение всех пяти jobs: backend, frontend, infrastructure,
images и deploy. Для 1.1.0 открыта успешная вторая попытка, для 1.2.0 —
первый запуск, автоматически начавшийся после push.

![GitHub Actions: релиз 1.1.0, успешная попытка 2](cluster-evidence/18-actions-1.1.jpg)

![GitHub Actions: релиз 1.2.0, успешный запуск после push](cluster-evidence/19-actions-1.2.jpg)

Первый запуск остановился до `apply`: kubectl-обёртка K3s по умолчанию
выбирала системный kubeconfig, недоступный пользователю `runner`. В службу
runner добавлен `KUBECONFIG=/home/runner/.kube/config`, и повторён только
упавший deploy job. В итоговой конфигурации этот путь задан также в workflow
и `setup-runner.sh`. Права не расширялись; прямое чтение Secrets и Nodes
по-прежнему запрещено.
Ручной `kubectl apply` для этих релизов не выполнялся.

Оба Dockerfile полностью собраны GitHub-hosted runner на Linux amd64.
Pipeline сам публикует образы в GHCR и передаёт их digests в deploy job.
Оба packages открыты; тег образа — полный SHA релизного коммита.

### Релиз 1.1.0

Digests из успешного deploy job и фактических Deployment:

| Компонент | Digest |
|---|---|
| Backend | `sha256:2fee8425537e2ba53410f74b43dbcd7b4cb9dc556c2fbc8dbe8b63d33cfef1ef` |
| Frontend | `sha256:c87297782d840b6f5d08d1ded01009c365cd7418e2abe402eb9767763a38ffb1` |

Ответ обоих эндпоинтов после первого CI-релиза:

```json
{"version":"1.1.0","revision":"ba183e4b894d75683d322dc9af2ca16b5bbc2cb5"}
```

![Версия 1.1.0 после GitHub Actions](cluster-evidence/15-version-1.1.jpg)

### Изменение кода для 1.2.0

Добавлен компонент [ReleaseInfo](../frontend/src/components/ReleaseInfo.tsx)
на странице обновлений администратора. Он показывает установленную версию и
сборку интерфейса и сервера; при разных ревизиях выводит предупреждение.
Добавлены четыре проверки: совпадающие сборки, разные сборки, отказ HTTP и
некорректные данные. Версия в `VERSION` повышена с 1.1.0 до 1.2.0.

Исходный интерфейс 1.1.0:

![До добавления новой функции](cluster-evidence/14-release-before.jpg)

### Релиз 1.2.0: результат автоматического обновления

После второго push прошли tests → build → GHCR → deploy. Все пять jobs
завершились `success` с первой попытки. `deploy.sh` дождался rollout backend
и frontend и проверил `/ready`, `/version` и `/version.json`.
В ходе этого обновления ручные изменения на сервере не выполнялись.

| Компонент | Установленный digest |
|---|---|
| Backend | `sha256:3d6def692c31e2a16fb81d24431df6fe6e1314a553cd0a32b1b7afccf3120b52` |
| Frontend | `sha256:caa54306fc080291e64ba6083568d508655ffed32c444d12578b678a47e16de0` |

Оба эндпоинта вернули:

```json
{"version":"1.2.0","revision":"42ee848e97b241725061241c4c87dddda75cc7f1"}
```

![Новая функция после автоматической выкладки 1.2.0](cluster-evidence/16-release-after.jpg)

В журнале успешного deploy видны завершённые rollout обоих Deployment
и два ответа с версией 1.2.0 и одинаковой ревизией `42ee848`.
Предупреждения о чтении `/etc/rancher/k3s/config.yaml` относятся к закрытому
серверному конфигу K3s. Для запросов к API runner использует отдельный
ограниченный kubeconfig; шаг завершился успешно без расширения прав.

![GitHub Actions: успешный deploy и совпадающие ревизии компонентов](cluster-evidence/20-actions-deploy-1.2.jpg)

Запись курса с `id=1`, названием и описанием совпадает с исходной записью
до первого CI-релиза. PostgreSQL/PVC не пересоздавались при обновлении.

![Учебный курс после обоих CI-релизов](cluster-evidence/17-course-after-ci.jpg)

[Машиночитаемые результаты](cluster-evidence/release-verification.json)
содержат SHA, URL, attempt, статусы всех jobs, digests из deploy logs,
ответы приложения и финальные проверки мониторинга. Digests второго релиза
дополнительно сверены с фактическими Deployment.

Два Deployment обновляются последовательно; изменение API требует обратной
совместимости. Автоматический rollback схемы БД не реализован. Изменения
только документации исключены из push-trigger, чтобы финальное дополнение
отчёта скриншотами не запускало ещё один rollout без изменений приложения.

## 5. Мониторинг и алерты

Prometheus собирает kubelet/cAdvisor, Kubernetes API, kube-state-metrics,
node-exporter обеих VM и Micrometer backend. Grafana содержит стандартные
Kubernetes dashboards и собственный `Info School / Cluster and machines`.
Prometheus и Alertmanager имеют `Ready=1`, `Reconciled=True`, `Available=True`.
Финальная проверка: все **18 из 18** scrape targets находятся в `up`.

Проверены реальные запросы:

- CPU: `100 * (1 - avg by(instance)(rate(node_cpu_seconds_total{mode="idle"}[5m])))`;
- RAM: `100 * (1 - node_memory_MemAvailable_bytes / node_memory_MemTotal_bytes)`;
- диск: процент занятого корневого filesystem;
- Ready-узлы: сумма равна **2**;
- backend: `up{namespace="info-school",service="backend"} = 1`.

Серии `10.77.0.10:9100` и `10.77.0.11:9100` относятся к двум разным VM.
Общий вид шести панелей:

![CPU, RAM, диски обеих VM, Ready-узлы и ресурсы приложения](cluster-evidence/09-node-dashboard.png)

Снимки крупнее: [CPU/RAM](cluster-evidence/09-node-dashboard.jpg),
[диски](cluster-evidence/12-disk.jpg), [два Ready-узла](cluster-evidence/10-disk-nodes.jpg),
[pod'ы и память контейнеров](cluster-evidence/08-cluster-dashboard.jpg).

Пять дополнительных правил: CPU >85% 10 минут, RAM >85% 10 минут,
свободный диск <15% 10 минут, узел NotReady 2 минуты и отсутствие backend
2 минуты. Правила загружены и в момент снимка находятся в `inactive`.
Конфигурация Alertmanager проверена `amtool check-config`.
Внешний receiver не настроен: уведомления в Telegram/email не отправляются.
Стандартный Watchdog в стеке постоянно активен и служит контролем мониторинга.

![Реальные правила алертов и порог CPU](cluster-evidence/13-alerts.jpg)

## 6. Проверки и сдача

| Проверка | Результат |
|---|---|
| Backend tests | 74 теста, успех |
| Frontend tests / production build | 23 теста, сборка успешна; предупреждение о размере JS bundle |
| Terraform validate / final plan | Успех / код 0, `No changes` |
| Provider lock | Закреплены Linux amd64 и Darwin arm64 checksums |
| Kustomize / Helm render | Успех |
| Alertmanager config | `amtool check-config`: SUCCESS; такая проверка добавлена в CI |
| YAML, JSON, shell и Python syntax | Успех |
| GitHub workflow | Проверен actionlint 1.7.12; собственный runner label описан в config |
| Секреты | Локальные файлы 0600, случайная перезапись отклоняется |
| Приложение / PostgreSQL / Redis / Garage | Работают, PVC Bound, readiness успешна |
| Rollout обоих public GHCR digests | Успех под namespace-limited service account |
| Сохранность учебного курса после rollout | Подтверждена API и интерфейсом |
| CPU / RAM / диск | Данные обеих VM получены |
| Runner / environment | online / cluster-lab создан |
| Действующий production | `/health` и `/ready` — 200, контейнеры не перезапущены |
| GitHub pipeline после push | Оба успешны: 1.1.0 attempt 2; 1.2.0 attempt 1 |

[Снимки и подтверждения](cluster-evidence/README.md).
Для сдачи создать в общей директории на диске папку
`Маликов Александр Максимович — M4111` и разместить в ней ссылки на репозиторий
и этот отчёт.
