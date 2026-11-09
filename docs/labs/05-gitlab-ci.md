# Лабораторная работа 5. CI-пайплайн GitLab

**Студент:** Маликов Александр Максимович, M4111, ИСУ 368475.

**Дата подготовки:** 10.11.2026.

**Статус:** конфигурация и локальные проверки готовы; GitLab-проект и runner
отсутствуют, поэтому успешный запуск pipeline **не подтверждён**.

## Реализация для текущего стека

Файл [`.gitlab-ci.yml`](../../.gitlab-ci.yml) рассчитан на Kotlin/Ktor backend
и React/TypeScript frontend. Он запускается при push в ветку и при событии
Merge Request. Этапы идут в порядке `lint` → `test` → `build` → `publish`.
Ошибка любого обязательного job останавливает последующие этапы.

- `lint`: Python-скрипт [`scripts/ci/check_style.py`](../../scripts/ci/check_style.py)
  проверяет изменённые строки: пробелы в конце строки, табы в исходном коде,
  маркеры неразрешённого слияния. Он использует `git diff --check`. Это
  ограниченная проверка стиля, а не полный Kotlin/TypeScript formatter;
  существующий код не переформатируется массово.
- `test_backend`: `./gradlew test --no-daemon` под Java 17.
- `test_frontend`: `npm ci`, `npm test -- --run`, `npm run build` под Node 22.
- `build_backend`: многоэтапная сборка корневого Dockerfile.
- `publish_backend`: присвоение версии и загрузка образа в реестр; подробно
  описано в [лабораторной 6](06-registry.md).

Backend и frontend тестируются в двух jobs одного этапа `test`; этап `build`
начнётся только после успеха обоих. В build/publish используется отдельный
runner с тегом `info-school-dind` и Docker-in-Docker.

## Проверки, выполненные без GitLab

```bash
python3 -m py_compile scripts/ci/check_style.py
./gradlew test --offline
cd frontend && npm test -- --run && npm run build
```

Локально backend-тесты прошли, **17 frontend-тестов** прошли, frontend
собрался. YAML и скрипт линтера проверены локально. Эти результаты **не
заменяют** успешный запуск в GitLab runner.

## Подключение GitLab и runner

1. Создать приватный проект GitLab, импортировать или отправить туда этот
   репозиторий. Включить Container Registry в настройках проекта.
2. Для lint/test использовать доступный GitLab runner без привилегий.
   Если shared runner недоступен, зарегистрировать обычный Docker runner.
3. Для Docker-in-Docker выделить **отдельную машину, не production-сервер**,
   создать в UI project runner с тегом `info-school-dind` и зарегистрировать
   его с Docker executor.
   В его `config.toml` для `[runners.docker]` требуется `privileged = true`.
   Такой runner даёт job широкие права внутри своей машины, поэтому его
   нельзя размещать на сервере приложения и отдавать недоверенным проектам.
4. Сохранить выданный GitLab runner authentication token только на машине
   runner; не добавлять его в репозиторий. Настроить runner в UI GitLab.
5. Отправить коммит в GitLab и открыть **CI/CD → Pipelines**. Сохранить ссылку
   на прошедший pipeline и скриншоты четырёх этапов для сдачи работы.
6. Отдельным тестовым коммитом вне production проверить, что ошибка стиля или
   падающий тест делает pipeline красным и не запускает build/publish.

Пример регистрации на **отдельной** машине после установки GitLab Runner:

```bash
sudo gitlab-runner register \
  --url https://gitlab.com/ \
  --token '<токен, выданный GitLab для project runner>' \
  --executor docker \
  --docker-image docker:27.5.1-cli
```

Значение `privileged = true` выставляется для этого изолированного runner;
job lint/test не требует привилегий. Сведения о GitLab-инстансе и токен здесь
намеренно не подставлены: проекта пока нет.

## Вывод

Файлы CI подготовлены под стек проекта, но наличие runner, запуск на каждый
коммит и остановка при ошибке требуют фактической проверки в будущем GitLab.
