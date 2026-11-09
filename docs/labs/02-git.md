# Лабораторная работа 2. Работа с Git

**Студент:** Маликов Александр Максимович, M4111, ИСУ 368475.

**Дата проверки:** 10.11.2026.

**Статус:** репозиторий, `.gitignore`, публикация веток и создание PR проверены;
слияние PR пока не подтверждено.

## Репозиторий и правила исключений

Основной репозиторий проекта: `git@github.com:h1l3xx/info-school.git`.
На сервере `/root/info-school` настроен этот `origin`; production работает
из ветки `main`. Локально `origin` записан через HTTPS, для отправки изменений
используется SSH-адрес репозитория.

В `.gitignore` исключены `.env` и `.env.*` (кроме безопасного шаблона
`.env.production.example`), Gradle-кэши, `build/`, `node_modules/`,
`frontend/dist/`, кэш TypeScript и файлы IDE. Секреты production хранятся
только на сервере в `.env.production`. Команда проверки:

```bash
git check-ignore -v .env.production frontend/tsconfig.tsbuildinfo
```

Оба пути игнорируются. Сгенерированный `frontend/tsconfig.tsbuildinfo` удалён
из индекса Git без удаления локального файла.

## Ветки, коммиты и Pull Request

Команды для проверки:

```bash
git branch -a
git ls-remote --heads git@github.com:h1l3xx/info-school.git
git log --oneline -10
```

До выполнения этой лабораторной на GitHub была только ветка `main`; последние
коммиты содержали отдельные изменения авторизации, защиты файлов и интерфейса.

**Результат создания веток:** локально созданы `develop` от `main` и
`feature/lab-reports` от `develop`. Обе ветки опубликованы в GitHub через SSH;
`main` не изменялась. Коммит с лабораторными: `28d2fc7`.

**Ссылка на Pull Request:** [#1 — Add deployment lab reports and GitLab CI scaffold](https://github.com/h1l3xx/info-school/pull/1),
из `feature/lab-reports` в `develop`. В PR перечислены сделанные изменения,
локальные проверки и непроверенные GitLab-шаги.

**Результат слияния PR:** не подтверждён.

Планируемый следующий шаг: проверка изменений и слияние PR #1 в `develop`,
затем отдельный PR из `develop` в `main`. Ссылка на открытый PR подтверждает
его создание, но ещё не подтверждает слияние.

## Вывод

Git-репозиторий, исключение секретов, ветки и оформленный PR подготовлены.
Пункт о слиянии будет считаться выполненным после проверяемого результата в
GitHub.
