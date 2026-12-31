# appMercado: backend

Diez microservicios con Spring Boot 4.2 y Java 25. **Fases 1 y 2:** estructura, tablas, entorno local, registro, acceso en dos pasos, sesiones, contraseñas, invitaciones y usuarios. **Fase 3:** zonas, mercados, locales y trabajadores. **Fase 4:** productos, precios por calidad, historial e imágenes. **Fase 5:** pedidos. **Fase 6:** reparto y ubicación. **Fase 7:** puntos y premios. **Fase 8:** historial de cambios, fallos entre servicios y seguridad. Los demás servicios solo responden `/actuator/health`.

## En tu PC

Necesitas JDK 25 y Docker Desktop abierto.

```powershell
docker compose up -d
```

```powershell
docker compose --profile apps up -d --build
```

La primera orden levanta PostgreSQL, MongoDB, Redis, RabbitMQ, correo y S3 simulados. La segunda, además, los microservicios.

## Pruebas en la rama qa

Todo cambio se prueba primero en `qa` y, cuando funciona, pasa a `main` con un pull request. Render solo publica `main`.

```bash
git switch qa
docker compose -f compose.yml -f ComposeQa.yml --profile apps up -d --build
python tools/SeedQa.py
```

La web (también en su rama `qa`) se levanta con `API_URL=http://localhost:18080`. Los códigos de acceso llegan a `http://localhost:8025`.

| Usuario de prueba | Tipo |
|---|---|
| `admin@example.test` | Administrador |
| `local@example.test` | Trabajador del local |
| `repartidor@example.test` | Repartidor |
| `cliente@example.test` | Cliente |

La contraseña es la de mentira que trae `compose.yml`. Estos usuarios solo existen en tu PC.

## Acceso

Todo entra por ApiGateway (`http://localhost:8080`). Los correos de prueba se ven en `http://localhost:8025`.

| Ruta (`POST /api/v1/auth/...`) | Envía | Responde |
|---|---|---|
| `register` | `name`, `email`, `phone`, `password` | `202`; llega un correo de confirmación |
| `activate` | `token` del enlace | `204` |
| `login` | `email`, `password` | `challengeId`; llega un código |
| `login/verify` | `challengeId`, `code` | `token` de la sesión |
| `login/resend` | `challengeId` | `204` |
| `session/renew` | sesión | `token` nuevo (todos menos el repartidor) |
| `logout` | sesión | `204` |
| `password/recover` | `email` | `202`, exista o no la cuenta |
| `PUT password` | sesión, `currentPassword`, `newPassword` | `204` y cierra las sesiones |

`activate` sirve para los tres enlaces; en invitación y recuperación envía además `password`.

Usuarios, solo para el administrador (`/api/v1/users`):

| Ruta | Hace |
|---|---|
| `GET ?page=0` | Lista de 30 en 30 |
| `POST` | Invita con `name`, `email` y `role` (`ADMIN`, `WORKER` o `COURIER`) |
| `POST /{id}/invitation` | Reenvía la invitación |
| `PUT /{id}/role` | Cambia el rol |
| `PUT /{id}/unlock` | Quita el bloqueo por contraseñas fallidas |
| `DELETE /{id}` | Elimina la cuenta |

| Rol | Sesión | Renovaciones |
|---|---|---|
| Administrador y trabajador | 10 min 30 s | 2 |
| Cliente | 10 min 30 s | 2 |
| Repartidor (la web aplica los periodos) | 8 h | 0 |

En producción, `AuthService` necesita `JWT_PRIVATE_KEY` (solo en local se genera sola). Para crearla:

```powershell
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out clave.pem
```

Pega su contenido en Render y borra el archivo. `GATEWAY_SECRET` es el mismo en ApiGateway y AuthService, y `SERVICE_CLIENT_SECRET` en AuthService y NotificationService. En Render, `TRUSTED_PROXY=true`. La publicación paso a paso está en `Despliegue.md`.

ApiGateway admite 120 peticiones por minuto por visitante. El servidor de la web pide en nombre de muchos: demuestra quién es con `WEB_SECRET` y dice de qué visitante es cada petición.

## Zonas, mercados y locales

| Ruta (`/api/v1/...`) | Quién |
|---|---|
| `GET zones`, `markets?zoneId=`, `markets/{id}`, `stalls?marketId=`, `stalls/{id}` | Cualquiera |
| `POST`, `PUT`, `DELETE` de `zones`, `markets`, `stalls` | Administrador |
| `GET`, `POST stalls/{id}/members`, `DELETE stalls/{id}/members/{userId}` | Administrador |
| `GET stalls/mine` | Trabajador |
| `PUT stalls/{id}/open` | Administrador, o el trabajador de ese local |

Para editar un local se envía la `version` que se leyó; si alguien guardó antes, responde `409`.

## Productos, precios e imágenes

