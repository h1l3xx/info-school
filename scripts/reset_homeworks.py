#!/usr/bin/env python3
"""
Скрипт для очистки домашних заданий и генерации новых тестовых данных.
Использует существующих пользователей и курсы.
"""

import requests
import random
from datetime import datetime, timedelta

BASE_URL = "http://localhost/api"

# Логин администратора
def login_admin():
    resp = requests.post(f"{BASE_URL}/auth/login", json={
        "email": "admin@infoschool.local",
        "password": "admin12345"
    })
    resp.raise_for_status()
    return resp.json()["accessToken"]

# Получить список курсов
def get_courses(token):
    resp = requests.get(f"{BASE_URL}/admin/courses", headers={"Authorization": f"Bearer {token}"})
    resp.raise_for_status()
    return resp.json()

# Получить список студентов
def get_users(token):
    resp = requests.get(f"{BASE_URL}/admin/users", headers={"Authorization": f"Bearer {token}"})
    resp.raise_for_status()
    return resp.json()

# Получить список тем
def get_topics(token):
    resp = requests.get(f"{BASE_URL}/admin/topics", headers={"Authorization": f"Bearer {token}"})
    resp.raise_for_status()
    return resp.json()

# Создать тему
def create_topic(token, name, description, color):
    resp = requests.post(f"{BASE_URL}/admin/topics", 
        headers={"Authorization": f"Bearer {token}"},
        json={"name": name, "description": description, "color": color}
    )
    resp.raise_for_status()
    return resp.json()

# Удалить все ДЗ курса
def delete_course_homeworks(token, course_id):
    resp = requests.get(f"{BASE_URL}/admin/courses/{course_id}/homeworks", 
                       headers={"Authorization": f"Bearer {token}"})
    if resp.status_code == 200:
        homeworks = resp.json()
        for hw in homeworks:
            try:
                requests.delete(f"{BASE_URL}/admin/homeworks/{hw['id']}", 
                              headers={"Authorization": f"Bearer {token}"})
                print(f"  ✓ Удалено ДЗ: {hw['title']}")
            except:
                pass

# Создать домашнее задание
def create_homework(token, course_id, title, description, due_date, topic_id, max_attempts, questions):
    # Формируем данные для отправки
    data = {
        "courseId": course_id,
        "title": title,
        "description": description,
        "dueDate": due_date,
        "topicId": topic_id,
        "maxAttempts": max_attempts,
        "questions": questions
    }
    
    resp = requests.post(f"{BASE_URL}/admin/homeworks",
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json"
        },
        json=data
    )
    resp.raise_for_status()
    return resp.json()

