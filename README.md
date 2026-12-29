# Binance Price Tracker

Сервис по расписанию получает среднюю цену торговой пары с Binance (`GET /api/v3/avgPrice`), сохраняет её в PostgreSQL и предоставляет REST API для получения актуальной цены, истории, среднего значения и тренда за период.

## Стек

- Java 25 (совместимо с 17+)
- Spring Boot 3.5.16 (Web, Data JPA, Validation)
- PostgreSQL + Liquibase
- Gradle
- JUnit 5, Mockito, Testcontainers
- Docker / Docker Compose

## Быстрый старт

### Запуск через Docker Compose

Убедитесь, что Docker запущен, и выполните в корне проекта:

```bash
docker compose up --build
```

Для запуска в фоне:

```bash
docker compose up --build -d
```

Остановка:

```bash
docker compose down
```

По умолчанию приложение будет доступно на `http://localhost:8080` (порт настраивается через `APP_PORT`).

### Локальный запуск через Gradle

1. Поднимите PostgreSQL (можно использовать БД из `compose.yaml`):
   ```bash
   docker compose up -d binance-db
   ```
2. Задайте переменные окружения подключения к БД (или используйте значения по умолчанию из `application.yaml`) и запустите приложение:
   ```bash
   ./gradlew bootRun
   ```
   На Windows:
   ```powershell
   .\gradlew.bat bootRun
   ```

### Запуск тестов

```bash
./gradlew test
```

На Windows:

```powershell
.\gradlew.bat test
```

> Для интеграционных тестов (`PriceIntegrationTest`) требуется запущенный Docker (используется Testcontainers с `postgres:16-alpine`).

Запуск только unit-тестов без Docker:

```bash
./gradlew test --tests "com.binancetracker.unit.*"
```

## Переменные окружения

### Настройки приложения (`application.yaml`)

| Переменная | По умолчанию | Описание |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/postgres` | JDBC URL для подключения к PostgreSQL (при локальном запуске) |
| `DB_USERNAME` | `postgres` | Пользователь БД |
| `DB_PASSWORD` | `postgres` | Пароль БД |
| `BINANCE_BASE_URL` | `https://api.binance.com` | Базовый URL Binance API |
| `BINANCE_SYMBOL` | `BNBUSDT` | Торговая пара по умолчанию |
| `BINANCE_POLL_INTERVAL` | `PT30S` | Интервал опроса Binance в формате ISO-8601 (например `PT30S`, `PT1M`) |
| `BINANCE_CONNECT_TIMEOUT` | `PT5S` | Таймаут подключения к Binance API |
| `BINANCE_READ_TIMEOUT` | `PT10S` | Таймаут чтения ответа от Binance API |
| `BINANCE_SCHEDULER_ENABLED` | `true` | Включение/отключение планировщика опроса |
| `TREND_THRESHOLD` | `0.001` | Порог относительного изменения цены для расчёта тренда (`0.001` = 0.1%) |

### Дополнительные переменные для Docker Compose (`compose.yaml`)

| Переменная | По умолчанию | Описание |
|---|---|---|
| `DB_NAME` | `binance_tracker` | Имя базы данных PostgreSQL в контейнере |
| `BINANCE_DB_PORT` | `5434` | Внешний порт PostgreSQL на хосте |
| `BINANCE_DB_URL` | `jdbc:postgresql://binance-db:5432/binance_tracker` | JDBC URL внутри Docker-сети |
| `APP_PORT` | `8080` | Внешний порт приложения на хосте |

## REST API

Параметр `symbol` во всех эндпоинтах опциональный — если не передан, используется `BINANCE_SYMBOL` (`BNBUSDT`).  
Параметры `from` и `to` передаются в формате ISO-8601 UTC (например, `2026-09-01T00:00:00Z`).

### 1. Последняя сохранённая цена

```bash
curl "http://localhost:8080/api/v1/prices/latest"
# или с указанием пары:
curl "http://localhost:8080/api/v1/prices/latest?symbol=BNBUSDT"
```

Пример ответа (`200 OK`):

```json
{
  "symbol": "BNBUSDT",
  "price": 625.12346,
  "fetchedAt": "2026-09-15T12:30:00Z"
}
```

### 2. Средняя цена за период

```bash
curl "http://localhost:8080/api/v1/prices/average?from=2026-09-01T00:00:00Z&to=2026-09-30T23:59:59Z"
```

Пример ответа (`200 OK`):

```json
{
  "averagePrice": 610.00000
}
```

### 3. История цен за период с пагинацией

Параметры: `page` (по умолчанию `0`, `>= 0`), `size` (по умолчанию `20`, от `1` до `100`).

```bash
curl "http://localhost:8080/api/v1/prices?from=2026-09-01T00:00:00Z&to=2026-09-30T23:59:59Z&page=0&size=20"
```

Пример ответа (`200 OK`):

```json
{
  "items": [
    {
      "symbol": "BNBUSDT",
      "price": 625.12346,
      "fetchedAt": "2026-09-15T12:30:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 135,
  "hasNext": true
}
```

### 4. Тренд цены за период

Сравнивает первую и последнюю сохранённую цену в интервале `[from, to]` относительно `TREND_THRESHOLD`:
- `UPWARD` — рост выше порога;
- `DOWNWARD` — падение ниже отрицательного порога;
- `FLAT` — изменение в пределах порога.

```bash
curl "http://localhost:8080/api/v1/prices/trend?from=2026-09-01T00:00:00Z&to=2026-09-30T23:59:59Z"
```

Пример ответа (`200 OK`):

```json
{
  "symbol": "BNBUSDT",
  "start_date": "2026-09-01",
  "end_date": "2026-09-30",
  "trend": "UPWARD"
}
```

### Формат ошибок

При невалидных параметрах (`400 Bad Request`), отсутствии данных (`404 Not Found`) или внутренней ошибке (`500 Internal Server Error`) возвращается:

```json
{
  "status": 404,
  "message": "No price records found for symbol: BNBUSDT",
  "time": "2026-09-15T12:30:00Z"
}
```
