# Скриншоты и подтверждения

Реальные снимки учебного стенда сделаны 28–30.12.2026 (MSK). Секреты и токены
в изображения не включены. Репозиторий приватный, контейнерные образы доступны
для публичного скачивания.

| Файл | Фактическое содержимое |
|---|---|
| [05-application.jpg](05-application.jpg) | Учебный курс после подготовительного rollout |
| [08-cluster-dashboard.jpg](08-cluster-dashboard.jpg) | Pod'ы и память контейнеров |
| [09-node-dashboard.png](09-node-dashboard.png) | CPU, RAM, диски двух VM, Ready-узлы и ресурсы приложения |
| [09-node-dashboard.jpg](09-node-dashboard.jpg) | CPU/RAM обеих VM крупнее |
| [10-disk-nodes.jpg](10-disk-nodes.jpg) | Два Ready-узла и pod'ы |
| [11-ghcr.png](11-ghcr.png) | GHCR package Public на этапе подготовки, исторический тег lab-working-tree |
| [12-disk.jpg](12-disk.jpg) | Использование корневых дисков обеих VM |
| [13-alerts.jpg](13-alerts.jpg) | Пять правил info-school.nodes, CPU >85% for 10m |
| [14-release-before.jpg](14-release-before.jpg) | Страница обновлений после CI-релиза 1.1.0, до новой функции |
| [15-version-1.1.jpg](15-version-1.1.jpg) | Фактическая версия 1.1.0 и SHA ba183e4 после первого pipeline |
| [16-release-after.jpg](16-release-after.jpg) | Новая функция после CI-релиза 1.2.0: версии и SHA обоих компонентов |
| [17-course-after-ci.jpg](17-course-after-ci.jpg) | Сохранившийся учебный курс после обоих CI-релизов |
| [18-actions-1.1.jpg](18-actions-1.1.jpg) | GitHub Actions: релиз 1.1.0, attempt 2, статус Success и все пять успешных jobs |
| [19-actions-1.2.jpg](19-actions-1.2.jpg) | GitHub Actions: релиз 1.2.0 после push, статус Success и все пять успешных jobs |
| [20-actions-deploy-1.2.jpg](20-actions-deploy-1.2.jpg) | Успешный deploy 1.2.0: rollout backend/frontend и проверка обеих ревизий |
| [release-verification.json](release-verification.json) | Результаты GitHub API/logs, приложения, сверки digests и мониторинга |

Успешные pipeline:

1. [1.1.0 — run 52623310622, attempt 2](https://github.com/h1l3xx/info-school/actions/runs/52623310622/attempts/2).
2. [1.2.0 — run 52625151263, attempt 1](https://github.com/h1l3xx/info-school/actions/runs/52625151263).

В обоих запусках все пять jobs завершились успешно. Для 1.1.0 исправлена
начальная настройка kubeconfig службы runner и повторён deploy job. Для 1.2.0
вся цепочка после изменения кода и push прошла автоматически с первой попытки.
Статусы получены через GitHub CLI/API; исходные результаты сохранены в JSON.
Скриншоты 18–20 сделаны с реальных страниц этих запусков в GitHub Actions
30.12.2026 (MSK).

Terraform plan, Ready-узлы, сохранность данных и остальные проверки описаны
в [отчёте](../cluster-report.md). Локальные необработанные результаты находятся
в игнорируемом `artifacts/cluster-evidence/`.
