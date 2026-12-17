# Лабораторные работы 2–3: устройство и проверка

## Соответствие требованиям

| Пункт | Реализация | Проверка |
|---|---|---|
| Микросервисы | Три JVM-сервиса и отдельные базы; REST через edge, внутренние чтения по gRPC | `services/*`, `contracts/src/main/proto`, system tests |
| Корутины | Параллельные проверки пользователя/контента; ограниченный JDBC dispatcher; фоновые relay/consumer | `LibraryDependenciesTest`, `GrpcReadPolicyTest` |
| Kafka | Перенос личных оценок в общий рейтинг каталога, outbox и идемпотентная проекция | `JpaLibraryRepositoryIntegrationTest`, `JpaRatingsIntegrationTest`, `RatingConsumerIntegrationTest` |
| Ошибки | Domain/port/application ошибки, REST/gRPC mapping, cancellation, deadline/retry | gRPC transport tests и ошибочные system tests |
| Бизнес-тесты | Регистрация/пароли, каталог, статусы/прогресс/оценки, дубликаты и версии | `test`, `integrationTest` |
| Сквозной сценарий | Регистрация → карточка → медиатека → прогресс → оценка → Kafka → общий рейтинг | `BackendSystemTest` |
| Docker | Multi-stage Dockerfile каждого сервиса, JRE, non-root, cache mount, Compose | `scripts/dev-up.sh`, `scripts/test-system.sh` |
| Graceful shutdown | Остановка HTTP, отмена/join workers, закрытие Kafka/gRPC/JPA/Hikari; сохраняемый outbox | System test с остановкой library при выключенной Kafka |
| KtLint | Общая конфигурация и Gradle plugin всех Kotlin-модулей и Kotlin scripts | `ktlintCheck` в CI |

В первой лабе сохранены реальные use case и PostgreSQL. Исправлен отсутствующий
пример окружения; добавлены проверки полного API, сетевых сбоев и транзакционных
событий. Монолитная точка запуска заменена сервисами; исходная история доступна
на ветке `feature/lab-1`.

## Согласованность и доставка

Запись медиатеки и событие сохраняются одной транзакцией. Событие содержит
версию схемы, eventId, entryId, mediaId, версию агрегата, оценку, признак удаления
и время; email, пароля и JWT в нём нет. Вызовы других сервисов выполняются до
локальной транзакции. При недоступной зависимости частичная запись не создаётся.

Relay захватывает одну запись с lease 30 секунд через `FOR UPDATE SKIP LOCKED`.
После broker ack он отмечает её опубликованной с проверкой claim token. Сбой
между публикацией и отметкой допускает повтор. Producer использует `acks=all`,
идемпотентность, request timeout 3 секунды и delivery timeout 5 секунд.

Catalog применяет только более новую версию вклада конкретной записи. Оценки
агрегируются SQL-запросом без гонки read-modify-write счётчиков. Tombstone
сохраняется: запоздалое событие не возвращает удалённый вклад. Повторное
добавление контента создаёт новый entryId.

Offset подтверждается после commit проекции. При ошибке БД consumer возвращается
к необработанному offset; другие партиции могут продолжать работу. Неподдерживаемые
и невалидные события публикуются в `library.entry-changed.v1.dlq` до commit offset.
Если отправка DLQ не удалась, сообщение остаётся для повторной обработки.

При недоступной Kafka личные изменения доступны сразу из library DB, а общий
рейтинг временно отстаёт. После восстановления relay догоняет backlog. При
перезапуске неотправленная запись снова доступна после окончания lease.

Kafka topic хранит события 7 дней. Опубликованный outbox очищается ограниченными
пачками спустя 7 дней; неопубликованные записи не удаляются. Проекция и tombstone
хранятся постоянно. Kafka не является полной резервной копией каталога: при восстановлении старого
backup за пределами retention требуется согласованное восстановление данных и
позиции consumer. Сохраняйте резервные копии всех трёх баз. Инструкция backfill
ниже предназначена для переноса в пустые целевые базы.

## Сроки и завершение

gRPC-чтение ограничено общим бюджетом 5 секунд, включая задержки. До трёх попыток
разрешены только для `UNAVAILABLE`, с экспоненциальным backoff и jitter. Ошибки
валидации и `NOT_FOUND` не повторяются. Отмена запроса отменяет дочерние корутины.

JDBC вынесен на dispatcher с ограничением по размеру пула. Настроены connection,
socket, statement и lock timeout. Ошибки БД не раскрываются клиенту. BCrypt
исполняется отдельно от сетевых потоков. Настройки находятся в окружении.

