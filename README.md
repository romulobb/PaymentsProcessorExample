# Payments Processor

Procesador de pagos orientado a eventos, armado como proyecto de portafolio para mostrar las piezas de un backend real de pagos: API REST idempotente, PostgreSQL, Kafka con el patrón *transactional outbox*, reintentos y Dead Letter Topics, tests unitarios y de integración con Testcontainers, y trazabilidad distribuida con OpenTelemetry que cruza Kafka.

**Stack:** Java 21 · Spring Boot 4.2 · Spring Data JPA (Hibernate) · Flyway · PostgreSQL 16 · Apache Kafka 4 (KRaft) · Micrometer Tracing + OpenTelemetry · Jaeger · springdoc-openapi · JUnit 5 · Mockito · AssertJ · Testcontainers · Docker Compose · GitHub Actions

---

## Arquitectura

```mermaid
flowchart LR
    client([Cliente])

    subgraph api[payments-api :8080]
        ctrl[REST API<br/>/api/v1/payments]
        svc[PaymentService]
        relay[Outbox relay<br/>cada 500 ms]
        listener[FraudDecisionListener]
    end

    subgraph db[PostgreSQL]
        payments[(payments)]
        outbox[(outbox_events)]
    end

    subgraph kafka[Kafka]
        created{{payments.created}}
        decisions{{payments.fraud-decisions}}
        dlt{{"DLT (*-dlt)"}}
    end

    subgraph fraud[fraud-service :8081]
        fl[PaymentCreatedListener]
        engine[FraudEngine<br/>reglas]
    end

    jaeger[(Jaeger<br/>:16686)]

    client -->|POST + Idempotency-Key| ctrl --> svc
    svc -->|misma transacción| payments
    svc -->|misma transacción| outbox
    relay -->|SELECT ... FOR UPDATE SKIP LOCKED| outbox
    relay -->|PaymentCreated| created
    created --> fl --> engine
    fl -->|PaymentApproved / PaymentRejected| decisions
    decisions --> listener -->|actualiza estado| payments
    fl -. falla definitiva .-> dlt
    listener -. falla definitiva .-> dlt
    api -. OTLP .-> jaeger
    fraud -. OTLP .-> jaeger
```

### Flujo de un pago

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant A as payments-api
    participant P as PostgreSQL
    participant K as Kafka
    participant F as fraud-service

    C->>A: POST /api/v1/payments (Idempotency-Key)
    A->>P: INSERT payment (PENDING) + INSERT outbox_event (una transacción)
    A-->>C: 201 Created
    loop cada 500 ms
        A->>P: toma eventos pendientes (SKIP LOCKED)
        A->>K: PaymentCreated (key = paymentId, header traceparent)
        A->>P: marca el evento como publicado
    end
    K->>F: PaymentCreated
    F->>F: evalúa reglas antifraude
    F->>K: PaymentApproved / PaymentRejected
    K->>A: decisión
    A->>P: UPDATE payment (APPROVED / REJECTED)
    C->>A: GET /api/v1/payments/{id}
    A-->>C: estado final
```

### Módulos

| Módulo | Qué hace |
|---|---|
| `payment-events` | Contrato compartido: nombres de topics, headers y los eventos (`PaymentCreatedEvent`, `FraudDecisionEvent`) como records de Java. |
| `payments-api` | API REST, persistencia en PostgreSQL, outbox y consumo de las decisiones antifraude. |
| `fraud-service` | Consume `PaymentCreated`, aplica reglas configurables y publica la decisión. No tiene base de datos. |

---

## Cómo correrlo

Requisitos: Docker (con Docker Compose) y, para desarrollar, Java 21. Maven no hace falta: el repo trae el wrapper `./mvnw`.

### Todo con Docker Compose

```bash
docker compose up --build
```

Levanta PostgreSQL, Kafka, Jaeger y los dos servicios. La primera vez tarda un poco porque compila dentro de la imagen.

| Servicio | URL |
|---|---|
| payments-api | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI (JSON) | http://localhost:8080/v3/api-docs |
| fraud-service (health) | http://localhost:8081/actuator/health |
| Jaeger UI | http://localhost:16686 |

### Desde el IDE

```bash
docker compose up -d postgres kafka jaeger
./mvnw -pl payments-api -am spring-boot:run
./mvnw -pl fraud-service -am spring-boot:run
```

Los valores por defecto de `application.yml` apuntan a `localhost` (Kafka en el puerto 29092), así que no hace falta configurar nada más.

---

## Probarlo con curl

**Crear un pago** (se aprueba):

```bash
curl -i -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 7f6c2a10-1b8e-4f0e-9d55-3c1a2b9e8f01" \
  -d '{"amount": 1500.00, "currency": "ARS", "payerId": "customer-42", "merchantId": "merchant-7", "description": "Pedido #1234"}'
