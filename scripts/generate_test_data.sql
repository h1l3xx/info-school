-- Скрипт для генерации тестовых данных с уже сданными ДЗ
-- Использует существующих пользователей и курсы из seed.py

-- Очистка старых данных
DELETE FROM submission_answers;
DELETE FROM submissions;
DELETE FROM homework_assignments;
DELETE FROM homework_questions;
DELETE FROM homeworks;
DELETE FROM topics;

-- Сброс счетчиков
ALTER SEQUENCE topics_id_seq RESTART WITH 1;
ALTER SEQUENCE homeworks_id_seq RESTART WITH 1;
ALTER SEQUENCE homework_questions_id_seq RESTART WITH 1;
ALTER SEQUENCE homework_assignments_id_seq RESTART WITH 1;
ALTER SEQUENCE submissions_id_seq RESTART WITH 1;
ALTER SEQUENCE submission_answers_id_seq RESTART WITH 1;

-- Создание тем
INSERT INTO topics (id, name, description, color, created_at) VALUES
(1, 'Основы программирования', 'Переменные, типы данных, операторы', '#3b82f6', CURRENT_TIMESTAMP),
(2, 'Условия и циклы', 'If-else, while, for', '#10b981', CURRENT_TIMESTAMP),
(3, 'Функции', 'Определение и вызов функций', '#f59e0b', CURRENT_TIMESTAMP),
(4, 'Структуры данных', 'Списки, кортежи, словари', '#8b5cf6', CURRENT_TIMESTAMP),
(5, 'ООП', 'Классы и объекты', '#ec4899', CURRENT_TIMESTAMP),
(6, 'Работа с файлами', 'Чтение и запись файлов', '#06b6d4', CURRENT_TIMESTAMP),
(7, 'Пробник', 'Пробный экзамен', '#ef4444', CURRENT_TIMESTAMP);

-- ID пользователей (из seed.py):
-- admin@infoschool.local = 1
-- curator@example.com (Петрова Ирина) = 2
-- smirnov@example.com (Смирнов Иван) = 3
-- kozlova@example.com (Козлова Анна) = 4
-- Курсы: Python = 1, Алгебра = 2

-- ==========================================
-- ДЗ 1: Основы Python (Тема: Основы программирования)
-- ==========================================
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(1, 1, 'Основы Python', 'Знакомство с переменными и типами данных', 1, 
 CURRENT_DATE - INTERVAL '20 days', 3, 1, CURRENT_TIMESTAMP - INTERVAL '25 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(1, 1, 'Какой оператор используется для вывода текста на экран в Python?', 'SINGLE_CHOICE', 
 '["print()", "echo()", "console.log()", "write()"]', '0', 2, 1),
(2, 1, 'Какой тип данных у значения 3.14?', 'SINGLE_CHOICE',
 '["int", "float", "string", "boolean"]', '1', 2, 2),
(3, 1, 'Какое ключевое слово объявляет функцию в Python? (одно слово)', 'TEXT_AUTO',
 '[]', 'def', 3, 3),