При SIGTERM HTTP получает ограниченное время на завершение активных запросов,
затем отменяются и ожидаются workers; Kafka закрывается с ограниченным timeout,
gRPC — с ожиданием и fallback shutdownNow, затем JPA и пул БД. Compose даёт
30 секунд. Неотправленный outbox и неподтверждённый offset позволяют продолжить
обработку после запуска. Readiness проверяет собственную БД; сбой Kafka не
отключает запись в outbox и весь REST-сервис. После восстановления зависимости
её HTTP readiness может появиться раньше восстановления gRPC-соединения library:
клиент в этот промежуток получает `503`/`504`, пока канал переподключается.
System test ждёт восстановления до 30 секунд и после каждого такого отказа
проверяет отсутствие частичной записи; сервер не повторяет REST-мутации.

Локальный Compose использует закрытую Docker-сеть и сервисный токен для gRPC.
Для размещения вне локального окружения REST должен обслуживаться через HTTPS,
а секреты — передаваться средствами выбранной платформы развёртывания.

История миграций каждого сервиса закреплена в `public.flyway_schema_history`
его базы, чтобы PostgreSQL `search_path` не менял её расположение после первого запуска.

## Перенос данных первой лабы

Новый Compose использует новые тома и три базы. Старый volume автоматически не
переиспользуется и не удаляется. Перед переносом сделайте backup исходной БД.

1. Запустите новый backend: владельцы выполнят Flyway-миграции в новых базах.
2. Остановите `identity`, `catalog`, `library` на время переноса; PostgreSQL и
   Kafka оставьте работающими. Новые целевые таблицы должны быть пустыми.
3. Экспортируйте data-only содержимое каждой старой схемы отдельно и импортируйте
   в одноимённую новую БД под её владельцем. Историю Flyway из общей старой БД
   не переносите. Пользователи, UUID, BCrypt-хеши, даты и версии должны сохраниться.

Пример для одной схемы (URL задаются вами; это не автоматический скрипт миграции):

```sh
pg_dump --data-only --schema=identity --no-owner --no-acl "$SOURCE_DATABASE_URL" > identity-data.sql
psql -v ON_ERROR_STOP=1 "$TARGET_IDENTITY_DATABASE_URL" < identity-data.sql
```

Повторите для `catalog` и `library`. Для существующих оценок заполните outbox
после восстановления library:

```sh
psql -v ON_ERROR_STOP=1 "$TARGET_LIBRARY_DATABASE_URL" < server/docker/postgres/backfill-ratings.sql
```

Backfill создаёт только недостающий снимок текущей версии; повторный запуск
безопасен. Для переноса в уже заполненную целевую БД нужен отдельный план
разрешения конфликтов. Затем запустите сервисы, проверьте `/health/ready`, вход
старого пользователя, медиатеку и сходимость рейтингов.

## Восстановление после отказов

```sh
cd server
docker compose ps -a
docker compose logs --tail=100 library catalog
docker compose restart catalog
```

Проверка backlog (SQL выполняется в БД library):

```sql
SELECT count(*), min(created_at) FROM library.outbox WHERE published_at IS NULL;
```

Для DLQ сначала выясните причину и исправьте контракт/данные или consumer.
После этого администратор может повторно опубликовать исправленный снимок в
основной topic с ключом entryId. Новый snapshot должен иметь актуальную версию;
consumer не применит старую версию поверх новой.

## Референсы решений

- [Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html)
- [Structured concurrency и cancellation](https://kotlinlang.org/docs/coroutines-guide.html)
- [grpc-kotlin: контракты и coroutine stubs](https://grpc.io/docs/languages/kotlin/basics/)
- [gRPC deadlines](https://grpc.io/docs/guides/deadlines/), [retry](https://grpc.io/docs/guides/retry/)
- [Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html)
- [Kafka producer configuration](https://kafka.apache.org/39/configuration/producer-configs/)
- [Ktor request validation](https://ktor.io/docs/server-request-validation.html)
- [KtLint Gradle integration](https://github.com/JLLeitschuh/ktlint-gradle)
- [grpc-java: glibc у Linux code generator](https://github.com/grpc/grpc-java)

- [Flyway: default schema и таблица истории](https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-default-schema-setting)
- [Ktor shutdown hooks](https://api.ktor.io/ktor-server-core/io.ktor.server.engine/add-shutdown-hook.html)


Для мобильного клиента согласованы конечные бюджеты: gRPC 5 секунд на все попытки чтения, gateway 10 секунд ожидания ответа, внешний клиент 12 секунд на запрос. `RPC_DEADLINE_MS` доступен через окружение Compose. Холодный запуск на машине с 8 GB RAM выявил первые ответы до 6,4 секунды; прежний gateway 5 секунд возвращал 504 после фактического выполнения операции. Изменяющие запросы по-прежнему не повторяются автоматически. См. рекомендации [gRPC по deadlines](https://grpc.io/docs/guides/deadlines/) и [AWS по выбору timeout с учётом установления соединения](https://builder.aws.com/content/3EumjoZascWd1oZiEgL8ORlv3qE/timeouts-retries-and-backoff-with-jitter).
