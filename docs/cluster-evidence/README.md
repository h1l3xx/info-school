# Скриншоты и подтверждения

Снимки сделаны с работающего учебного стенда 28.12.2026. Секреты и токены
в изображения не включены. Контейнерные snapshot-образы опубликованы отдельно
с разрешения владельца. Результаты GitHub Actions будут добавлены после первого push.

| Файл | Фактическое содержимое |
|---|---|
| [05-application.jpg](05-application.jpg) | Учебный курс после rollout: авторизация, frontend, backend, сохранность БД |
| [08-cluster-dashboard.jpg](08-cluster-dashboard.jpg) | Pod'ы и память контейнеров |
| [09-node-dashboard.png](09-node-dashboard.png) | Общий вид CPU, RAM, диска двух VM, Ready-узлов и ресурсов приложения |
| [09-node-dashboard.jpg](09-node-dashboard.jpg) | CPU/RAM обеих VM крупнее |
| [10-disk-nodes.jpg](10-disk-nodes.jpg) | Два Ready-узла и pod'ы |
| [11-ghcr.png](11-ghcr.png) | GHCR package со статусом Public и тегом lab-working-tree |
| [12-disk.jpg](12-disk.jpg) | Использование корневых дисков обеих VM |
| [13-alerts.jpg](13-alerts.jpg) | Пять правил info-school.nodes, CPU >85% for 10m |

После push нужно дополнительно приложить:

1. Страницу Git с новыми каталогами `.github` и `infra`.
2. Ссылку и скриншот первого успешного GitHub pipeline, SHA и digests.
3. Изменение кода/фичу, версию 1.2.0, второй успешный pipeline и новую `/version`.

Эти доказательства нельзя заменить ручным выполнением deploy.sh.
Terraform plan, вывод Ready-узлов и результаты остальных проверок описаны
в [отчёте](../cluster-report.md); локальные необработанные результаты находятся
в игнорируемом `artifacts/cluster-evidence/`.
