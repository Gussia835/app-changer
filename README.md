App-Changer Service
App-Changer — это высокопроизводительный микросервис обработки финансовых транзакций, написанный на Quarkus (Java 21). Сервис предназначен для приема событий из Kafka/REST, маршрутизации их в целевые базы данных через динамический диспетчер (app-dispatcher) и формирования ответов.
Собран как GraalVM Native Image для обеспечения минимального времени запуска и низкого потребления памяти.
## Архитектура и потоки данных
Сервис работает по асинхронной модели с тремя независимыми контурами обработки:
1. Ingestion Stream (Прием данных)
   Динамически управляемый поток чтения входящих сообщений.

   Источник: Kafka топики или REST-эндпоинты (настраивается через APP_CHANGER_CONFIG).
   Логика:
   Получение сообщения и десериализация JSON.
   Фиксация события в таблице ACC_APP_CHANGER.APP_CHANGER_TRANS со статусом NEW.
   Подтверждение получения (commit offset) в Kafka.
   Особенность: Количество потоков чтения масштабируется автоматически на основе конфигурации в БД.

2. Processing Stream (Обработка бизнес-логики)
   Фоновый планировщик (@Scheduled), обрабатывающий накопленные транзакции.

   Алгоритм:
   Выборка записей со статусом NEW из APP_CHANGER_TRANS.
   Смена статуса на PROCESSING.
   Парсинг JSON и отправка списка счетов в App-Dispatcher.
   Получение JDBC-URL для каждого счета из ответа Dispatcher'а.
   Динамическое подключение к целевой БД (Oracle/Postgres) и вызов хранимой процедуры sp_process_balance.
   Сбор результатов и запись ответа в колонку resp_data таблицы транзакций. Статус меняется на DONE или ERROR.

3. Egress Stream (Отправка результатов)
   Поток выгрузки обработанных данных во внешние системы.

   Логика:
   Выборка записей со статусом DONE и активным флагом отправки (STATUS_OUT=1).
   Асинхронная отправка в целевой Kafka-топик или REST-сервис.
   Фиксация факта отправки (статус SENT) и логирование исходящего сообщения в APP_CHANGER_IO_MSGS.

## Форматы сообщений

### Входящее сообщение (Inbound)
```json
{
  "actualTimestamp": "1701500000000",
  "systemId": "GRU",
  "requestId": "req-9f8e7d6c-5b4a",
  "eventType": "BALANCE", 
  "entityType": "ACCOUNT",
  "events": [
    {
      "id": "12345",
      "systemAccount": "4276000000000001",
      "currency": "RUB",
      "XALFA": "1500.00",
      "operation": "CR"
    }
  ]
}
```

### Исходящее сообщение (Outbound)

Успешная обработка:
```json
{
"actualTimestamp": "1701500005000",
"systemId": "SMART",
"requestId": "req-9f8e7d6c-5b4a",
"status": "SUCCESS",
"events": [
{
"entityValue": "4276000000000001",
"entityId": "12345",
"data": {
"oldTbal": "1500.00",
"newTbal": "2000.00",
"operation": "CR"
},
"status": "SUCCESS"
}
]
}
```

Ошибка обработки:
```json
{
  "actualTimestamp": "1701500005000",
  "systemId": "SMART",
  "requestId": "req-9f8e7d6c-5b4a",
  "status": "ERROR",
  "error": {
    "code": "DB_CONN_FAIL",
    "message": "Failed to connect to target datasource"
  }
}
```

## Конфигурация и запуск

## Технологический стек

| Компонент | Технология | Назначение |
| :--- | :--- | :--- |
| Runtime | Quarkus 3.x + Java 21 | Основной фреймворк и язык |
| Native Build | GraalVM Mandrel / UBI9 | Компиляция в нативный бинарник |
| Database | PostgreSQL 15 + Hibernate Panache | Хранение транзакций и конфигурации |
| Messaging | Apache Kafka 3.7 | Прием и отправка событий |
| Security | Jasypt (`PBEWithHMACSHA512AndAES_256`) | Шифрование паролей в конфиге |
| Build Tool | Gradle 8.5 | Сборка, тесты, управление зависимостями |
| Observability | Micrometer + Prometheus | Метрики производительности |
| Testing | JUnit 5 + Testcontainers + Awaitility | Unit и интеграционные тесты |
| Containerization | Docker Compose v2 | Оркестрация локального окружения |


### Основные переменные окружения

| Переменная | Описание | Пример |
| :--- | :--- | :--- |
| `QUARKUS_DATASOURCE_JDBC_URL` | URL к Postgres для хранения транзакций | `jdbc:postgresql://pom_db:5432/pom_db` |
| `APP_KAFKA_BOOTSTRAP_SERVERS` | Адрес Kafka брокера | `kafka:9092` |
| `DISPATCHER_URL` | URL сервиса app-dispatcher | `http://app-dispatcher:8080` |
| `JASYPT_ENCRYPTOR_PASSWORD` | Мастер-ключ для расшифровки секретов | `my-secret-key` |
| `APP_BATCH_SIZE` | Размер пакета для обработки | `50` |
| `APP_PROCESS_INTERVAL` | Интервал опроса новых транзакций | `3s` |


## Сборка Native Image
Для сборки используется Mandrel/GraalVM. Убедитесь, что включены криптографические сервисы для корректной работы Jasypt:
```bash
./gradlew build -Dquarkus.package.type=native \
-Dquarkus.native.additional-build-args='--enable-all-security-services,-H:+AddAllCharsets'
```

## Сборка через docker
Требуется env файл формата
```
POSTGRES_PASSWORD=postgres
ORACLE_SYS_PASSWORD=gru_password_sys
GRU_APP_PASSWORD=gru_password
DISPATCHER_LOGIN=changer_user
JASYPT_ENCRYPTOR_PASSWORD=password
DISPATCHER_URL=http://app-dispatcher:8080
```

```bash
docker compose up -d app-changer app-dispatcher postgres kafka
```

### Пересборка Native Image
```bash
docker compose build app-changer
```

## Тестирование
Проект разделен на два уровня тестов:

Unit Tests: Быстрая проверка бизнес-логики, маппинга DTO и валидации без поднятия БД. Используются моки (@InjectMock).
```bash
./gradlew test
```

Integration Tests: Полноценная проверка с Dev Services (Postgres + in-memory Kafka). Проверяют сохранение транзакций, работу процедур и端到端 пайплайн.
```bash
./gradlew integrationTest
```