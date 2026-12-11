# shortener

Сервис сокращения ссылок с лимитом переходов и сроком жизни. Пользователь определяется по UUID, который выдается при первом сокращении. Изменять и удалять ссылку может только ее владелец.

Работает в двух режимах:

- **консоль** (`shortener`), исходный вариант домашнего задания;
- **HTTP-сервер** (`shortener serve`): REST API, короткие ссылки открываются прямо в браузере. В этом режиме сервис собирается в Docker-образ и разворачивается на сервер через [CI/CD пайплайн](#cicd) с Ansible.

[![CI/CD](https://github.com/DverkaSK/mephi-java/actions/workflows/ci-cd.yml/badge.svg)](https://github.com/DverkaSK/mephi-java/actions/workflows/ci-cd.yml)

[Назад к общему README](../README.md)

- [Запуск](#запуск) · [HTTP API](#http-api) · [Docker](#docker) · [CI/CD](#cicd) · [Деплой через Ansible](#деплой-через-ansible) · [Тесты](#тесты)

## Запуск

Нужна JDK 21. Зависимость одна, Jackson, Gradle скачивает ее сам.

```bash
./gradlew :shortener:installDist
shortener/build/install/shortener/bin/shortener
```

На Windows: `gradlew.bat :shortener:installDist`, затем `shortener\build\install\shortener\bin\shortener.bat`.

HTTP-сервер на порту 8080:

```bash
shortener/build/install/shortener/bin/shortener serve
```

## Пример (консоль)

В консольном режиме короткую ссылку нужно вставлять в программу, тогда исходный адрес откроется в браузере. В браузере ссылки открываются в режиме HTTP-сервера, см. [HTTP API](#http-api).

```
Сервис коротких ссылок. Введите help, чтобы увидеть список команд, exit для выхода.
Срок жизни ссылки: 1 д, лимит переходов по умолчанию: 10 (максимум 100000).
> shorten https://minecraft-inside.ru/ 2
Создан новый пользователь. Ваш UUID: b4c498ae-2acf-47ca-8f00-68b9bf83bc12
Сохраните его: по нему можно вернуться к своим ссылкам командой login b4c498ae-2acf-47ca-8f00-68b9bf83bc12
Ссылка создана: clck.ru/xwjtgv
  Короткая ссылка: clck.ru/xwjtgv
  Исходный адрес:  https://minecraft-inside.ru/
  Переходы:        0 из 2
  Статус:          активна
  Действует до:    06.11.2026 15:39:24 (осталось 23 ч 59 мин)
> clck.ru/xwjtgv
Переход: clck.ru/xwjtgv -> https://minecraft-inside.ru/
Осталось переходов: 1 из 2
> clck.ru/xwjtgv
Переход: clck.ru/xwjtgv -> https://minecraft-inside.ru/
Это был последний разрешенный переход, теперь ссылка заблокирована
[уведомление] Лимит переходов по ссылке clck.ru/xwjtgv (https://minecraft-inside.ru/) исчерпан, ссылка заблокирована. Увеличьте лимит: limit xwjtgv <число> или создайте новую ссылку: shorten https://minecraft-inside.ru/
> clck.ru/xwjtgv
Ссылка clck.ru/xwjtgv недоступна: лимит переходов исчерпан. Увеличьте лимит: limit xwjtgv <число>. Создать новую ссылку: shorten <url>
> limit xwjtgv 5
Лимит переходов для clck.ru/xwjtgv изменен: 5 (использовано 2, осталось 3)
> list
Ваши ссылки (1):
  clck.ru/xwjtgv             2/5  активна          до 06.11.2026 15:39:24  https://minecraft-inside.ru/
> logout
Вы вышли. Вернуться к своим ссылкам: login <UUID>
> shorten https://habr.com/ru/
Создан новый пользователь. Ваш UUID: 869bdcc8-c2ef-44b2-8754-85f6339e3c02
Сохраните его: по нему можно вернуться к своим ссылкам командой login 869bdcc8-c2ef-44b2-8754-85f6339e3c02
Ссылка создана: clck.ru/kyDeWp
  Короткая ссылка: clck.ru/kyDeWp
  Исходный адрес:  https://habr.com/ru/
  Переходы:        0 из 10
  Статус:          активна
  Действует до:    06.11.2026 15:39:24 (осталось 1 д)
> delete xwjtgv
Ошибка: Ссылка с кодом xwjtgv принадлежит другому пользователю, управлять ею может только владелец
> shorten ftp://files.example.ru
Ошибка: Схема 'ftp' не поддерживается, используйте http или https
> exit
Ваш UUID для следующего входа: 869bdcc8-c2ef-44b2-8754-85f6339e3c02
До свидания!
```

## HTTP API

В режиме `serve` сервис слушает порт `http.port` (8080). Владелец ссылки передается в заголовке `X-User-Id`; при первом создании ссылки без заголовка сервис выдает новый UUID в одноименном заголовке ответа.

| Запрос | Что делает | Ответ |
|---|---|---|
| `GET /` | страница с формой сокращения и списком своих ссылок | 200 HTML |
| `GET /{code}` | переход по короткой ссылке | 302 на исходный адрес; 410 если лимит исчерпан или срок истек; 404 если ссылки нет |
| `POST /api/links` `{"url": "...", "clickLimit": 5}` | создать ссылку, `clickLimit` необязателен | 201 + ссылка, заголовок `X-User-Id` |
| `GET /api/links` | ссылки владельца | 200 |
| `GET /api/links/{code}` | одна ссылка владельца | 200; 403 для чужой |
| `PATCH /api/links/{code}` `{"url": "...", "clickLimit": 10}` | изменить адрес и/или лимит | 200; 403 для чужой |
| `DELETE /api/links/{code}` | удалить ссылку | 204; 403 для чужой |
| `GET /health` | проверка живости и версия сборки | `{"status":"UP","version":"1.0.0"}` |

Ошибки возвращаются как `{"status": 400, "error": "текст"}`: 400 неверные данные, 401 нет `X-User-Id`, 403 чужая ссылка, 415 не JSON.

```bash
curl -i -H 'Content-Type: application/json' -d '{"url":"https://habr.com/ru/","clickLimit":2}' http://localhost:8080/api/links
# HTTP/1.1 201 Created
# X-User-Id: 0b7e...                       <- UUID владельца
# {"code":"aB3xYz","shortUrl":"http://localhost:8080/aB3xYz","clickLimit":2,"clickCount":0,...}

curl -i http://localhost:8080/aB3xYz        # 302, Location: https://habr.com/ru/
curl -X PATCH -H 'X-User-Id: 0b7e...' -H 'Content-Type: application/json' \
     -d '{"clickLimit":10}' http://localhost:8080/api/links/aB3xYz
```

Каждый запрос пишется в stdout (`GET /aB3xYz -> 302`), уведомления о блокировке и истечении ссылок тоже, поэтому их видно в `docker logs`.

## Docker

Образ публикуется в GitHub Container Registry: `ghcr.io/dverkask/mephi-java/shortener`.

```bash
docker pull ghcr.io/dverkask/mephi-java/shortener:1.0.0
docker run -d --name shortener -p 8080:8080 -v shortener-data:/data ghcr.io/dverkask/mephi-java/shortener:1.0.0
curl http://localhost:8080/health          # {"status":"UP","version":"1.0.0"}
```

Сборка локально, из корня репозитория: `docker build -f shortener/Dockerfile -t shortener .`

[`Dockerfile`](Dockerfile) многоэтапный:

- этап `build` (`eclipse-temurin:21-jdk-noble`): Gradle Wrapper собирает дистрибутив `:shortener:installDist`. Сначала копируются только файлы сборки и lock-файлы, поэтому слой с зависимостями кешируется. Версия передается аргументом `APP_VERSION` и попадает в манифест jar, а оттуда в `/health`;
- финальный образ (`eclipse-temurin:21-jre-alpine`) содержит только JRE и `build/install/shortener`: jar приложения, jar Jackson и скрипт запуска. Исходники, Gradle и JDK в него не попадают. Пакеты Alpine обновляются при сборке (`apk upgrade`), чтобы в образ не попадали уже исправленные уязвимости базового образа.

Приложение работает от непривилегированного пользователя с UID 10001, слушает порт 8080 (`EXPOSE 8080`), хранит ссылки в `/data/links.json` (том `/data`). Команда запуска: `ENTRYPOINT ["/app/bin/shortener"]`, `CMD ["serve"]`. `HEALTHCHECK` опрашивает `/health`. По `docker stop` (SIGTERM) сервер завершается корректно.

| Тег | Когда появляется |
|---|---|
| `1.0.0`, `1.0`, `latest` | push git-тега `v1.0.0` (релиз) |
| `sha-<коммит>` | любой push в `main` и любой релиз, точная привязка к коммиту |

`latest` только дополнительный тег релиза. Деплой всегда идет по неизменяемому тегу (`1.0.0` или `sha-<коммит>`), а `/health` возвращает ту же строку, поэтому по ответу сервиса видно, какая версия развернута.

## CI/CD

Пайплайн [`.github/workflows/ci-cd.yml`](../.github/workflows/ci-cd.yml) описан в разделе [CI/CD общего README](../README.md#cicd).

## Деплой через Ansible

Playbook [`ansible/deploy.yml`](ansible/deploy.yml) разворачивает опубликованный образ на Linux-сервере с Docker Engine. Его запускает джоба `deploy` пайплайна, но можно и вручную:

```bash
cd shortener/ansible
cp inventory.example.ini inventory.ini        # указать адрес сервера и пользователя
ansible-galaxy collection install -r requirements.yml
REGISTRY_USERNAME=<github-логин> REGISTRY_PASSWORD=<токен с read:packages> \
  ansible-playbook deploy.yml -e image_tag=1.0.0
```

Что делает playbook:

1. проверяет, что передан неизменяемый тег (`latest` запрещен);
2. ставит `python3-requests` (нужен модулям `community.docker`) и проверяет, что Docker Engine работает;
3. открывает порт 8080 в ufw, создает том `shortener-data`;
4. если образа с этим тегом на сервере еще нет: логинится в GHCR, скачивает образ и сразу выходит из реестра (учетные данные на сервере не остаются);
5. запускает контейнер `shortener` с `restart: unless-stopped`, портом 8080, томом и ротацией логов;
6. ждет, пока `/health` ответит версией, равной `image_tag`;
7. удаляет неиспользуемые старые образы сервиса (фильтр по метке, чужие образы не трогает).

**Идемпотентность.** Все шаги декларативные (`docker_volume`, `docker_container`, `ufw`, `apt`) или только читают состояние (`changed_when: false`). Повторный запуск с тем же `image_tag` ничего не меняет: `changed=0`. Пайплайн проверяет это сам: запускает playbook второй раз и падает, если в `PLAY RECAP` не `changed=0`. Когда приходит новая версия, меняется только контейнер, и он пересоздается (во время замены сервис кратко недоступен, это допустимо).

**Секреты.** Адрес, пользователь, порт SSH, приватный ключ и `known_hosts` сервера хранятся в секретах окружения `production` в GitHub. Inventory собирается из них во время выполнения, в репозитории лежит только шаблон [`inventory.example.ini`](ansible/inventory.example.ini). Для GHCR используется временный `GITHUB_TOKEN` джобы. Проверка ключа хоста не отключается.

## Команды консоли

```
help [команда]              список команд или справка по команде
shorten <url> [лимит]       сократить ссылку
open <ссылка>               перейти по ссылке (или просто вставить ссылку)
list                        мои ссылки
info <ссылка>               информация о ссылке
limit <ссылка> <лимит>      изменить лимит переходов
edit <ссылка> <новый url>   изменить адрес
delete <ссылка>             удалить ссылку
whoami                      показать UUID
login <UUID>                войти по UUID
logout                      выйти
exit                        выйти из программы
```

## Настройки

`src/main/resources/application.properties`:

```properties
link.domain=clck.ru
link.code-length=6
link.ttl=24h
link.click-limit.default=10
link.click-limit.max=100000
link.url.max-length=2048
cleanup.interval=30s
storage.file=~/.shortener/links.json
http.port=8080
```

Любой параметр можно переопределить системным свойством, например `-Dhttp.port=9090`. В Docker-образе свойства задаются переменной `SHORTENER_OPTS`.

## Устройство

- `domain`: модель ссылки, уведомления, исключения
- `service`: логика (`LinkService`), проверка URL, генерация кодов, фоновая очистка; интерфейсы хранилища и уведомлений в `service.port`
- `infra`: хранение в памяти и в JSON, уведомления, открытие браузера
- `config`: чтение настроек
- `cli`: консоль, каждая команда в отдельном классе
- `http`: HTTP-сервер на встроенном в JDK `com.sun.net.httpserver` (без фреймворков, на виртуальных потоках): REST API, редиректы, `/health`, журнал запросов

Код ссылки состоит из 6 случайных символов `[0-9A-Za-z]` (`SecureRandom`). Если код уже занят, генерируется новый. Каждое сокращение получает свой код, поэтому у разных пользователей ссылки на один адрес различаются.

Просроченные ссылки удаляет фоновая задача раз в `cleanup.interval`. Кроме того, срок проверяется при каждом обращении к ссылке.

## Тесты

```bash
./gradlew :shortener:test               # unit-тесты
./gradlew :shortener:integrationTest    # интеграционные тесты HTTP API
./gradlew :shortener:build              # всё вместе + Checkstyle + отчет покрытия JaCoCo
./gradlew :shortener:e2eTest -Pe2e.baseUrl=http://localhost:8080   # E2E против запущенного сервиса
```

Тесты разделены на три набора исходников:

- `src/test`, **unit-тесты**. `LinkServiceTest` проверяет основную логику: уникальность ссылок, блокировку по лимиту, удаление по сроку, права владельца. `ShortenerScenarioTest` проходит те же сценарии через консоль. Остальные тесты покрывают валидацию URL, настройки, хранилище, фоновую очистку и соответствие ошибок HTTP-статусам;
- `src/integrationTest`, **интеграционные тесты**. Поднимают настоящий HTTP-сервер на случайном порту с файловым хранилищем во временной папке: ссылка сохраняется в JSON и переживает перезапуск сервера, исчерпанные и просроченные ссылки отвечают 410, чужой пользователь получает 403, неверные запросы получают 400/401/405/415;
- `src/e2eTest`, **E2E-сценарии**. Работают по принципу черного ящика, код приложения не видят и ходят по HTTP в запущенный сервис. В CI это Docker-образ, который затем публикуется. Основной сценарий: создать ссылку с лимитом 2, дважды перейти (302 на исходный адрес), третий переход блокируется (410), владелец видит ссылку в списке, поднимает лимит, ссылка снова работает, владелец удаляет ее (404). Еще проверяются версия в `/health`, защита от чужого пользователя, отказ на некорректный адрес и главная страница.
