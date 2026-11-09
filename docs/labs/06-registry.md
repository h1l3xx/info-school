# Лабораторная работа 6. Публикация образов в реестр GitLab

**Студент:** Маликов Александр Максимович, M4111, ИСУ 368475.

**Дата подготовки:** 10.11.2026.

**Статус:** сценарий публикации готов; в реестр GitLab ничего не загружено,
поскольку проекта и реестра GitLab пока нет.

## Схема тегов

Jobs `build_backend` и `publish_backend` в [`.gitlab-ci.yml`](../../.gitlab-ci.yml)
используют встроенные переменные GitLab `CI_REGISTRY`, `CI_REGISTRY_IMAGE`,
`CI_REGISTRY_USER`, `CI_REGISTRY_PASSWORD`, `CI_PIPELINE_ID`,
`CI_COMMIT_SHORT_SHA` и `CI_DEFAULT_BRANCH`.

1. `build_backend` собирает Dockerfile и отправляет временный образ
   `$CI_REGISTRY_IMAGE/backend:ci-$CI_PIPELINE_ID-$CI_COMMIT_SHORT_SHA`.
2. Следующий этап `publish_backend` скачивает **тот же образ**, присваивает
   ему итоговый тег `$CI_REGISTRY_IMAGE/backend:$CI_COMMIT_SHORT_SHA` и
   отправляет в GitLab Container Registry.
3. Для default-ветки дополнительно обновляется удобный плавающий тег `main`.

Тег SHA связывает образ с конкретным коммитом. Тег `main` может меняться при
каждом успешном обновлении основной ветки и не подходит для точного отката.
Временные `ci-*` теги можно удалять политикой очистки реестра после проверки,
сохраняя опубликованные SHA-теги.

Для входа используется `docker login --password-stdin`; пароль не записывается
в `.gitlab-ci.yml` и не выводится в команду в открытом виде. Переменные
предоставляет GitLab job при включённом Container Registry.

## Проверка после появления GitLab

После успешного pipeline открыть **Deploy → Container Registry** в GitLab и
найти репозиторий `backend`. Сверить короткий SHA тега с коммитом в pipeline.
Проверить скачивание с отдельной машины или из нового runner job:

```bash
printf '%s' "$CI_REGISTRY_PASSWORD" | docker login "$CI_REGISTRY" \
  --username "$CI_REGISTRY_USER" --password-stdin
docker pull "$CI_REGISTRY_IMAGE/backend:$CI_COMMIT_SHORT_SHA"
docker image inspect "$CI_REGISTRY_IMAGE/backend:$CI_COMMIT_SHORT_SHA" \
  --format '{{.Id}} {{.Size}}'
```

Для отчёта зафиксировать URL pipeline, полный SHA коммита, тег и digest
опубликованного образа, а также скриншот страницы реестра. Сейчас этих
значений нет; подставлять придуманные результаты нельзя.

## Вывод

Правила тегирования и публикации подготовлены. Фактическая доступность
образов в GitLab Registry остаётся непроверенной до создания проекта,
подключения runner и первого успешного pipeline.
