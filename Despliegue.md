# Publicar en el ambiente de pruebas

Este ambiente usa datos ficticios. Producción se publica aparte y solo cuando se autorice.

**Ninguna clave va en el repositorio ni se envía por chat.** Se escriben en el panel de cada servicio.

## Antes de empezar

- Los pull requests de los dos repositorios abiertos, con las revisiones en verde, y fusionados en `main`.
- Cuentas en Neon, MongoDB Atlas, CloudAMQP, Render, AWS y Google Cloud.
- Todo en la misma región, o en las más cercanas entre sí.

En el plan gratuito de Render los servicios se duermen y tardan cerca de un minuto en despertar. Las llamadas entre servicios esperan pocos segundos, así que **tras un rato sin uso la app responderá errores hasta que todos despierten**. Además, los diez quedan con dirección pública. Sirve para probar, no para producción.

## 1. Bases de datos (Neon)

1. Crea un proyecto con PostgreSQL 18.
2. Ejecuta `database/CreateDatabases.sql` en su editor, cambiando ahí cada `CAMBIAR_...` por una contraseña distinta.
3. Anota el host **sin** `-pooler`.

Cada servicio usa `jdbc:postgresql://<host>/<base>?sslmode=require`. Las tablas se crean solas al arrancar.

## 2. MongoDB Atlas

1. Crea un clúster y un usuario con `readWrite` sobre las bases `catalog` y `delivery`.
2. En *Network Access* agrega las direcciones de salida de tus servicios de Render (panel del servicio, *Connect*, *Outbound*).
3. Cadenas: `mongodb+srv://<usuario>:<clave>@<cluster>/catalog` y la misma terminada en `/delivery`.

## 3. CloudAMQP y Redis

- CloudAMQP: crea una instancia y copia su URL `amqps://...`.
- Render: crea un *Key Value* con política `noeviction` y copia su URL **interna**.

## 4. Imágenes (AWS S3)

1. Crea un bucket.
2. Para que las fotos se vean, permite políticas públicas en ese bucket y agrega solo esta (cambia `<bucket>`):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Principal": "*",
      "Action": "s3:GetObject",
      "Resource": "arn:aws:s3:::<bucket>/images/*"
    }
  ]
}
```

3. Crea un usuario de IAM que solo tenga `s3:PutObject` y `s3:DeleteObject` sobre `arn:aws:s3:::<bucket>/images/*`, y genera su clave de acceso.

La dirección de las imágenes es `https://<bucket>.s3.<region>.amazonaws.com`.

### Pruebas de aceptación del aviso de privacidad

AuthService guarda un archivo por aceptación en el mismo bucket, carpeta `consents/`. **Esa carpeta no debe ser
pública**: la política del paso 2 solo abre `images/*`, no la amplíes.

1. Crea otro usuario de IAM que solo tenga `s3:PutObject` sobre `arn:aws:s3:::<bucket>/consents/*`.
2. En `mercado-auth-service` pon `S3_BUCKET`, `AWS_REGION`, `AWS_ACCESS_KEY_ID` y `AWS_SECRET_ACCESS_KEY` (las de ese
   usuario).
3. Para auditar, descarga los archivos desde la consola de AWS. Activar el versionado del bucket conserva copias si
   alguien sobrescribe o borra.

Sin esas variables el registro funciona igual y las aceptaciones esperan en la tabla `consents` hasta que las pongas.

### Cartas de locales y mercados

MediaService las guarda en `documents/` del mismo bucket, que tampoco debe ser público. A su usuario de IAM agrégale
`s3:PutObject` y `s3:GetObject` sobre `arn:aws:s3:::<bucket>/documents/*`.

## 5. Correo (Gmail)

1. En Google Cloud, activa *Gmail API* y configura la pantalla de consentimiento.
2. Crea una credencial OAuth de tipo *Web* con la redirección `https://developers.google.com/oauthplayground`.
3. En OAuth Playground, activa *Use your own OAuth credentials*, autoriza solo `https://www.googleapis.com/auth/gmail.send` y obtén el *refresh token*.

Mientras la pantalla de consentimiento esté en modo *Testing*, ese token caduca a los 7 días.

## 6. Secretos propios

Genera tres valores distintos para `GATEWAY_SECRET`, `SERVICE_CLIENT_SECRET` y `WEB_SECRET`. Cada vez que ejecutes esto sale uno nuevo:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Clave para firmar las sesiones (`JWT_PRIVATE_KEY`). Pega el contenido en Render y borra el archivo:

```powershell
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out clave.pem
```

## 7. Backend en Render

*New*, *Blueprint*, elige `mercadoMicros`. Render lee `render.yaml` y pide los valores.

| Variable | Valor |
|---|---|
| `AUTH_URL`, `MARKET_URL`, `CATALOG_URL`, `ORDER_URL`, `DELIVERY_URL`, `REWARD_URL`, `MEDIA_URL`, `AUDIT_URL`, `NOTIFICATION_URL` | La dirección `https://` que Render dé a cada servicio |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Paso 1. Usuario `<base>_app` |
| `MONGO_URL` | Paso 2 |
| `RABBITMQ_URL`, `REDIS_URL` | Paso 3 |
| `AWS_REGION`, `S3_BUCKET`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `MEDIA_BASE_URL` | Paso 4 |
| `MAIL_FROM`, `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN` | Paso 5 |
| `GATEWAY_SECRET` | El mismo en ApiGateway y AuthService |
| `SERVICE_CLIENT_SECRET` | El mismo en todos los servicios que lo piden |
| `WEB_SECRET` | El mismo en ApiGateway y en la web |
| `JWT_PRIVATE_KEY` | Paso 6, solo AuthService |
| `JWT_ISSUER`, `JWT_AUDIENCE` | `app-mercado` y `app-mercado-web`, iguales en todos |
| `ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD` | Tu correo real y una contraseña larga. Cámbiala al entrar |
| `WEB_URL`, `CORS_ORIGINS` | La dirección de la web, sin `/` al final |
| `TRUSTED_PROXY` | `true` |
| `CLIENT_IP_HEADER` | `CF-Connecting-IP` |

Como las direcciones se conocen después de crear los servicios, complétalas y vuelve a desplegar. El despliegue automático está apagado: se hace con *Manual Deploy*.

## 8. Web en Render

*New*, *Blueprint*, elige `appMercado`.

| Variable | Valor |
|---|---|
| `API_URL` | La dirección de ApiGateway |
| `IMAGE_URL` | La dirección de las imágenes (paso 4) |
| `ALLOWED_HOSTS` | El dominio de la web, sin `https://` |
| `WEB_SECRET` | El mismo de ApiGateway |
| `CLIENT_IP_HEADER` | `CF-Connecting-IP` |

## 9. Comprobar

1. `https://<gateway>/actuator/health` y `https://<web>/health` responden `UP`.
2. Entra como administrador: llega el código por correo.
3. En los registros de AuthService, `event=login_succeeded` debe mostrar **tu** dirección pública (compárala con la que ves en un buscador escribiendo "mi IP"). Si muestra otra, el límite de peticiones estaría contando a varios visitantes juntos: revisa `CLIENT_IP_HEADER`.
4. Sube una foto a un producto y comprueba que se ve en la web.
5. Haz un pedido completo con cuentas de prueba: cliente, local y repartidor.
6. En *Historial*, cada cambio muestra su autor.
