# MediaHub Server

MediaHub Server — backend пет-проекта на Kotlin и Ktor для ведения единой
медиатеки. Он объединяет фильмы, сериалы, аниме и музыкальные альбомы в одном
профиле, хранит прогресс пользователя и показывает личные и внешние рейтинги.

Этот репозиторий содержит только серверную часть MediaHub: REST API,
бизнес-логику, работу с данными и интеграции с внешними сервисами.

## Идея проекта

Коллекции и история просмотров обычно распределены между разными сервисами.
MediaHub собирает их в одном месте и помогает ответить на простые вопросы:

- что я уже посмотрел или прослушал;
- на чём остановился;
- что хочу посмотреть позже;
- как контент оценили другие пользователи;
- какую оценку поставил я сам.

MediaHub не хранит и не воспроизводит видео или музыку. Это персональный каталог
и трекер прогресса.

## Возможности

- регистрация, авторизация и профиль пользователя;
- поиск фильмов, сериалов, аниме и музыкальных альбомов;
- просмотр карточек контента и внешних рейтингов;
- добавление контента в личную медиатеку;
- статусы `PLANNED`, `IN_PROGRESS`, `ON_HOLD`, `COMPLETED` и `DROPPED`;
- отслеживание просмотренных эпизодов или прослушанных треков;
- личные оценки по шкале от 1 до 10;
- фильтрация коллекции по типу, статусу и рейтингу.

### Пользовательские сценарии

```mermaid
flowchart LR
    Guest([Гость])
    User([Пользователь])
    Admin([Администратор])

    subgraph MediaHub[MediaHub Server]
        direction TB

        subgraph Account[Аккаунт]
            Register([Зарегистрироваться])
            Login([Войти в систему])
            EditProfile([Редактировать профиль])
        end

        subgraph Catalog[Каталог]
            Search([Искать контент])
            ViewCard([Просматривать карточку])
            ViewRatings([Смотреть внешние рейтинги])
        end

        subgraph Library[Личная медиатека]
            ViewLibrary([Просматривать коллекцию])
            AddMedia([Добавлять контент])
            RemoveMedia([Удалять контент])
            ChangeStatus([Изменять статус])
            TrackProgress([Обновлять прогресс])
            RateMedia([Ставить личную оценку])
            FilterLibrary([Фильтровать коллекцию])
        end

        subgraph Administration[Администрирование]
            ViewUsers([Просматривать пользователей])
            ModerateCatalog([Скрывать ошибки и дубликаты])
            RefreshMetadata([Обновлять метаданные])
            MonitorProviders([Контролировать интеграции])
        end
    end

    Guest --> Register
    Guest --> Login
    Guest --> Search
    Guest --> ViewCard
    Guest --> ViewRatings

    User --> EditProfile
    User --> Search
    User --> ViewCard
    User --> ViewRatings
    User --> ViewLibrary
    User --> AddMedia
    User --> RemoveMedia
    User --> ChangeStatus
    User --> TrackProgress
    User --> RateMedia
    User --> FilterLibrary

    Admin --> ViewUsers
    Admin --> ModerateCatalog
    Admin --> RefreshMetadata
    Admin --> MonitorProviders

    ViewCard -. включает .-> ViewRatings
    AddMedia -. требует .-> ViewCard
    RemoveMedia -. требует .-> ViewLibrary
    ChangeStatus -. требует .-> ViewLibrary
    TrackProgress -. требует .-> ViewLibrary
    RateMedia -. требует .-> ViewLibrary
    FilterLibrary -. расширяет .-> ViewLibrary
```

## Основная бизнес-логика

- один объект добавляется в коллекцию пользователя только один раз;
- новый элемент получает статус `PLANNED` и нулевой прогресс;
- прогресс находится в пределах от `0` до общего количества эпизодов или
  треков;
- после начала просмотра статус автоматически меняется на `IN_PROGRESS`;
- при достижении максимального прогресса устанавливается `COMPLETED`;
- личная оценка принадлежит конкретному пользователю и не изменяет внешний
  рейтинг;