def main():
    print("🔄 Сброс домашних заданий и генерация тестовых данных...\n")
    
    # Авторизация
    print("🔐 Авторизация...")
    token = login_admin()
    print("✓ Авторизован\n")
    
    # Получаем данные
    print("📊 Получение данных...")
    courses = get_courses(token)
    users = get_users(token)
    print(f"✓ Найдено курсов: {len(courses)}")
    print(f"✓ Найдено пользователей: {len(users)}\n")
    
    # Удаляем старые ДЗ
    print("🗑️  Удаление старых домашних заданий...")
    for course in courses:
        delete_course_homeworks(token, course["id"])
    print("✓ Старые ДЗ удалены\n")
    
    # Создаем/получаем темы
    print("📚 Создание тем...")
    topics = get_topics(token)
    
    topic_names = [
        ("Основы программирования", "Переменные, типы данных, операторы", "#3b82f6"),
        ("Условия и циклы", "If-else, while, for", "#10b981"),
        ("Функции", "Определение и вызов функций", "#f59e0b"),
        ("Структуры данных", "Списки, кортежи, словари", "#8b5cf6"),
        ("ООП", "Классы и объекты", "#ec4899"),
        ("Работа с файлами", "Чтение и запись файлов", "#06b6d4"),
        ("Пробник", "Пробный экзамен", "#ef4444"),
    ]
    
    existing_topics = {t["name"]: t for t in topics}
    topic_map = {}
    
    for name, desc, color in topic_names:
        if name in existing_topics:
            topic_map[name] = existing_topics[name]["id"]
            print(f"  ✓ Тема существует: {name}")
        else:
            topic = create_topic(token, name, desc, color)
            topic_map[name] = topic["id"]
            print(f"  ✓ Создана тема: {name}")
    
    print("✓ Темы готовы\n")
    
    # Создаем домашние задания для каждого курса
    print("📝 Создание домашних заданий...\n")
    
    for course in courses:
        print(f"Курс: {course['title']}")
        
        # ДЗ 1: Основы программирования
        hw1 = create_homework(token, course["id"],
            "Основы Python",
            "Знакомство с переменными и типами данных",
            (datetime.now() + timedelta(days=7)).isoformat(),
            topic_map["Основы программирования"],
            3,
            [
                {
                    "text": "Какой оператор используется для вывода текста на экран в Python?",
                    "type": "SINGLE_CHOICE",
                    "options": ["print()", "echo()", "console.log()", "write()"],
                    "correctAnswer": "0",
                    "points": 2
                },
                {
                    "text": "Какой тип данных у значения 3.14?",
                    "type": "SINGLE_CHOICE",
                    "options": ["int", "float", "string", "boolean"],
                    "correctAnswer": "1",
                    "points": 2
                },
                {
                    "text": "Какое ключевое слово объявляет функцию в Python? (одно слово)",
                    "type": "TEXT_AUTO",
                    "correctAnswer": "def",
                    "points": 3
                },
                {
                    "text": "Объясните своими словами, чем цикл for отличается от while и когда какой лучше использовать.",
                    "type": "TEXT_OPEN",
                    "points": 5
                }
            ]
        )
        print(f"  ✓ {hw1['title']}")
        
        # ДЗ 2: Условия и циклы
        hw2 = create_homework(token, course["id"],
            "Условные операторы",
            "Практика с if-else и циклами",
            (datetime.now() + timedelta(days=14)).isoformat(),
            topic_map["Условия и циклы"],
            2,
            [
                {
                    "text": "Что выведет код: print(5 > 3 and 2 < 1)?",
                    "type": "SINGLE_CHOICE",
                    "options": ["True", "False", "Error", "None"],
                    "correctAnswer": "1",
                    "points": 2
                },
                {
                    "text": "Какие операторы цикла существуют в Python? (выберите все правильные)",
                    "type": "MULTIPLE_CHOICE",
                    "options": ["for", "while", "do-while", "foreach"],
                    "correctAnswer": "0,1",
                    "points": 3
                },
                {
                    "text": "Напишите условие, которое проверяет, что число x больше 10 И меньше 20",
                    "type": "TEXT_AUTO",
                    "correctAnswer": "10 < x < 20",
                    "points": 3
                },
                {
                    "text": "Напишите программу, которая выводит все четные числа от 1 до 10",
                    "type": "TEXT_OPEN",
                    "points": 4
                }
            ]
        )
        print(f"  ✓ {hw2['title']}")
        
        # ДЗ 3: Функции
        hw3 = create_homework(token, course["id"],
            "Работа с функциями",
            "Определение и использование функций",
            (datetime.now() + timedelta(days=21)).isoformat(),
            topic_map["Функции"],
            None,  # неограниченное количество попыток
            [
                {
                    "text": "Что возвращает функция по умолчанию, если не указан return?",
                    "type": "SINGLE_CHOICE",
                    "options": ["None", "0", "False", "''"],
                    "correctAnswer": "0",
                    "points": 2
                },
                {
                    "text": "Какие из следующих утверждений о функциях верны? (выберите все)",
                    "type": "MULTIPLE_CHOICE",
                    "options": [
                        "Функция может принимать параметры",
                        "Функция всегда должна что-то возвращать",
                        "Функция может вызывать саму себя (рекурсия)",
                        "В Python нельзя передавать функции как аргументы"
                    ],
                    "correctAnswer": "0,2",
                    "points": 3
                },
                {
                    "text": "Напишите имя встроенной функции Python, которая возвращает длину списка",
                    "type": "TEXT_AUTO",
                    "correctAnswer": "len",
                    "points": 2
                },
                {
                    "text": "Напишите функцию, которая принимает два числа и возвращает их сумму",
                    "type": "TEXT_OPEN",
                    "points": 5
                }
            ]
        )
        print(f"  ✓ {hw3['title']}")
        
        # Пробник
        trial = create_homework(token, course["id"],
            "Пробный экзамен №1",
            "Комплексная проверка знаний за первый модуль",
            (datetime.now() + timedelta(days=30)).isoformat(),
            topic_map["Пробник"],
            1,  # только одна попытка
            [
                {
                    "text": "Какой результат выполнения: type([1, 2, 3])?",
                    "type": "SINGLE_CHOICE",
                    "options": ["<class 'list'>", "<class 'tuple'>", "<class 'array'>", "<class 'set'>"],
                    "correctAnswer": "0",
                    "points": 3
                },
                {
                    "text": "Что будет выведено: print('Hello' * 3)?",
                    "type": "SINGLE_CHOICE",
                    "options": ["HelloHelloHello", "Hello 3", "Error", "Hello Hello Hello"],
                    "correctAnswer": "0",
                    "points": 3
                },
                {
                    "text": "Какие типы данных в Python являются изменяемыми? (выберите все)",
                    "type": "MULTIPLE_CHOICE",
                    "options": ["list", "tuple", "dict", "str"],
                    "correctAnswer": "0,2",
                    "points": 4
                },
                {
                    "text": "Напишите одной строкой список квадратов чисел от 1 до 5 (list comprehension)",
                    "type": "TEXT_OPEN",
                    "points": 5
                },
                {
                    "text": "Объясните разницу между методами append() и extend() для списков",
                    "type": "TEXT_OPEN",
                    "points": 5
                }
            ]
        )
        print(f"  ✓ {trial['title']} (пробник)")
        
        print()
    
    print("✅ Готово! Тестовые данные созданы.\n")
    print("📌 Созданы темы:")
    for name in topic_map.keys():
        print(f"   • {name}")
    print("\n📌 Для каждого курса созданы 4 домашних задания с разными типами вопросов")
    print("📌 Все старые оценки и попытки удалены")

if __name__ == "__main__":
    main()