```

```http
HTTP/1.1 201
Location: http://localhost:8080/api/v1/payments/e879541d-ee6c-4d85-964e-7998e1515206

{"id":"e879541d-ee6c-4d85-964e-7998e1515206","status":"PENDING","amount":1500.00,"currency":"ARS", ...}
```

**Reintentar con la misma key** devuelve el mismo pago, con `200` y el header `Idempotent-Replayed: true`. Si se reutiliza la key con otro cuerpo, responde `422`.

**Consultar el estado** (un segundo después ya está decidido):

```bash
curl http://localhost:8080/api/v1/payments/e879541d-ee6c-4d85-964e-7998e1515206
```

```json
{"id":"e879541d-ee6c-4d85-964e-7998e1515206","status":"APPROVED", ...}
```

**Pagos que se rechazan**, según las reglas de `fraud-service/src/main/resources/application.yml`:

```bash
# Monto mayor al límite (10.000) -> REJECTED, AMOUNT_LIMIT_EXCEEDED
curl -X POST http://localhost:8080/api/v1/payments -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"amount": 25000, "currency": "USD", "payerId": "customer-42", "merchantId": "merchant-7"}'

# Pagador bloqueado -> REJECTED, PAYER_BLOCKED
curl -X POST http://localhost:8080/api/v1/payments -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"amount": 200, "currency": "USD", "payerId": "payer-blocked", "merchantId": "merchant-7"}'
```

**Request inválida**: todos los errores siguen RFC 9457 (`application/problem+json`):

```json
{
  "status": 400,
  "title": "Request inválida",
  "errors": [
    {"field": "currency", "message": "debe ser un código ISO 4217 de 3 letras mayúsculas"},
    {"field": "amount", "message": "must be greater than or equal to 0.01"}
  ]
}
```

---

## Trazabilidad

Cada servicio exporta sus spans por OTLP a Jaeger. El contexto de traza (W3C `traceparent`) viaja en los headers de Kafka, así que **un pago es una sola traza de punta a punta**, aunque pase por el outbox y por dos servicios:

```text
payments-api  | http post /api/v1/payments
payments-api  | outbox publish payments.created
payments-api  | payments.created send
fraud-service | payments.created process
fraud-service | fraud-evaluate
fraud-service | payments.fraud-decisions send
payments-api  | payments.fraud-decisions process
```

Para verla: abrí Jaeger en http://localhost:16686, elegí el servicio `payments-api` y buscá las trazas `http post /api/v1/payments`.

El `traceId` y el `spanId` también aparecen en cada línea de log, así que se puede ir de un log a su traza y al revés.

---

## Decisiones de diseño

### Idempotencia

Los clientes de pagos reintentan (timeouts, cortes de red), y un reintento nunca debe cobrar dos veces. Por eso `POST /payments` exige el header `Idempotency-Key`:

- La key se guarda con una **restricción `UNIQUE`** en la tabla `payments`. Es la base, y no el código, la que garantiza que no haya duplicados aun con requests concurrentes.
- Junto a la key se guarda un **hash SHA-256 del cuerpo**. Un reintento con el mismo cuerpo devuelve el pago original (`200` + `Idempotent-Replayed: true`); la misma key con otro cuerpo es un error del cliente (`422`).
- Si dos requests con la misma key llegan a la vez, una inserta y la otra choca con la restricción única; esa segunda lee el pago ganador y lo devuelve. Hay un test de integración que lanza 10 requests concurrentes y verifica que se crea un solo pago.

### Transactional outbox

Guardar en la base y publicar en Kafka son dos sistemas distintos: si se hace en dos pasos, una caída en el medio deja un pago sin evento o un evento sin pago. Con el outbox:

1. El pago y el evento `PaymentCreated` se insertan **en la misma transacción** (`payments` + `outbox_events`).
2. Un relay lee los eventos pendientes con `SELECT ... FOR UPDATE SKIP LOCKED`, los publica y los marca como publicados. `SKIP LOCKED` permite correr varias instancias del servicio sin que dos publiquen el mismo evento.
3. Los eventos que fallan guardan el error y el número de intentos; después de `max-attempts` quedan en la tabla para revisión manual.

La entrega es *at least once*: si el servicio se cae entre publicar y marcar, el evento se publica de nuevo. Por eso los consumidores son idempotentes.

El relay guarda el `traceparent` de la request original en el outbox, así la publicación (que ocurre después, en otro hilo) continúa la misma traza.

*Alternativa en producción:* reemplazar el polling por CDC con Debezium leyendo el WAL de PostgreSQL.

### Consumidores idempotentes y orden

- Todos los mensajes usan el `paymentId` como key, así los eventos de un mismo pago caen en la misma partición y se procesan en orden.
- Un pago sólo puede pasar de `PENDING` a `APPROVED` o `REJECTED`. Una decisión duplicada no cambia nada, y el campo `@Version` (bloqueo optimista) evita que dos actualizaciones concurrentes se pisen.
- `fraud-service` publica la decisión de forma síncrona antes de confirmar el offset: si Kafka no la acepta, el mensaje se reprocesa.

### Reintentos y Dead Letter Topics

Ambos servicios usan `DefaultErrorHandler` de Spring Kafka:

- Errores transitorios (por ejemplo la base caída): **reintentos con backoff exponencial** (500 ms, 1 s, 2 s... hasta 10 s).
- Si se agotan, o el error no tiene sentido reintentarlo (JSON mal formado, pago inexistente), el mensaje va a una **Dead Letter Topic** con el sufijo `-dlt` (`payments.created-dlt`, `payments.fraud-decisions-dlt`) en la misma partición, para analizarlo o reprocesarlo sin frenar el resto.

### Otros detalles

- **Validación** con Bean Validation en el body y en el header, y **errores** uniformes con Problem Details (RFC 9457).
- **Esquema versionado** con Flyway; Hibernate sólo valida (`ddl-auto: validate`).
- **Montos** con `BigDecimal` y `NUMERIC(17,2)`, nunca `double`.
- **Productores idempotentes** de Kafka (`enable.idempotence=true`, `acks=all`).
- **Virtual threads** (Java 21) habilitados en ambos servicios.
- **Reglas antifraude** como beans independientes (`FraudRule`) que se evalúan en orden: agregar una regla es agregar una clase.

---

## Tests

```bash
./mvnw test     # sólo unitarios
./mvnw verify   # unitarios + integración (necesita Docker)
```

| Tipo | Herramientas | Qué cubren |
|---|---|---|
| Unitarios (`*Test`) | JUnit 5, Mockito, AssertJ | Transiciones de estado del pago, hash de idempotencia, `PaymentService` (alta, reintento, conflicto, carrera), relay del outbox, controller con `@WebMvcTest` (201, 200, 400, 404, 422), reglas antifraude y listener. |
| Integración (`*IT`) | Testcontainers (PostgreSQL y Kafka reales), Awaitility | Flujo completo HTTP → base → outbox → Kafka con `traceparent` → decisión → estado; idempotencia de punta a punta; 10 requests concurrentes con la misma key; decisiones de fraud-service contra Kafka real; mensajes mal formados a la DLT. |

Los tests de integración corren con `maven-failsafe-plugin` en la fase `verify`.

## CI

`.github/workflows/ci.yml` corre en cada push a `main` y en cada pull request:

1. `./mvnw -B verify` (unitarios e integración; los runners de GitHub ya tienen Docker para Testcontainers). Si algo falla, sube los reportes de tests como artefacto.
2. `docker compose build` para asegurar que las imágenes compilan.

---

## Estructura

```text
payments-processor/
├── payment-events/          # contrato de eventos compartido
├── payments-api/
│   └── src/main/java/com/payments/api/
│       ├── web/             # controller, DTOs, manejo de errores
│       ├── payment/         # dominio, servicio, repositorio
│       ├── outbox/          # outbox transaccional y relay
│       ├── messaging/       # consumidor de decisiones
│       └── config/          # Kafka, OpenAPI, observabilidad
├── fraud-service/
│   └── src/main/java/com/payments/fraud/
│       ├── rules/           # motor y reglas antifraude
│       ├── messaging/       # consumidor de PaymentCreated
│       └── config/
├── docker-compose.yml
├── Dockerfile               # multi-stage, compartido por ambos servicios
└── .github/workflows/ci.yml
```

## Próximos pasos posibles

- Reemplazar el polling del outbox por CDC con Debezium.
- Limpieza periódica de eventos ya publicados del outbox.
- Esquemas de eventos con Avro o Protobuf y Schema Registry.
- Métricas de negocio (pagos por estado, latencia de decisión) en Prometheus y Grafana.
- Autenticación con OAuth2 / JWT.
- Tests de contrato entre servicios.
