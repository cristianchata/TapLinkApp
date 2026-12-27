# TapLink · App móvil de reparto

Esta guía especifica la app nativa de PideTeYa. La API usa la ruta mayor `/api/v1`; la versión 1.1 del contrato amplía la v1 existente. Implementar el acceso de **cuentas de reparto ya aprobadas**. El alta de usuarios y la aprobación corresponden al flujo existente fuera de la app. Generar los DTO y el cliente HTTP desde [repartidor.openapi.yaml](repartidor.openapi.yaml).

## 1. Navegación y módulos

| Módulo | Primera acción y estados de pantalla |
|---|---|
| Acceso y cuenta | Restaurar el Bearer y consultar `GET /sesion`. Pedir correo y contraseña al ingresar. Mostrar nombre, conexión confirmada, estado FCM y salida. |
| Viajes (inicio) | Consultar `GET /viajes` al entrar. Si hay viaje activo, abrir el paso pendiente. Si está libre, mostrar las ofertas con ganancia neta, recojos, destinos y distancia. Distinguir desconectado, buscando ofertas, lista vacía y error con reintento. |
| Oferta | Desplegar locales, zonas aproximadas, mapa, comisión y neto. Antes de aceptar, mostrar la oferta concreta y el botón **Aceptar viaje**. |
| Recorrido y pedidos | Destacar el paso actual, los códigos y productos. Permitir ver todo el recorrido, abrir navegación, contactar al cliente y confirmar el paso. |
| Billetera | Saldo disponible, neto de hoy, neto del período, filtro de fechas, abonos por viaje y retiros. Revisar importe y destino antes de confirmar un retiro. |
| Alertas, ubicación y permisos | Preferencias y diagnóstico del dispositivo, prueba de tono y vibración, acceso a ajustes por función. Accesible desde Cuenta y desde el indicador de conexión. |

Mantener un solo estado del viaje para la lista, la notificación, el mapa y el icono flotante. Separar el cliente HTTP autenticado, el almacenamiento seguro, la recepción FCM, la captura GPS y la cola de confirmaciones de las pantallas. Restaurar el estado desde el servidor al volver de WhatsApp, del navegador de mapas, de Ajustes o de un reinicio. Usar indicadores de progreso, controles táctiles amplios, etiquetas para lector de pantalla y texto además del color para los estados. Evitar que una actualización de fondo cierre el detalle o desplace el botón bajo el dedo.

## 2. Transporte y sesión

La URL base es el origen HTTPS del dominio configurado en `MARKETPLACE_COURIER_DOMAIN` más `/api/v1`. En el entorno local de referencia es `https://reparto.taplink.test/api/v1`. Configura el origen por entorno. Un teléfono físico necesita resolver el dominio y confiar en su certificado. Para pruebas externas usa un entorno de pruebas accesible por HTTPS, sin desactivar la validación TLS.

| Método | Ruta relativa | Uso | Éxito |
|---|---|---|---|
| POST | `/sesion` | Ingresar y, opcionalmente, registrar FCM | 201 |
| GET | `/sesion` | Recuperar estado y vencimiento | 200 |
| PUT | `/dispositivo` | Registrar, sustituir o retirar FCM | 200 |
| PUT | `/conexion` | Establecer la disponibilidad | 200 |
| PUT | `/ubicacion` | Actualizar la posición privada | 200 |
| GET | `/viajes?oferta=42` | Ofertas disponibles o viaje activo. El filtro de prioridad es opcional | 200 |
| POST | `/viajes/actualizar` | Revisión manual de despachos pendientes | 200 |
| POST | `/viajes/{id}/aceptar` | Aceptar la oferta revisada | 200 |
| POST | `/viajes/{id}/paradas/{parada}` | Confirmar el paso completo | 200 |
| PUT / DELETE | `/viajes/{id}/ubicacion` | Compartir / ocultar GPS para una entrega | 200 |
| GET | `/billetera?desde=2026-12-01&hasta=2026-12-31` | Ganancias y retiros. Ambas fechas son opcionales | 200 |
| POST | `/retiros` | Reservar saldo para un retiro | 201 |
| DELETE | `/sesion` | Desconectar y revocar el acceso móvil | 204 |