| Ruta (`/api/v1/...`) | Quién |
|---|---|
| `GET categories`, `products`, `stalls/{id}/products`, `markets/{id}/products` | Cualquiera |
| `POST`, `PUT`, `DELETE` de `categories` y `products` | Administrador |
| `POST`, `PUT`, `DELETE stalls/{id}/products` | Administrador, o el trabajador de ese local |
| `GET stalls/{id}/price-history` | Administrador, o el trabajador de ese local |
| `POST media/images` (campo `file`) | Administrador y trabajador |

El historial se escribe en MongoDB unos segundos después del cambio; si Mongo está caído, espera en PostgreSQL. Las imágenes que nada usa durante 24 horas se borran; antes se pregunta a catálogo y mercados, y si alguno no responde no se borra nada.

## Pedidos

| Ruta (`/api/v1/...`) | Quién | Hace |
|---|---|---|
| `POST orders` | Cliente | `requestId`, `marketId`, `address`, `items` (`stallProductId`, `quantity`, `expectedPrice`) y, si el cliente marca el punto en el mapa, `latitude` y `longitude` |
| `GET orders`, `orders/{id}` | Cliente (los suyos) y administrador | Consulta; el código de entrega solo lo ve el cliente |
| `POST orders/{id}/continue` | Cliente | Sigue sin la parte rechazada |
| `POST orders/{id}/cancel` | Cliente antes de que preparen o tras un rechazo; administrador con `reason` | Cancela |
| `GET stall-orders` | Trabajador | Las partes de su local |
| `POST stall-orders/{id}/accept`, `ready`, `reject` | Trabajador | Cambia su parte; `reject` pide `reason` |

`requestId` es un UUID que genera el navegador: repetirlo devuelve el mismo pedido. Si el precio cambió desde que se vio, responde `409` con el precio actual.

## Reparto

| Ruta (`/api/v1/deliveries/...`) | Quién | Hace |
|---|---|---|
| `GET`, `PUT availability` | Repartidor | `available` y `zoneId` |
| `GET available` | Repartidor disponible | Pedidos listos de su zona, sin dirección |
| `POST {id}/take`, `release` | Repartidor | Toma el pedido o lo suelta antes de recogerlo |
| `POST {id}/pickup`, `complete` | Repartidor | Recoge; entrega con el `code` del cliente |
| `GET current` | Repartidor | Dirección, total a cobrar y lo que paga en cada local |
| `POST {id}/location` | Repartidor del pedido | `latitude`, `longitude` |
| `GET {id}/location` | Cliente del pedido y administrador | Última posición, solo con el pedido en curso |

OrderService decide quién lleva cada pedido, así que dos repartidores no pueden quedarse con el mismo. Tras 5 códigos incorrectos se espera 15 minutos. La posición actual vive 10 minutos en Redis y el recorrido 30 días en MongoDB.

## Puntos y premios

| Ruta (`/api/v1/...`) | Quién | Hace |
|---|---|---|
| `GET stalls/{id}/reward-program` | Público | Cuántos pesos dan un punto y los premios |
| `PUT stalls/{id}/reward-program` | Administrador y trabajador del local | `pesosPerPoint`, `active` |
| `POST stalls/{id}/rewards`, `PUT stalls/{id}/rewards/{rewardId}` | Igual | `name`, `pointsCost`, `discount`, `active` |
| `GET rewards/balances` | Cliente | Sus puntos en cada local |

El premio se usa al pedir, con `rewardId` en `POST orders`: uno por pedido, y descuenta solo en su local. Los puntos se suman al entregarse, sobre lo pagado en cada local, sin envío y redondeando hacia abajo. Si el pedido se cancela o ese local rechaza su parte, regresan. El aviso viaja por RabbitMQ; si está caído, espera en PostgreSQL.

## Historial de cambios

`GET /api/v1/audit` (solo administrador), con `entity`, `action`, `from`, `to` y `page`. Registra cuentas, zonas, mercados, locales, catálogo, precios, premios y cancelaciones hechas por un administrador. No se puede modificar ni borrar. Al eliminar o cambiar de rol a un trabajador, se libera su local.

## Cuando un servicio falla

Las llamadas entre servicios tienen tiempo máximo y un circuit breaker: tras fallar la mitad de al menos 5 llamadas, se deja de llamar 10 segundos y se responde `503`. Los avisos esperan en PostgreSQL mientras RabbitMQ no responda.

## Revisiones en GitHub

Además de las pruebas (mínimo 80 % de cobertura en las reglas) y de analizar cada imagen, `Security.yml` busca secretos (Gitleaks), analiza el código (Semgrep), revisa dependencias (Trivy) y genera el inventario (SBOM) en cada pull request y cada lunes.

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

- Fijar por huella las imágenes base de Docker.
- Límite de pedidos en curso por cliente: hoy no hay, y con pago en efectivo se pueden hacer pedidos falsos.
- Si se da de baja a un repartidor con un pedido en curso, el administrador debe cancelarlo.
- Imagen de los premios.
- Reenviar los avisos que caigan en la cola `rewards.orders.dead`.
- Direcciones guardadas del cliente; hoy cada pedido lleva la dirección escrita.
- Proteger `main` en GitHub.