- при недоступности внешнего API сохраняется последнее успешно полученное
  значение;
- пользователь управляет только собственной коллекцией.

Основные сущности проекта: `User`, `MediaItem`, `UserLibraryEntry`,
`ExternalRating` и `ExternalReference`.

## Архитектура

MediaHub Server развивается как модульный монолит: приложение запускается одним
процессом, но каждая бизнес-возможность находится в отдельном Gradle-модуле.
Такие границы упрощают разработку сейчас и позволяют позднее выделить части
системы в самостоятельные микросервисы.

```text
server/
├── app/                  # запуск Ktor и сборка приложения
├── core/                 # общие технические типы
├── features/
    ├── identity/         # пользователи и авторизация
    ├── catalog/          # контент и внешние рейтинги
    └── library/          # коллекция, прогресс и личные оценки
└── integrations/
    ├── anilist/          # аниме
    ├── tmdb/             # фильмы и сериалы
    └── musicbrainz/      # музыкальные альбомы
```

| Модуль | Ответственность |
|---|---|
| `app` | Запуск сервера, конфигурация Ktor и подключение модулей |
| `core` | Общие ошибки и технические типы |
| `identity` | Пользователи, профиль и авторизация |
| `catalog` | Каталог, поиск, метаданные и внешние рейтинги |
| `library` | Личная коллекция, статусы, прогресс и оценки |
| `integrations:*` | Адаптеры внешних API для каталога |

```mermaid
flowchart TB
    APP[app<br/>Ktor REST API]
    IDENTITY[identity]
    CATALOG[catalog]
    LIBRARY[library]
    CORE[core]
    ANILIST[integrations:anilist]
    TMDB[integrations:tmdb]
    MUSIC[integrations:musicbrainz]
    DB[(База данных)]
    PROVIDERS[Внешние API]

    APP --> IDENTITY
    APP --> CATALOG
    APP --> LIBRARY
    IDENTITY --> CORE
    CATALOG --> CORE
    LIBRARY --> CORE
    APP --> ANILIST
    APP --> TMDB
    APP --> MUSIC
    ANILIST --> CATALOG
    TMDB --> CATALOG
    MUSIC --> CATALOG
    IDENTITY -.-> DB
    CATALOG -.-> DB
    LIBRARY -.-> DB
    ANILIST -.-> PROVIDERS
    TMDB -.-> PROVIDERS
    MUSIC -.-> PROVIDERS
```

Функциональные модули не зависят друг от друга напрямую. `app` связывает их и
выступает точкой композиции зависимостей.

## Технологии

- Kotlin 2.3;
- Ktor 3.6;
- Gradle 9 с Kotlin DSL;
- JDK 21;
- Kotlinx Serialization;
- Logback;
- Ktor Test Host.

Версии плагинов и библиотек собраны в `gradle/libs.versions.toml`.

## Запуск

Для работы необходим JDK 21.

```bash
cd server
./gradlew clean test
./gradlew :app:run
```

После запуска сервер доступен по адресу `http://localhost:8080`.

Проверить состояние модулей можно через следующие endpoints:

| Метод | Endpoint |
|---|---|
| `GET` | `/health` |
| `GET` | `/api/v1/identity/health` |
| `GET` | `/api/v1/catalog/health` |
| `GET` | `/api/v1/library/health` |

## Текущее состояние

Уже настроены:

- многомодульная Gradle-сборка;
- запускаемый Ktor-сервер;
- функциональные модули `identity`, `catalog` и `library`;
- интеграционные модули `anilist`, `tmdb` и `musicbrainz`;
- health endpoints и тест запуска приложения.

Следующие этапы:

- реализовать регистрацию и авторизацию;
- подключить базу данных и миграции;
- добавить API каталога и личной медиатеки;
- подключить внешние источники метаданных и рейтингов;
- покрыть бизнес-сценарии тестами.