Envía `Accept: application/json` siempre. En las peticiones con cuerpo (incluido DELETE de ubicación del viaje) usa `Content-Type: application/json`. Todas las rutas salvo el ingreso necesitan `Authorization: Bearer <token>`. La app no necesita cookies, CSRF, Reverb ni un identificador de repartidor en el cuerpo. La cuenta se obtiene del token.

### Ingreso

`POST /sesion` admite el siguiente cuerpo de ejemplo. Omite `fcm_token` si Firebase aún no lo entregó.

```json
{
  "email": "repartidor@example.org",
  "password": "<contraseña>",
  "fcm_token": "<token-de-registro-fcm>"
}
```

Una respuesta 201 tiene esta forma. Los identificadores, fechas y tokens de la guía son ilustrativos.

```json
{
  "token": "<token-opaco-de-64-caracteres>",
  "token_type": "Bearer",
  "expira_en": "2027-01-19T16:30:00-05:00",
  "repartidor": {"id": 17, "name": "Ana Torres", "conectado": false},
  "fcm_registrado": true
}
```

- Guarda únicamente el token de acceso en el almacén seguro del sistema. No persistas la contraseña. Mantén credenciales, GPS y tokens fuera de las URL, registros y analítica.
- La sesión móvil vence a los 30 días, sin renovación automática. Un nuevo ingreso válido reemplaza la sesión móvil anterior, incluso en el mismo equipo. Hay un teléfono activo por repartidor.
- `GET /sesion` devuelve `expira_en`, `repartidor` y `fcm_registrado`. El token se entrega únicamente en el ingreso. Evita iniciar sesión de nuevo en cada apertura.
- `DELETE /sesion` no necesita cuerpo. Detén el GPS y elimina las alertas locales. Tras un 204, borra el token sin intentar leer JSON. Un 401 al salir significa que esa credencial ya no sirve. Si la red falla, la revocación en el servidor queda pendiente.
- La sesión web es independiente. Salir del navegador desconecta la cuenta, pero el teléfono conserva su sesión. Cerrar la sesión móvil desconecta la cuenta y elimina su registro FCM. No cierra las cookies del navegador. Una suspensión revoca el acceso móvil aunque Operación vuelva a aprobar la cuenta.

## 3. Registro y alertas de Firebase Cloud Messaging

Configura la app nativa en el mismo proyecto Firebase que usa el servidor del entorno. El archivo de la cuenta de servicio pertenece exclusivamente al servidor. Para iOS configura también APNs en Firebase. Usa el token de registro FCM nativo, distinto del token Bearer.

| Situación | Cuerpo para `PUT /dispositivo` | Respuesta |
|---|---|---|
| Primer registro o rotación | `{"fcm_token":"<token-vigente>"}` | `{"fcm_registrado":true}` |
| El usuario retira el permiso | `{"fcm_token":null}` | `{"fcm_registrado":false}` |

El campo es obligatorio en PUT. Admite hasta 4096 caracteres sin espacios. Si Firebase renueva el token, vuelve a enviarlo. Si llega antes de iniciar sesión, úsalo en el siguiente ingreso. Si la cuenta cambia en un teléfono compartido, el registro FCM queda asociado a la última cuenta que lo registró. El indicador confirma que el servidor guardó el registro. La entrega real depende también de los permisos y la configuración del dispositivo.

### Mensaje entrante

El servidor publica el aviso al ofrecer o volver a ofrecer un viaje. Antes de enviarlo comprueba que el viaje siga libre y que el repartidor esté aprobado, conectado, con sesión vigente, FCM registrado y sin otro viaje en curso. El aviso invita a consultar la oferta. La asignación solo ocurre cuando el servidor acepta el POST del repartidor.

