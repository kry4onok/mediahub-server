# MediaHub Server

[Краткий сценарий показа на экзамене и соответствие лабораторным](docs/exam-demo.md).

[Последняя проверка Android/iOS, двух API-провайдеров и Kafka](client/docs/verification/2026-12-26-remaining-fixes.md).


Backend личной медиатеки на Kotlin: аккаунт, каталог фильмов/сериалов/аниме,
статусы просмотра, прогресс и оценки. Реализация лабораторных работ 2–3 развивает
модули первой лабы в три независимых сервиса.

## Запуск

Нужны Docker с Compose v2 и доступ к интернету для первой сборки. JDK 21 нужен
для локального запуска Gradle и тестов; Docker собирает приложение самостоятельно.

```sh
cd server
./scripts/dev-up.sh
```

Скрипт создаёт `.env` со случайными локальными секретами, если файла ещё нет,
затем собирает образы и ждёт готовности backend. `.env.example` описывает настройки
для ручной конфигурации. Существующий `.env` скрипт сохраняет; все шесть секретов
в нём должны быть заполнены. Первая сборка скачивает Gradle и зависимости.

- REST: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger
- Проверка входной точки: http://localhost:8080/health
- Готовность сервисов: `/api/v1/{identity,catalog,library}/health/ready`

```sh
docker compose ps -a
docker compose logs -f identity catalog library
docker compose down
```

Обычный `down` сохраняет данные. PostgreSQL и Kafka используют именованные тома.
Чтобы сменить публичный порт, задайте `SERVER_PORT` в `.env`.
Внешние gRPC-порты и базы не публикуются.

## Архитектура

```mermaid
flowchart LR
    Client[Клиенты] -->|REST| Edge[HTTP proxy]
    Edge --> Identity[identity]
    Edge --> Catalog[catalog]
    Edge --> Library[library]
    Identity --> IdentityDB[(identity DB)]
    Catalog --> CatalogDB[(catalog DB)]
    Library --> LibraryDB[(library DB + outbox)]
    Library -->|gRPC: пользователь| Identity
    Library -->|gRPC: контент| Catalog
    LibraryDB --> Relay[Outbox relay]
    Relay --> Kafka[Kafka]
    Kafka -->|личные оценки| Catalog
```

| Сервис | Ответственность |
|---|---|
| `identity` | Регистрация, BCrypt, JWT, профиль, gRPC-проверка пользователя |
| `catalog` | Каталог, поиск, внешняя оценка и проекция пользовательского рейтинга |
| `library` | Личная медиатека, независимое избранное, прогресс, оценки, outbox |

У каждого сервиса собственные процесс, Dockerfile, миграции, БД и пользователь БД.
Для локального запуска три изолированные базы размещены в одном PostgreSQL.
Сервисы не читают чужие таблицы и не подключают чужие feature-модули.

В `features/*` находятся домен, use case, порты и адаптеры хранения/REST.
`services/*` собирают зависимости и запускают процесс. `contracts` содержит
protobuf и версионированное событие. `platform/runtime` содержит инфраструктуру
HTTP/JWT, БД, gRPC и lifecycle; `platform/messaging` — транспорт Kafka.
Бизнес-логика не зависит от gRPC, Kafka или HTTP DTO.

## Реализованные сценарии

- Регистрация, вход по паролю, JWT, чтение и изменение профиля.
- Создание нормализованной карточки контента, поиск, фильтры, пагинация.
- Добавление в медиатеку с проверкой существования пользователя и контента по gRPC.
- Статусы `PLANNED`, `IN_PROGRESS`, `ON_HOLD`, `COMPLETED`, `DROPPED`.
- Автоматический переход к `IN_PROGRESS` при положительном прогрессе и к
  `COMPLETED` при достижении числа эпизодов; фильм имеет одну единицу прогресса.
- Личная оценка `1..10`, её очистка, удаление записи, фильтрация медиатеки.
- Независимое избранное: идемпотентные PUT/DELETE, собственный список; удаление прогресса сохраняет сердечко.
- Настоящий HTTPS-поиск и импорт AniList/TMDB с нормализацией метаданных и защитой от повторного импорта.
- Защита принадлежности записей, уникальности и конкурентных обновлений.
- Асинхронный общий пользовательский рейтинг `communityRating` и `ratingsCount`.
  Он независим от `externalRating` и обновляется после доставки Kafka-события.

Каталог хранит нормализованные карточки локально; метаданные можно создать вручную
или импортировать через настоящие серверные адаптеры. AniList не требует ключа.
Для TMDB задайте API Read Access Token в `server/.env` как `TMDB_ACCESS_TOKEN`
и из `server/` выполните `docker compose up -d catalog`. Секрет остаётся на сервере;
без него TMDB возвращает явный 503 `provider_not_configured`. Неизвестное число
эпизодов не выдумывается: поиск показывает результат, импорт AniList требует
подтверждённого объёма. Повторный импорт той же внешней ссылки возвращает имеющуюся
карточку. Рекомендации и административные роли в этот объём не входят.

## REST для клиентов

