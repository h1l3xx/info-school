#!/usr/bin/env python3
"""
Наполнение системы тестовыми данными для проверки всех функциональностей.

Создаёт: куратора, учеников, родителей (со связями), курсы, лекции (PDF),
домашние задания с вопросами трёх типов, назначения, решения учеников
(с автопроверкой) и проверку куратором с итоговой оценкой.

Запуск: python3 scripts/seed.py [BASE_URL]  (по умолчанию http://localhost)
Скрипт идемпотентен: повторный запуск не дублирует пользователей и связи.
"""

import json
import sys
import urllib.request
import urllib.error
import uuid

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost"

ADMIN_EMAIL = "admin@infoschool.local"
ADMIN_PASSWORD = "admin12345"

MINIMAL_PDF = (
    b"%PDF-1.4\n"
    b"1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
    b"2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
    b"3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]>>endobj\n"
    b"trailer<</Root 1 0 R>>\n"
    b"%%EOF\n"
)


def api(path, method="GET", body=None, token=None, expect_error=False):
    req = urllib.request.Request(BASE + path, method=method)
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    data = None
    if body is not None:
        req.add_header("Content-Type", "application/json")
        data = json.dumps(body).encode()
    try:
        with urllib.request.urlopen(req, data=data) as res:
            raw = res.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        if expect_error:
            return {"__status": e.code, "__body": e.read().decode()}
        raise SystemExit(f"ОШИБКА {e.code} {method} {path}: {e.read().decode()}")


def upload_lecture(course_id, title, description, filename, token):
    boundary = uuid.uuid4().hex
    parts = []
    for name, value in [("title", title), ("description", description)]:
        parts.append(
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n{value}\r\n".encode()
        )
    parts.append(
        (
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{filename}\"\r\n"
            f"Content-Type: application/pdf\r\n\r\n"
        ).encode()
        + MINIMAL_PDF
        + b"\r\n"
    )
    parts.append(f"--{boundary}--\r\n".encode())
    body = b"".join(parts)

    req = urllib.request.Request(f"{BASE}/api/admin/courses/{course_id}/lectures", method="POST")
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Content-Type", f"multipart/form-data; boundary={boundary}")
    with urllib.request.urlopen(req, data=body) as res:
        return json.loads(res.read())


def login(email, password):
    return api("/api/auth/login", "POST", {"email": email, "password": password})["accessToken"]