```json
{
  "android": {"priority": "high", "ttl": "60s"},
  "data": {
    "title": "Viaje disponible",
    "body": "Toca para revisar el recorrido y la ganancia.",
    "type": "oferta_viaje",
    "viaje_id": "42",
    "evento_id": "187",
    "url": "https://reparto.taplink.test?oferta=42"
  }
}
```

Todos los campos de `data` son cadenas. Procesa los siguientes casos.

- **En primer plano.** Muestra un aviso pulsable. Evita duplicar el mismo `evento_id`. Una nueva oferta del mismo `viaje_id` puede reemplazar el aviso anterior.
- **En segundo plano o con la app cerrada.** Maneja tanto el toque que reanuda la app como el que la inicia. Evita crear una segunda notificación si el sistema ya la presentó.
- **Al tocar.** Validar el tipo y los identificadores decimales positivos. Navegar a **Viajes** dentro de la app y consultar `GET /viajes?oferta=42`. Buscar el ID exacto en la respuesta. Si desapareció, indicar «Esta oferta ya no está disponible». Si hay un viaje activo, mostrarlo. El campo `data.url` queda para clientes anteriores. El Bearer solo se envía al origen API configurado.
- **Tono y vibración en Android.** El canal `taplink_offers_call` muestra el aviso. Con la pantalla bloqueada, `OfferAlarmService` reproduce `res/raw/oferta_reparto.wav` en bucle y repite la vibración durante un máximo de 30 segundos. Se detiene al atender, silenciar, descartar o cerrar el turno. El volumen de alarmas es independiente del timbre. Comprueba el permiso de notificaciones, el canal, las preferencias de la app y las restricciones de No molestar. En iOS se conserva `aps.alert` y el sonido `oferta_reparto.caf`.
- **Envío desde Laravel.** Para Android usa solo `data`, sin `notification` ni `android.notification`. En segundo plano esos campos pueden impedir la llamada a `onMessageReceived`. Si Android reduce la prioridad o rechaza el servicio, se publica una notificación normal. La vigencia de la oferta se consulta siempre al servidor. [Recepción de FCM en Android](https://firebase.google.com/docs/cloud-messaging/android/receive-messages)
- **Prueba con el teléfono bloqueado.** Instala la app con Firebase configurado. En el repositorio Laravel aplica `git apply ../TapLinkApp/taplink-fcm.patch` antes de desplegar el emisor y reiniciar sus trabajadores de cola. Con el repartidor conectado, ejecuta `php artisan marketplace:fcm-reparto correo@example.com --enviar` para enviar `prueba_alerta` sin crear un viaje. Para validar la navegación, añade `--evento=187` con el ID real de una oferta de prueba nueva. Repite en vibración y silencio. Comprueba que **Silenciar** detiene ambos efectos y que, sin tocar el teléfono, cesan a los 30 segundos. La prueba local desde Cuenta comprueba el reproductor sin pasar por FCM.

### Icono flotante y diagnóstico de permisos

En Android, ofrecer **Mostrar acceso flotante durante el turno**, desactivado hasta que el repartidor lo elija. Usar una burbuja pequeña, movible y descartable que abra Viajes. Retirarla al desconectar o salir. Si el permiso falta, ofrecer la notificación como acceso al viaje. Para iOS, usar la notificación y la navegación interna. La app debe poder completar un viaje con la pantalla abierta y los controles manuales aunque falten los permisos opcionales.

En **Cuenta → Permisos y diagnóstico**, mostrar para cada fila el estado real (activo, desactivado, limitado o no aplicable), el efecto en el turno y una acción. Volver a consultar el sistema al regresar de Ajustes.

| Función | Comportamiento que debe implementar la app Android |
|---|---|
| Alertas | Comprobar permiso de notificaciones en Android 13+, canal de ofertas, importancia, sonido y vibración. Ofrecer prueba local y distinguirla de un aviso FCM real. |
| Ubicación | Comprobar servicios GPS y permiso en uso, precisión y hora de la última muestra enviada. Solicitar ubicación en segundo plano por separado solo si el flujo elegido la requiere. |
| Turno en segundo plano | Al activar el turno desde la pantalla visible, iniciar el servicio en primer plano de tipo `location` con la notificación persistente y permisos de servicio correspondientes al SDK objetivo. Incluir acción para detener el turno. |
| Sobre otras apps | Verificar `Settings.canDrawOverlays`. Explicar el uso antes de abrir `ACTION_MANAGE_OVERLAY_PERMISSION`. Si se revoca, retirar el icono. Evitar cubrir controles de otra app o simular llamadas del sistema. |
| Ahorro de batería | Indicar si hay restricciones y abrir ajustes de batería cuando el usuario lo solicite. Probar con ahorro activo y pantalla bloqueada. El fabricante o el sistema pueden detener procesos. Recuperar el viaje al volver. |

El comportamiento depende del sistema y la versión. Usar notificaciones de oferta normales con el canal configurado. Las actividades de pantalla completa tienen restricciones específicas para alarmas y llamadas. [Permisos de notificación](https://developer.android.com/develop/ui/compose/notifications/notification-permission) · [Permisos de ubicación](https://developer.android.com/develop/sensors-and-location/location/permissions) · [Servicios en primer plano](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) · [Superposición Android](https://developer.android.com/reference/android/provider/Settings#canDrawOverlays(android.content.Context)) · [Optimización de batería](https://developer.android.com/training/monitoring-device-state/doze-standby) · [Pantalla completa en Android 14](https://developer.android.com/about/versions/14/behavior-changes-14#secure-fsi)

## 4. Conexión y GPS

Inicializa el interruptor con `repartidor.conectado` de la sesión. Usa `PUT /conexion` con `{"conectado":true}` o `{"conectado":false}`. Devuelve el mismo estado confirmado. Repetir el mismo valor conserva el estado. Al tocar **Desconectarme**, detén el GPS y las alertas locales de inmediato. Si falla la petición, muestra **Desconexión pendiente** hasta confirmar el cambio con el servidor. Descarta avisos atrasados durante ese intervalo. Desconectar conserva el token FCM y la sesión para poder volver a conectarse.

Con permiso del usuario y la cuenta conectada, envía `PUT /ubicacion` incluso si todavía no hay un viaje. Sustituye el instante de ejemplo por el de la medición real.

```json
{
  "latitud": -12.0951234,
  "longitud": -76.7705678,
  "instante": 1797802200000
}
```

| Campo | Requisito |
|---|---|
| `latitud` | Número entre −90 y 90 |
| `longitud` | Número entre −180 y 180 |
| `instante` | Entero de 64 bits en milisegundos Unix. Menos de 90 segundos de antigüedad y hasta 10 segundos de adelanto respecto al servidor |

El servidor responde `{"actualizada":true}` al guardar o `{"actualizada":false}` si ya tenía una lectura igual o más reciente. Ambas son respuestas exitosas. No envíes identificadores de cliente, viaje, parada o repartidor.

**Frecuencia sugerida.** Envía un punto al conectar. Después, espera al menos cinco segundos entre envíos y transmite si avanzó unos diez metros o pasaron 25 segundos desde el último envío correcto. Mantén una sola petición de GPS en curso. Con red intermitente conserva solo el punto más reciente. No retransmitas un historial ni cambies la hora de un punto antiguo para que pase la validación.

**Privacidad.** La app debe indicar cuándo usa el GPS y respetar los permisos de segundo plano de cada plataforma. El backend guarda en caché solo la última posición privada, con vigencia máxima de 90 segundos. La API devuelve esa muestra en `posicionMovil` con las ofertas. Si existe, la app puede ordenar los recojos por cercanía. La desconexión borra la posición. El cliente solo ve la ubicación cuando el repartidor la comparte expresamente para la parada de entrega actual.

## 5. Operar viajes desde el teléfono

**Ofertas.** `GET /viajes` devuelve `{viaje, ofertas, posicionMovil}`. Sin asignación, `viaje` es null. Con la cuenta conectada pueden llegar hasta 30 ofertas, con la avisada primero si está disponible. Un viaje activo tiene prioridad incluso al desconectar. Los importes son enteros en céntimos de PEN. Dividir `comision_delivery_bp` por 100 para mostrar el porcentaje. Usar los importes calculados por el servidor. `distancia_m` es la distancia por calles desde el primer recojo. Si es null, usar «Calculando recorrido» cuando `calculando_ruta` es true y «Distancia no disponible» en otro caso.

En la oferta, `puntos` trae el local con su dirección y las entregas con `zona` aproximada. Mostrar **N destinos** usando `pasos_count - recojos`. El detalle de productos, códigos, destinatario, teléfono y coordenadas exactas del cliente llega con la asignación. Mostrar un marcador de zona aproximada hasta entonces. En un gesto de «Actualizar», se puede ejecutar `POST /viajes/actualizar` y volver a consultar la lista. Un `actualizado: false` indica que alguna revisión quedó pendiente. En pantalla visible reconciliar al recibir FCM, al recuperar conexión y tras cada acción. Como respaldo, una consulta cada 10–15 segundos mientras el turno esté activo. Espaciar ante errores y suspender las consultas periódicas con la pantalla oculta.

**Aceptar.** Para la oferta 42, enviar `POST /viajes/42/aceptar` con el neto y el conteo **recibidos en esa oferta**, por ejemplo:

```json
{"ganancia_centimos":576,"paradas":5}
```

El valor de `paradas` es `paradas_count`, incluso cuando el itinerario solo muestra tres pasos. El servidor verifica esos valores y la disponibilidad. Al recibir `{"estado":"en_curso"}`, consultar `GET /viajes`. Ante un cambio de precio o composición, mostrar los nuevos datos y pedir otra aceptación expresa. Ante tiempo de espera, consultar el estado antes de repetir.

**Viaje activo.** Mostrar `viaje.paradas` en el orden recibido y destacar la primera pendiente. Una tarjeta de recojo muestra `codigos`, cantidades, `nombre_producto`, notas y componentes del combo. Las cantidades de los componentes ya incluyen la cantidad de combos. Una entrega muestra cliente, destino, códigos y acciones de navegación. Las coordenadas precisas de las paradas son cadenas decimales. Convertirlas a números al dibujar el mapa.

**Gracia y confirmación conjunta.** Un adicional gratuito del mismo pedido puede compartir recojo y entrega. Usar los **pasos que devuelve el servidor**. Por ejemplo, una compra en dos locales con un adicional en el primero puede devolver cinco registros internos y solo tres pasos visibles: dos recojos y un destino. En la oferta, `con_adicional` identifica el punto agrupado. En el viaje activo, si un paso trae `pedidos`, representar dentro de la misma tarjeta el original y el adicional (`adicional: true`), cada uno con sus códigos y líneas. Usar la lista plana `lineas` únicamente al faltar `pedidos` para evitar duplicar productos. `completado` conserva avances anteriores por pedido. Evitar agrupar por nombre, importe cero o direcciones parecidas.

Habilitar un solo botón **Confirmar recojo** o **Confirmar entrega** para el paso actual cuando `puede_confirmar` sea true. `listo` es el estado de preparación y algunos locales permiten recojo directo. Al confirmar el paso 101 del viaje 42, enviar la lista exacta de IDs pendientes que vio el repartidor, en su orden:

```http
POST /api/v1/viajes/42/paradas/101
Content-Type: application/json

{"incluidas":[101,104]}
```

También en un paso individual se envía `incluidas`, por ejemplo `[102]`. Guardar juntos cuenta, viaje, paso e IDs al pulsar. Mientras falte respuesta mostrar «Pendiente de sincronizar» y bloquear el doble toque. Tras un 200 recargar el recorrido. Si se corta la red, reintentar con los mismos datos y la misma cuenta. Un 409 requiere recargar el recorrido y revisar cambios antes de confirmar. Al completar la última entrega, el panel vuelve a ofertas y se actualiza la billetera.

**Contactar y compartir ubicación.** En una entrega asignada, ofrecer **WhatsApp** cuando exista `whatsapp_url` y **Llamar** cuando exista `telefono`. Abrir el enlace HTTPS de WhatsApp o el marcador solo al tocar. Si WhatsApp no está disponible, permitir la llamada. No incluir teléfonos en avisos, telemetría o historial de ganancias. Limpiar los contactos locales al finalizar o cambiar de cuenta.

Al activar «Compartir mi ubicación con este cliente», enviar `PUT /viajes/{id}/ubicacion` con `{"parada_id":103,"latitud":-12.09,"longitud":-76.77,"instante":1797802200000}` usando una medición actual. Se requiere viaje propio, conexión y que la siguiente parada sea esa entrega. Para detener, enviar `DELETE` a la misma ruta **con JSON** `{"parada_id":103}`. Cancelar los envíos al cambiar de paso, salir o desconectar. El interruptor vuelve a apagado al pasar a otra entrega. Este flujo es independiente del GPS privado `PUT /ubicacion`.

## 6. Billetera y retiros

`GET /billetera` devuelve `ganancias.saldo`, `hoy`, `periodo`, los últimos 100 abonos por viaje del período y hasta 25 retiros recientes. El filtro de fechas afecta al período y sus viajes. Por defecto se consulta el mes en curso hasta hoy en America/Lima. Fechas inclusivas en formato YYYY-MM-DD. Mostrar neto, bruto y comisión por viaje. En retiros mostrar monto, estado y referencia de transferencia cuando esté disponible.

`POST /retiros` acepta por ejemplo `{"monto_centimos":1200,"destino":"Yape 999123456","clave":"523e4567-e89b-42d3-a456-426614174001"}`. Generar y persistir un UUID por solicitud confirmada. Tras una interrupción, reutilizar esa clave, monto y destino. Un 201 devuelve el estado del retiro, incluso al repetir una operación ya registrada. Reconsultar la billetera para ver el saldo reservado. El estado posterior puede ser `pagado` o `rechazado`.

## 7. Errores y recuperación

Lee el código HTTP. No dependas de frases exactas ni del idioma de los mensajes. Los errores de validación incluyen un arreglo por campo, por ejemplo en un 422.

```json
{
  "message": "Envía una posición reciente en milisegundos Unix.",
  "errors": {"instante": ["Envía una posición reciente en milisegundos Unix."]}
}
```

| Código | Comportamiento de la app |
|---|---|
| 401 | Al ingresar, pedir que revise sus credenciales. En rutas protegidas, detener GPS, retirar la credencial local y volver al acceso. |
| 403 | En el ingreso, la cuenta aún no está habilitada. Al pedir una revisión manual de despachos, consultar la sesión y ofrecer conectar si está desconectada. |
| 404 | Viaje o parada no disponible para esta cuenta. Actualizar el recorrido. |
| 409 | En GPS privado indica desconexión. En viajes indica un paso cambiado o fuera de orden. En retiros, la clave ya corresponde a otra solicitud. Reconciliar el estado de ese módulo. |
| 415 | Enviar el cuerpo con el encabezado JSON correcto. |
| 422 | En la aceptación, un error en `viaje` indica que cambió la oferta. Volver a consultar antes de ofrecer el botón. En formularios, mostrar el error del campo. En GPS, descartar la muestra inválida y verificar unidades y reloj. |
| 429 | Respetar `Retry-After` en segundos. El ingreso permite 8 solicitudes por correo y 30 por IP por minuto. Las rutas autenticadas comparten 60 por minuto por cuenta. |
| Red o 5xx | Espaciar los reintentos, por ejemplo 5, 15 y 30 segundos. Verificar la sesión antes de repetir un cambio de estado con resultado incierto. |

## 8. Despliegue y prueba de aceptación

En el servidor confirma `MARKETPLACE_COURIER_DOMAIN`, la configuración de `FIREBASE_CREDENTIALS`, una caché compartida y una cola asíncrona. El trabajador de la cola y la web deben usar el mismo entorno y la misma `APP_KEY`. Mantén el programador existente de Laravel para la limpieza diaria de sesiones vencidas.

Desde la raíz del proyecto, incluye en el despliegue la migración después de crear las tablas base del marketplace, la compilación web y la actualización de la configuración. Si EasyPanel ya ejecuta algún paso, basta con hacerlo una vez.

```bash
php artisan migrate --path=database/migrations/2026_12_20_233610_create_mercado_sesiones_reparto_table.php --force --no-interaction
npm run build
php artisan optimize --no-interaction
php artisan queue:restart --no-interaction
```

Comprueba que EasyPanel mantenga un trabajador `php artisan queue:work --no-interaction`. El reinicio de la cola requiere un supervisor que vuelva a levantar el proceso. No hace falta configurar otro cron si ya se ejecuta `schedule:run` cada minuto.

### Firebase en la compilación Android

En **GitHub → Settings → Secrets and variables → Actions**, guardar el contenido de `google-services.json` en un **secret** del entorno, por ejemplo `GOOGLE_SERVICES_JSON`. En el workflow del repositorio de la app, restaurarlo antes de ejecutar Gradle. Para un proyecto Android cuyo módulo es `app/`:

```yaml
- name: Configurar Firebase Android
  shell: bash
  env:
    GOOGLE_SERVICES_JSON: ${{ secrets.GOOGLE_SERVICES_JSON }}
  run: |
    test -n "$GOOGLE_SERVICES_JSON"
    printf '%s' "$GOOGLE_SERVICES_JSON" > app/google-services.json
```

En Flutter o React Native la ruta habitual desde la raíz es `android/app/google-services.json`. Verificar que el package name del archivo coincida con el applicationId de la variante y que se aplique el plugin Google Services. Usar un secreto por entorno. Evitar imprimir el contenido o subirlo como artefacto. La credencial de servicio de Laravel permanece en el servidor.

### Comprobación con un teléfono real en un entorno de pruebas

1. Ingresar y registrar FCM. Reiniciar la app y recuperar la sesión sin escribir de nuevo la contraseña.
2. Conectar y enviar una posición reciente. Abrir el panel web con la misma cuenta y comprobar la ubicación de la app en la sección de ofertas.
3. Publicar una oferta de prueba con la app en segundo plano. Tocar el aviso y comprobar que se abra la oferta correcta dentro de la app. Confirmar que requiere aceptación manual.
4. Repetir con la app abierta y cerrada. Verificar que una oferta ya asignada no se pueda aceptar y que desaparezcan los avisos nuevos cuando hay viaje activo.
5. Desconectar desde la web. Comprobar que el próximo envío GPS devuelva 409 y la app detenga la captura. Volver a conectar, cerrar sesión móvil y comprobar que el token anterior devuelva 401.
6. Aceptar desde el teléfono una compra con dos locales y un adicional de gracia. Verificar dos recojos y una entrega, los productos de cada código y una sola confirmación por paso. Simular pérdida de red justo al confirmar.
7. Abrir WhatsApp desde la entrega, volver al paso, compartir y ocultar GPS y completar el viaje. Comprobar saldo y retiro, incluso tras un reintento. Verificar que otra cuenta carezca de acceso al viaje.
8. Probar alerta en primer plano, pantalla bloqueada, canal silenciado, vibración desactivada, ahorro de batería y superposición denegada. Verificar acceso manual y recuperación desde notificación. Repetir con el icono flotante activado, movido y descartado.

Consulta las guías de Firebase sobre [tipos de mensaje FCM](https://firebase.google.com/docs/cloud-messaging/customize-messages/set-message-type) y [renovación de tokens FCM](https://firebase.google.com/docs/cloud-messaging/manage-tokens).
