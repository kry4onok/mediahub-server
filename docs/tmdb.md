# Подключение TMDB к MediaHub

1. Войти или создать аккаунт TMDB на компьютере и открыть [Settings → API](https://www.themoviedb.org/settings/api). [Официальная инструкция регистрации](https://developer.themoviedb.org/docs/getting-started).
2. Оформить доступ для учебного некоммерческого приложения. Если форма спрашивает название, указать **MediaHub**; адрес проекта — `https://github.com/kry4onok/mediahub-server`. Описание: «Учебное Kotlin Multiplatform приложение: поиск фильмов и сериалов, личная медиатека и прогресс просмотра». Контактные данные и согласие с условиями заполняет владелец аккаунта.
3. Скопировать **API Read Access Token** из настроек API. MediaHub отправляет его в `Authorization: Bearer …`; короткий API Key для query-параметра `api_key` здесь не используется. [Документация авторизации](https://developer.themoviedb.org/docs/authentication-application).
4. Добавить в игнорируемый `server/.env` без префикса `Bearer `:

```dotenv
TMDB_ACCESS_TOKEN=вставить_свой_API_Read_Access_Token
```

Из корня серверного проекта применить конфигурацию:

```sh
docker compose -f server/compose.yaml up -d --no-deps --force-recreate --wait catalog
python3 server/scripts/verify-redesign.py --output /tmp/mediahub-tmdb-verification.json
```

Проверка выбирает **отсутствующие** в каталоге ссылки отдельно для фильма и сериала; проверяет свежий `createdAt`, ответ импорта с реальным числом частей, повторное чтение сохранённой записи, идемпотентный повтор и отсутствие дублей. Старый импорт не считается проверкой свежего запроса деталей. Если ключа нет, отчёт явно содержит `BLOCKED`, а API возвращает `provider_not_configured`.

Токен хранится только на backend. Он не включается в APK, iOS-приложение, Git, screenshots или отчёт проверки. Указание источников и уведомление TMDB находятся в «Профиль → Об приложении».