def main():
    admin = login(ADMIN_EMAIL, ADMIN_PASSWORD)
    print("Вход администратора: OK")

    # ---------- Пользователи ----------
    seed_users = [
        ("curator@school.ru",  "curator123", "Петрова Ирина Викторовна",   "CURATOR"),
        ("ivan@school.ru",     "student123", "Смирнов Иван",               "STUDENT"),
        ("anna@school.ru",     "student123", "Козлова Анна",               "STUDENT"),
        ("parent.ivan@mail.ru", "parent123", "Смирнова Ольга Николаевна",  "PARENT"),
        ("parent.anna@mail.ru", "parent123", "Козлов Дмитрий Сергеевич",   "PARENT"),
    ]
    existing = {u["email"]: u for u in api("/api/admin/users", token=admin)}
    ids = {}
    for email, password, name, role in seed_users:
        if email in existing:
            ids[email] = existing[email]["id"]
            print(f"Пользователь уже есть: {name}")
        else:
            user = api("/api/admin/users", "POST",
                       {"email": email, "password": password, "fullName": name, "role": role},
                       token=admin)
            ids[email] = user["id"]
            print(f"Создан {role}: {name}")

    # ---------- Связи родитель — ученик ----------
    for parent, student in [("parent.ivan@mail.ru", "ivan@school.ru"),
                            ("parent.anna@mail.ru", "anna@school.ru")]:
        api("/api/admin/parent-links", "POST",
            {"parentId": ids[parent], "studentId": ids[student]}, token=admin)
    print("Связи родитель—ученик: OK")

    # ---------- Курсы ----------
    existing_courses = {c["title"]: c for c in api("/api/courses", token=admin)}

    def course(title, description):
        if title in existing_courses:
            print(f"Курс уже есть: {title}")
            return existing_courses[title]["id"]
        c = api("/api/admin/courses", "POST", {"title": title, "description": description}, token=admin)
        print(f"Создан курс: {title}")
        return c["id"]

    c_prog = course("Основы программирования на Python",
                    "Переменные, условия, циклы, функции. Курс для начинающих.")
    c_math = course("Алгебра: уравнения и функции",
                    "Линейные и квадратные уравнения, графики функций.")

    # ---------- Запись на курсы ----------
    for cid, student in [(c_prog, "ivan@school.ru"), (c_prog, "anna@school.ru"),
                         (c_math, "ivan@school.ru")]:
        api(f"/api/admin/courses/{cid}/enrollments", "POST",
            {"studentId": ids[student]}, token=admin)
    print("Записи на курсы: OK")

    # ---------- Лекции ----------
    for cid, title, desc, fname in [
        (c_prog, "Лекция 1. Переменные и типы данных",
         "Знакомство с переменными, числами и строками.", "python-lecture-1.pdf"),
        (c_prog, "Лекция 2. Условия и циклы",
         "Операторы if/else, циклы for и while.", "python-lecture-2.pdf"),
        (c_math, "Лекция 1. Линейные уравнения",
         "Решение уравнений вида ax + b = 0.", "algebra-lecture-1.pdf"),
    ]:
        upload_lecture(cid, title, desc, fname, admin)
        print(f"Загружена лекция: {title}")

    # ---------- Домашние задания (тесты) ----------
    hw_python = api("/api/admin/homeworks", "POST", {
        "courseId": c_prog,
        "title": "Тест: основы Python",
        "description": "Ответьте на вопросы по материалам лекций 1–2.",
        "dueDate": "2026-08-15T23:59:59",
        "questions": [
            {"type": "SINGLE_CHOICE",
             "text": "Какой оператор используется для вывода текста на экран в Python?",
             "options": ["echo()", "print()", "console.log()", "printf()"],
             "correctAnswer": "1", "points": 2},
            {"type": "SINGLE_CHOICE",
             "text": "Какой тип данных у значения 3.14?",
             "options": ["int", "str", "float", "bool"],
             "correctAnswer": "2", "points": 2},
            {"type": "TEXT_AUTO",
             "text": "Какое ключевое слово объявляет функцию в Python? (одно слово)",
             "correctAnswer": "def", "points": 3},
            {"type": "TEXT_OPEN",
             "text": "Объясните своими словами, чем цикл for отличается от while и когда какой лучше использовать.",
             "points": 5},
        ],
    }, token=admin)
    print(f"Создано ДЗ: {hw_python['title']} ({hw_python['questionCount']} вопроса)")

    hw_math = api("/api/admin/homeworks", "POST", {
        "courseId": c_math,
        "title": "Тест: линейные уравнения",
        "description": "Проверка навыков решения линейных уравнений.",
        "dueDate": "2026-08-20T23:59:59",
        "questions": [
            {"type": "TEXT_AUTO",
             "text": "Решите уравнение: 2x + 6 = 0. В ответе укажите только число.",
             "correctAnswer": "-3", "points": 3},
            {"type": "SINGLE_CHOICE",
             "text": "Сколько корней имеет уравнение 0·x = 5?",
             "options": ["Один", "Два", "Бесконечно много", "Ни одного"],
             "correctAnswer": "3", "points": 2},
            {"type": "TEXT_OPEN",
             "text": "Опишите шаги решения уравнения 3(x − 2) = 9.",
             "points": 5},
        ],
    }, token=admin)
    print(f"Создано ДЗ: {hw_math['title']} ({hw_math['questionCount']} вопроса)")

    # ---------- Назначения (ученик + куратор) ----------
    curator_id = ids["curator@school.ru"]
    for hw, student in [(hw_python["id"], "ivan@school.ru"),
                        (hw_python["id"], "anna@school.ru"),
                        (hw_math["id"], "ivan@school.ru")]:
        res = api("/api/admin/homeworks/assign", "POST",
                  {"homeworkId": hw, "studentId": ids[student], "curatorId": curator_id},
                  token=admin, expect_error=True)
        if isinstance(res, dict) and res.get("__status") == 409:
            print("Назначение уже существует, пропуск")
    print("Назначения ДЗ: OK")

    # ---------- Решения учеников ----------
    def submit(student_email, homework_title, answer_fn, comment):
        token = login(student_email, "student123")
        assignments = api("/api/student/assignments", token=token)
        assignment = next(a for a in assignments if a["homeworkTitle"] == homework_title)
        if assignment["status"] != "NOT_SUBMITTED":
            print(f"{student_email}: «{homework_title}» уже сдано, пропуск")
            return
        hw = api(f"/api/student/assignments/{assignment['id']}/homework", token=token)
        answers = [{"questionId": q["id"], "answer": answer_fn(q)} for q in hw["questions"]]
        result = api(f"/api/student/assignments/{assignment['id']}/submissions", "POST",
                     {"answers": answers, "comment": comment}, token=token)
        s = result["submission"]
        print(f"{student_email} сдал «{homework_title}»: автопроверка {s['autoScore']}/{s['autoMaxScore']}")

    # Иван: одна ошибка в тесте по Python + развёрнутый открытый ответ
    def ivan_python(q):
        if q["type"] == "SINGLE_CHOICE":
            return "1" if "вывода текста" in q["text"] else "0"  # вторая — с ошибкой
        if q["type"] == "TEXT_AUTO":
            return "def"
        return ("Цикл for используется, когда известно количество итераций, "
                "while — когда повторяем до выполнения условия.")

    # Анна: всё верно, открытый ответ короткий
    def anna_python(q):
        if q["type"] == "SINGLE_CHOICE":
            return q["correct_hint"] if "correct_hint" in q else ("1" if "вывода текста" in q["text"] else "2")
        if q["type"] == "TEXT_AUTO":
            return "def"
        return "for — по коллекции, while — по условию."

    # Иван, алгебра: всё верно
    def ivan_math(q):
        if q["type"] == "TEXT_AUTO":
            return "-3"
        if q["type"] == "SINGLE_CHOICE":
            return "3"
        return "Раскрываем скобки: 3x − 6 = 9, переносим: 3x = 15, делим: x = 5."

    submit("ivan@school.ru", "Тест: основы Python", ivan_python,
           "Сомневался во втором вопросе.")
    submit("anna@school.ru", "Тест: основы Python", anna_python, "")
    submit("ivan@school.ru", "Тест: линейные уравнения", ivan_math, "")

    # ---------- Проверка куратором (одно решение — для примера) ----------
    curator = login("curator@school.ru", "curator123")
    cur_assignments = api("/api/curator/assignments", token=curator)
    ivan_python_assignment = next(
        a for a in cur_assignments
        if a["homeworkTitle"] == "Тест: основы Python" and a["studentName"] == "Смирнов Иван"
    )
    if ivan_python_assignment["status"] == "GRADED":
        print("Решение Ивана уже проверено, пропуск")
    else:
        submissions = api(f"/api/curator/assignments/{ivan_python_assignment['id']}/submissions",
                          token=curator)
        api(f"/api/curator/submissions/{submissions[-1]['id']}/review", "POST",
            {"status": "GRADED", "grade": 78,
             "comment": "Открытый вопрос раскрыт хорошо. Обрати внимание на типы данных — повтори лекцию 1."},
            token=curator)
        print("Куратор проверил решение Ивана: оценка 78")

    print("\n" + "=" * 60)
    print("Готово! Учётные записи для входа (http://localhost):")
    print("=" * 60)
    print(f"  Администратор:  {ADMIN_EMAIL} / {ADMIN_PASSWORD}")
    print("  Куратор:        curator@school.ru / curator123")
    print("  Ученик (Иван):  ivan@school.ru / student123")
    print("  Ученик (Анна):  anna@school.ru / student123")
    print("  Родитель Ивана: parent.ivan@mail.ru / parent123")
    print("  Родитель Анны:  parent.anna@mail.ru / parent123")
    print("""
Что можно проверить:
  - Админ: пользователи, курсы, лекции, конструктор тестов, назначения, статистика
  - Иван: тест по Python проверен (оценка 78), алгебра ждёт куратора
  - Анна: тест сдан, ждёт проверки открытого вопроса куратором
  - Куратор: непроверенные решения Анны и Ивана (алгебра)
  - Родители: успеваемость своих детей""")


if __name__ == "__main__":
    main()