(4, 1, 'Объясните своими словами, чем цикл for отличается от while и когда какой лучше использовать.', 'TEXT_OPEN',
 '[]', '', 5, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(1, 1, 3, 2, CURRENT_TIMESTAMP - INTERVAL '25 days'),
(2, 1, 4, 2, CURRENT_TIMESTAMP - INTERVAL '25 days');

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(1, 1, CURRENT_TIMESTAMP - INTERVAL '18 days', 5, 7, 9, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '17 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(1, 1, '0', true, 2, NULL),
(1, 2, '0', false, 0, NULL),
(1, 3, 'def', true, 3, NULL),
(1, 4, 'for используется для перебора коллекций, while - для циклов с условием', NULL, 0, 4);

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(2, 2, CURRENT_TIMESTAMP - INTERVAL '19 days', 7, 7, 12, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '18 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(2, 1, '0', true, 2, NULL),
(2, 2, '1', true, 2, NULL),
(2, 3, 'def', true, 3, NULL),
(2, 4, 'for удобен когда знаем сколько итераций, while когда зависит от условия. for проще и безопаснее для коллекций, while универсальнее', NULL, 0, 5);

-- ==========================================
-- ДЗ 2: Условные операторы (Тема: Условия и циклы)
-- ==========================================
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(2, 1, 'Условные операторы', 'Практика с if-else и циклами', 2,
 CURRENT_DATE - INTERVAL '10 days', 2, 1, CURRENT_TIMESTAMP - INTERVAL '15 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(5, 2, 'Что выведет код: print(5 > 3 and 2 < 1)?', 'SINGLE_CHOICE',
 '["True", "False", "Error", "None"]', '1', 2, 1),
(6, 2, 'Какие операторы цикла существуют в Python? (выберите все правильные)', 'MULTIPLE_CHOICE',
 '["for", "while", "do-while", "foreach"]', '0,1', 3, 2),
(7, 2, 'Напишите условие, которое проверяет, что число x больше 10 И меньше 20', 'TEXT_AUTO',
 '[]', '10 < x < 20', 3, 3),
(8, 2, 'Напишите программу, которая выводит все четные числа от 1 до 10', 'TEXT_OPEN',
 '[]', '', 4, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(3, 2, 3, 2, CURRENT_TIMESTAMP - INTERVAL '15 days'),
(4, 2, 4, 2, CURRENT_TIMESTAMP - INTERVAL '15 days');

-- Смирнов: первая попытка (не учитывается) + вторая попытка (учитывается)
INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(3, 3, CURRENT_TIMESTAMP - INTERVAL '12 days', 3, 8, NULL, 'SUBMITTED', NULL),
(4, 3, CURRENT_TIMESTAMP - INTERVAL '9 days', 6, 8, 10, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '8 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(3, 5, '0', false, 0, NULL),
(3, 6, '0', false, 0, NULL),
(3, 7, 'x > 10 and x < 20', true, 3, NULL),
(3, 8, 'for i in range(1,11): if i%2==0: print(i)', NULL, 0, NULL),
(4, 5, '1', true, 2, NULL),
(4, 6, '0,1', true, 3, NULL),
(4, 7, 'x > 10 and x < 20', true, 3, NULL),
(4, 8, 'for i in range(2, 11, 2): print(i)', NULL, 0, 4);

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(5, 4, CURRENT_TIMESTAMP - INTERVAL '11 days', 8, 8, 12, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '10 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(5, 5, '1', true, 2, NULL),
(5, 6, '0,1', true, 3, NULL),
(5, 7, '10 < x < 20', true, 3, NULL),
(5, 8, 'for i in range(1, 11):\n    if i % 2 == 0:\n        print(i)', NULL, 0, 4);

-- ==========================================
-- ДЗ 3: Работа с функциями (Тема: Функции)
-- ==========================================
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(3, 1, 'Работа с функциями', 'Определение и использование функций', 3,
 CURRENT_DATE + INTERVAL '5 days', NULL, 1, CURRENT_TIMESTAMP - INTERVAL '10 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(9, 3, 'Что возвращает функция по умолчанию, если не указан return?', 'SINGLE_CHOICE',
 '["None", "0", "False", "\"\""]', '0', 2, 1),
(10, 3, 'Какие из следующих утверждений о функциях верны? (выберите все)', 'MULTIPLE_CHOICE',
 '["Функция может принимать параметры", "Функция всегда должна что-то возвращать", "Функция может вызывать саму себя (рекурсия)", "В Python нельзя передавать функции как аргументы"]', '0,2', 3, 2),
(11, 3, 'Напишите имя встроенной функции Python, которая возвращает длину списка', 'TEXT_AUTO',
 '[]', 'len', 2, 3),
(12, 3, 'Напишите функцию, которая принимает два числа и возвращает их сумму', 'TEXT_OPEN',
 '[]', '', 5, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(5, 3, 3, 2, CURRENT_TIMESTAMP - INTERVAL '10 days'),
(6, 3, 4, 2, CURRENT_TIMESTAMP - INTERVAL '10 days');

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(6, 5, CURRENT_TIMESTAMP - INTERVAL '3 days', 7, 7, 11, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '2 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(6, 9, '0', true, 2, NULL),
(6, 10, '0,2', true, 3, NULL),
(6, 11, 'len', true, 2, NULL),
(6, 12, 'def add(a, b):\n    return a + b', NULL, 0, 4);

-- ==========================================
-- ДЗ 4: Структуры данных (Тема: Структуры данных) - НЕ СДАНО
-- ==========================================
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(4, 1, 'Работа со списками и словарями', 'Практика с коллекциями', 4,
 CURRENT_DATE + INTERVAL '12 days', 2, 1, CURRENT_TIMESTAMP - INTERVAL '5 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(13, 4, 'Какой метод добавляет элемент в конец списка?', 'SINGLE_CHOICE',
 '["append()", "add()", "push()", "insert()"]', '0', 2, 1),
(14, 4, 'Какие коллекции в Python упорядочены? (выберите все)', 'MULTIPLE_CHOICE',
 '["list", "dict", "set", "tuple"]', '0,3', 3, 2),
(15, 4, 'Как получить значение из словаря по ключу "name" безопасно?', 'TEXT_AUTO',
 '[]', 'dict.get', 3, 3),
(16, 4, 'Создайте список квадратов чисел от 1 до 5 используя list comprehension', 'TEXT_OPEN',
 '[]', '', 4, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(7, 4, 3, 2, CURRENT_TIMESTAMP - INTERVAL '5 days'),
(8, 4, 4, 2, CURRENT_TIMESTAMP - INTERVAL '5 days');

-- ==========================================
-- ПРОБНИКИ (Тема: Пробник)
-- ==========================================

-- Пробник №1 (октябрь 2025)
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(5, 1, 'Пробный экзамен - Октябрь 2025', 'Комплексная проверка знаний', 7,
 CURRENT_DATE - INTERVAL '90 days', 1, 1, CURRENT_TIMESTAMP - INTERVAL '95 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(17, 5, 'Какой результат выполнения: type([1, 2, 3])?', 'SINGLE_CHOICE',
 '["<class ''list''>", "<class ''tuple''>", "<class ''array''>", "<class ''set''>"]', '0', 5, 1),
(18, 5, 'Что будет выведено: print(''Hello'' * 3)?', 'SINGLE_CHOICE',
 '["HelloHelloHello", "Hello 3", "Error", "Hello Hello Hello"]', '0', 5, 2),
(19, 5, 'Какие типы данных в Python являются изменяемыми? (выберите все)', 'MULTIPLE_CHOICE',
 '["list", "tuple", "dict", "str"]', '0,2', 10, 3),
(20, 5, 'Напишите одной строкой список квадратов чисел от 1 до 5 (list comprehension)', 'TEXT_OPEN',
 '[]', '', 10, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(9, 5, 3, 2, CURRENT_TIMESTAMP - INTERVAL '95 days'),
(10, 5, 4, 2, CURRENT_TIMESTAMP - INTERVAL '95 days');

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(7, 9, CURRENT_TIMESTAMP - INTERVAL '88 days', 10, 20, 17, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '87 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(7, 17, '0', true, 5, NULL),
(7, 18, '0', true, 5, NULL),
(7, 19, '0', false, 0, NULL),
(7, 20, '[i*i for i in range(1,6)]', NULL, 0, 7);

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(8, 10, CURRENT_TIMESTAMP - INTERVAL '87 days', 20, 20, 23, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '86 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(8, 17, '0', true, 5, NULL),
(8, 18, '0', true, 5, NULL),
(8, 19, '0,2', true, 10, NULL),
(8, 20, '[x**2 for x in range(1, 6)]', NULL, 0, 3);

-- Пробник №2 (декабрь 2025)
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(6, 1, 'Пробный экзамен - Декабрь 2025', 'Комплексная проверка знаний', 7,
 CURRENT_DATE - INTERVAL '30 days', 1, 1, CURRENT_TIMESTAMP - INTERVAL '35 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(21, 6, 'Что выведет: len("Python")?', 'SINGLE_CHOICE',
 '["6", "5", "7", "Error"]', '0', 5, 1),
(22, 6, 'Какой метод преобразует строку в список?', 'SINGLE_CHOICE',
 '["split()", "join()", "list()", "array()"]', '0', 5, 2),
(23, 6, 'Выберите все способы создания пустого словаря', 'MULTIPLE_CHOICE',
 '["dict()", "{}", "[]", "set()"]', '0,1', 10, 3),
(24, 6, 'Напишите функцию, которая возвращает максимальное число из списка', 'TEXT_OPEN',
 '[]', '', 10, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(11, 6, 3, 2, CURRENT_TIMESTAMP - INTERVAL '35 days'),
(12, 6, 4, 2, CURRENT_TIMESTAMP - INTERVAL '35 days');

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(9, 11, CURRENT_TIMESTAMP - INTERVAL '28 days', 15, 20, 21, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '27 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(9, 21, '0', true, 5, NULL),
(9, 22, '0', true, 5, NULL),
(9, 23, '0,1', true, 10, NULL),
(9, 24, 'def max_num(lst):\n    return max(lst)', NULL, 0, 6);

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(10, 12, CURRENT_TIMESTAMP - INTERVAL '29 days', 20, 20, 26, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '28 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(10, 21, '0', true, 5, NULL),
(10, 22, '0', true, 5, NULL),
(10, 23, '0,1', true, 10, NULL),
(10, 24, 'def find_max(numbers):\n    max_val = numbers[0]\n    for n in numbers:\n        if n > max_val:\n            max_val = n\n    return max_val', NULL, 0, 6);

-- Пробник №3 (февраль 2026)
INSERT INTO homeworks (id, course_id, title, description, topic_id, due_date, max_attempts, created_by, created_at) VALUES
(7, 1, 'Пробный экзамен - Февраль 2026', 'Комплексная проверка знаний', 7,
 CURRENT_DATE - INTERVAL '5 days', 1, 1, CURRENT_TIMESTAMP - INTERVAL '10 days');

INSERT INTO homework_questions (id, homework_id, text, type, options, correct_answer, points, position) VALUES
(25, 7, 'Что вернет: bool([])?', 'SINGLE_CHOICE',
 '["False", "True", "[]", "None"]', '0', 5, 1),
(26, 7, 'Какие структуры данных не допускают дубликаты?', 'SINGLE_CHOICE',
 '["set", "list", "tuple", "dict"]', '0', 5, 2),
(27, 7, 'Выберите все итерируемые объекты', 'MULTIPLE_CHOICE',
 '["list", "int", "str", "range"]', '0,2,3', 10, 3),
(28, 7, 'Реализуйте функцию, которая возвращает факториал числа', 'TEXT_OPEN',
 '[]', '', 10, 4);

INSERT INTO homework_assignments (id, homework_id, student_id, curator_id, assigned_at) VALUES
(13, 7, 3, 2, CURRENT_TIMESTAMP - INTERVAL '10 days'),
(14, 7, 4, 2, CURRENT_TIMESTAMP - INTERVAL '10 days');

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(11, 13, CURRENT_TIMESTAMP - INTERVAL '3 days', 15, 20, 25, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '2 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(11, 25, '0', true, 5, NULL),
(11, 26, '0', true, 5, NULL),
(11, 27, '0,2', false, 0, NULL),
(11, 28, 'def factorial(n):\n    if n == 0: return 1\n    return n * factorial(n-1)', NULL, 0, 10);

INSERT INTO submissions (id, assignment_id, submitted_at, auto_score, auto_max_score, grade, status, graded_at) VALUES
(12, 14, CURRENT_TIMESTAMP - INTERVAL '4 days', 20, 20, 27, 'GRADED', CURRENT_TIMESTAMP - INTERVAL '3 days');

INSERT INTO submission_answers (submission_id, question_id, answer, is_correct, score, curator_score) VALUES
(12, 25, '0', true, 5, NULL),
(12, 26, '0', true, 5, NULL),
(12, 27, '0,2,3', true, 10, NULL),
(12, 28, 'def factorial(n):\n    result = 1\n    for i in range(1, n+1):\n        result *= i\n    return result', NULL, 0, 7);

-- Обновляем счетчики
ALTER SEQUENCE topics_id_seq RESTART WITH 8;
ALTER SEQUENCE homeworks_id_seq RESTART WITH 8;
ALTER SEQUENCE homework_questions_id_seq RESTART WITH 29;
ALTER SEQUENCE homework_assignments_id_seq RESTART WITH 15;
ALTER SEQUENCE submissions_id_seq RESTART WITH 13;
ALTER SEQUENCE submission_answers_id_seq RESTART WITH 100;

-- Информация
SELECT '✅ Создано тем: ' || COUNT(*) FROM topics;
SELECT '✅ Создано домашних заданий: ' || COUNT(*) FROM homeworks;
SELECT '✅ Создано вопросов: ' || COUNT(*) FROM homework_questions;
SELECT '✅ Создано назначений: ' || COUNT(*) FROM homework_assignments;
SELECT '✅ Создано решений: ' || COUNT(*) FROM submissions;
SELECT '✅ Готово! Данные для тестирования графиков загружены.' as status;