Все данные передаются в JSON. После `POST /api/v1/identity/login` передавайте
`Authorization: Bearer <accessToken>`. В Swagger можно использовать **Authorize**.

| Метод | Путь | Назначение |
|---|---|---|
| POST | `/api/v1/identity/register` | Регистрация |
| POST | `/api/v1/identity/login` | Вход |
| GET / PATCH | `/api/v1/identity/me` | Профиль |
| GET / POST | `/api/v1/catalog/items` | Поиск / создание карточки |
| GET | `/api/v1/catalog/items/{id}` | Карточка и рейтинги |
| GET | `/api/v1/catalog/external/{provider}` | Поиск AniList/TMDB (`query`, `type`) |
| POST | `/api/v1/catalog/external/{provider}/{externalId}/import` | Импорт (`type`), без дубликатов |
| GET / POST | `/api/v1/library/items` | Медиатека / добавление |
| GET | `/api/v1/library/items/by-media/{mediaId}` | Точная запись текущего пользователя |
| GET | `/api/v1/library/favorites` | Список избранного (`limit`, `offset`) |
| GET / PUT / DELETE | `/api/v1/library/favorites/{mediaId}` | Проверить / добавить / убрать избранное |
| PATCH / DELETE | `/api/v1/library/items/{id}` | Изменение / удаление |

Создание карточки, внешний поиск/импорт и все операции личной медиатеки/избранного требуют JWT. Поиск и карточка
публичны. Поиск каталога принимает `type`, `query`, `limit`, `offset`; медиатека —
`status`, `minimumRating`, `limit`, `offset`. `limit` — `1..100`.

Для `PATCH` медиатеки передавайте `version` из последнего ответа. Устаревшая
версия возвращает `409`; клиент должен перечитать запись. Тело изменения,
например: `{"version":0,"progress":3,"rating":9}`. Для очистки оценки:
`{"version":1,"clearRating":true}`.

Ошибки имеют вид `{"code":"invalid_library_entry","message":"..."}`.
Используются `400`, `401`, `404`, `409`, `503` (временная недоступность) и `504`
(истёк срок вызова зависимости). Неожиданная ошибка даёт безопасный `500`.
`X-Request-ID` связывает REST, gRPC и логи. Изменяющие запросы автоматически
не повторяются: после неопределённого результата перечитайте состояние.

## Проверки

```sh
cd server
./gradlew ktlintCheck test               # без Docker
./gradlew integrationTest                # PostgreSQL + Kafka через Testcontainers
./scripts/test-system.sh                # отдельный Compose + полный бизнес-сценарий
```

Сквозные тесты создают отдельный проект `mediahub-it-*` на порту 18080, проверяют
успех, валидацию, чужие записи, версии, отключение gRPC-сервисов и восстановление
Kafka/outbox после перезапуска library. Их временные тома удаляются при завершении.
Основной Compose-проект не останавливается. Тестовый порт можно переопределить
через `MEDIAHUB_TEST_PORT`. Если запущен мобильный fault proxy на 18080,
используйте `MEDIAHUB_TEST_PORT=18082 ./scripts/test-system.sh`.

Отчёты Gradle находятся в `*/build/reports/tests/`, логи неудачного сквозного
запуска — в `server/build/system-test/compose.log`. CI выполняет все три группы
проверок; отсутствие Docker не превращается в успешный integration test.

## Технологии и дальнейшие пояснения

Ktor обслуживает REST, grpc-kotlin генерирует coroutine API, Hibernate/JPA
отвечает за хранение, Flyway — за схему, HikariCP — за соединения. Kafka доставляет
снимки оценок через transactional outbox; PostgreSQL остаётся источником истины.
Для Kotlin используются официальный стиль, KtLint и JUnit/Testcontainers.
Версии библиотек собраны в `server/gradle/libs.versions.toml`.

[Обработка отказов, миграция данных и соответствие ТЗ](docs/labs-2-3.md).

## Мобильный клиент — лабораторная №4

Android/iOS-приложение вынесено в отдельный репозиторий
[mediahub-client](https://github.com/kry4onok/mediahub-client) и подключено в `client/`
как Git submodule. Серверный коммит фиксирует точную версию клиента; Gradle-сборки,
зависимости и история клиентского проекта ведутся отдельно.
Разработка клиента ведётся в `features/lab-4` репозитория `mediahub-client`.
После загрузки submodule его HEAD закреплён на коммите; для редактирования клиента
можно выполнить `git -C client switch features/lab-4`.

После клонирования или переключения серверной ветки загрузите закреплённый клиент:

```sh
git submodule update --init --recursive
```

Либо клонируйте сразу с `--recurse-submodules`. Чтобы воспроизвести сдаваемую пару,
нужны серверная ветка `features/lab-4` и указанный в ней коммит submodule,
а не произвольный последний коммит клиентской ветки.

[Сборка и запуск клиента](client/README.md),
[пользовательские сценарии](client/USE_CASES.md),
[скриншоты настоящих приложений](client/screens/).
Изменения API, необходимые клиенту, описаны в OpenAPI: точечное чтение своей записи
медиатеки по ID и по произведению позволяет проверить результат потерянного ответа.
