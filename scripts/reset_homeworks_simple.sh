#!/bin/bash
# Простой скрипт для очистки домашних заданий через SQL

echo "🗑️  Очистка домашних заданий..."

docker exec info_school-postgres-1 psql -U infoschool -d infoschool << EOF
-- Удаляем ответы
DELETE FROM submission_answers;

-- Удаляем решения
DELETE FROM submissions;

-- Удаляем назначения
DELETE FROM homework_assignments;

-- Удаляем вопросы
DELETE FROM homework_questions;

-- Удаляем домашние задания
DELETE FROM homeworks;

-- Сбрасываем последовательности
ALTER SEQUENCE homeworks_id_seq RESTART WITH 1;
ALTER SEQUENCE homework_questions_id_seq RESTART WITH 1;
ALTER SEQUENCE homework_assignments_id_seq RESTART WITH 1;
ALTER SEQUENCE submissions_id_seq RESTART WITH 1;
ALTER SEQUENCE submission_answers_id_seq RESTART WITH 1;

SELECT 'Домашние задания удалены' as status;
EOF

echo "✅ Готово! Все домашние задания и связанные данные удалены."
echo "📌 Теперь можете создавать новые ДЗ через веб-интерфейс"
