# ai-service — Экспорт датасета и ML-пайплайн (EditorialWeb)

## 1. Конфигурация
Параметры разметки и сплита зафиксированы в `src/main/resources/pipeline-config.yaml`:
- Окно наблюдения вовлечённости: `168` часов после `published_at`.
- Формула `engagementScore`: `w1_positive * positive_count - w2_dislike * dislike_count + w3_comments * comments_count`
  (`w1=1.0`, `w2=1.5`, `w3=2.0`; учитываются реакции `LIKE, MELTING, MINDBLOWN, HOT, FIRE`, `DISLIKE`, игнорируются `CRYING, THINKING, FROZEN`, учитываются только комментарии с `is_deleted = FALSE`).
- Пороги классов: `< 5.0 -> LOW`, `[5.0, 25.0) -> MEDIUM`, `>= 25.0 -> HIGH`.
- История автора считается строго по решённым статьям (`PUBLISHED`/`REJECTED`), у которых `decision_time < article.created_at`; для нового автора значение `0.5`.
- Сплит: `seed=42`, `70% / 15% / 15%` со стратификацией и дедупликацией по SHA-256 `textHash`.

## 2. Входной публичный корпус (опционально)
Положите файл `ai-service/data/raw/public_corpus.jsonl` (1 JSON-объект на строку):
```json
{"title": "...", "content": "...", "hasCover": true, "imagesCount": 2, "likes": 15, "dislikes": 1, "comments": 4, "approvalLabel": 1}