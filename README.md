# appMercado: backend

Diez microservicios con Spring Boot 4.2 y Java 25. **Fase 1:** estructura, tablas, entorno local y revisiones. Todavía no hay funciones: cada servicio solo responde `/actuator/health` y niega todo lo demás.

## En tu PC

Necesitas JDK 25 y Docker Desktop abierto.

```powershell
docker compose up -d
```

```powershell
docker compose --profile apps up -d --build
```

La primera orden levanta PostgreSQL, MongoDB, Redis, RabbitMQ, correo y S3 simulados. La segunda, además, los microservicios.

## Bases de datos en Neon

1. Crea un proyecto en Neon con PostgreSQL 18, en la misma región que usarás en Render.
2. Abre `database/CreateDatabases.sql`, cambia las contraseñas en el editor de Neon (no en el archivo) y ejecútalo.
3. **Las tablas no se crean a mano.** Cada servicio las crea al arrancar con sus migraciones (`src/main/resources/db/migration`).

| Base | Usuario | Servicio | Tablas |
|---|---|---|---|
| `auth` | `auth_app` | AuthService | users, roles, user_roles, addresses, outbox_events |
| `market` | `market_app` | MarketService | zones, markets, stalls, stall_members, outbox_events |
| `catalog` | `catalog_app` | CatalogService | categories, products, stall_products, outbox_events |
| `orders` | `orders_app` | OrderService | orders, stall_orders, order_items, outbox_events |
| `reward` | `reward_app` | RewardService | reward_programs, rewards, reward_accounts, reward_movements, processed_events |
| `media` | `media_app` | MediaService | media_files, processed_events |
| `audit` | `audit_app` | AuditService | audit_entries, processed_events |

`DB_URL` de cada servicio tiene esta forma:

```text
jdbc:postgresql://<host-de-neon>/<base>?sslmode=require
```

## Lo que no va en Neon ni se incluye en Render

| Necesidad | Para qué | Opción |
|---|---|---|
| MongoDB | Historial de precios y reparto | MongoDB Atlas |
| RabbitMQ | Eventos | CloudAMQP |
| Redis | Sesiones y límites | Render Key Value |

## Render

`render.yaml` describe los diez servicios. Las claves se escriben en el panel de Render, nunca en el repositorio. El despliegue automático está apagado.

Antes de publicar hay que decidir el plan, porque el gratuito no cumple la especificación:

- Los servicios se duermen a los 15 minutos sin tráfico y tardan cerca de un minuto en despertar.
- Las 750 horas al mes se comparten entre todos: diez servicios no pueden estar siempre encendidos.
- No hay servicios privados gratuitos. Los diez quedarían con dirección pública, y la regla es que solo ApiGateway lo sea.
- El Key Value gratuito pierde los datos al reiniciarse, incluidas las sesiones cerradas.

## Credenciales de AWS

Van en el `.env` de `MediaService` (local) o en el panel de Render. No se escriben en el código ni se envían por chat. El usuario de AWS solo necesita `s3:PutObject` y `s3:DeleteObject` sobre `images/*`.

## Pendiente

- Fijar por huella las imágenes de Docker.
- Añadir a CI Gitleaks, Semgrep, Trivy, SBOM y cobertura.
- Proteger `main` en GitHub.
