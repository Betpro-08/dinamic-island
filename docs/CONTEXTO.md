# dinamic island: contexto completo para seguir trabajando

Este documento es el traspaso de la conversación en la que se hizo la app. Explica qué hace, cómo está hecha por dentro, cómo se compila y se firma, y qué no hay que romper.

---

## 1. Qué es

**dinamic island** es una app Android que dibuja una «isla dinámica» flotante encima de la cámara frontal del móvil. Está hecha para un **Motorola Edge 70 Fusion**.

- Repositorio: https://github.com/Betpro-08/dinamic-island (público, rama `main`).
- Paquete (applicationId): `com.dinamicisland.app`.
- Versión actual: **2.33** (versionCode **44**).
- El usuario habla español: toda la interfaz y los mensajes van en español.

### Lo que hace hoy

1. **Música de Spotify**
   - **Compacta:** portada en un círculo, una línea de la letra sincronizada (karaoke suave) y ondas animadas.
     - Sin letra, o con la letra oculta, enseña «título · artista» y la píldora se ajusta al ancho del texto.
     - La portada no gira.
   - **Expandida (al tocarla):** portada, título, varias líneas de letra, barra de progreso arrastrable y los botones anterior, play/pausa y siguiente. Un botón muestra u oculta la letra con animación.
   - **Color:** sale de la portada y cambia de forma suave al pasar de canción.
   - **Cuándo se oculta:** con Spotify abierto y con la música en pausa (tras 0,7 s).
   - **Desplegada se queda abierta** hasta tocar fuera. En pausa sí se recoge sola a los 10 s.
2. **Notificaciones en la isla**
   - Las notificaciones de las apps elegidas, o de todas, salen como isla.
   - La isla aparece como una bolita en el centro que se expande.
   - **Con música sonando:** la isla de la música se cierra a la bolita, la bolita cambia de color, se abre con la notificación 3 s, vuelve a la bolita y se reabre con la música.
     - Esta transición es opcional («Transición con bolita»).
     - Su velocidad se ajusta en ajustes (40–200 %).
   - **«Solo en la isla»** quita la notificación original de Android cuando ya ha salido en la isla.
   - **Deslizar la isla a un lado** la quita:
     - La de música vuelve al abrir la app.
     - Una notificación solo se quita a sí misma.
3. **Tarjetas propias de FotMob** (paquete `com.mobilefootie.wc2010`)
   - **Gol:** escudo local a la izquierda y visitante a la derecha, el marcador en medio y el goleador debajo. El fondo es del color del equipo que marca.
   - **Roja y penalti fallado:** un círculo a la izquierda (tarjeta roja, o portería con red y balón tachados) y el jugador a la derecha.
   - **Inicio, descanso, segunda parte, prórroga, penaltis y final:** como el gol pero sin goleador.
   - El lector está ajustado con notificaciones reales en español (por ejemplo «¡Villarreal ha marcado!», «Antequera 1 - [1] Villarreal», «Habrá penales»).
   - Escudos: búsqueda de FotMob → TheSportsDB → escudo generado con iniciales. Se guardan en `filesDir/crests`.
4. **Pestaña Tiempo**
   - Se elige ciudad o barrio, con buscador de Open-Meteo y de OpenStreetMap (Nominatim).
   - Muestra el tiempo actual, la máxima y la mínima, si va a llover hoy (tramos de horas, probabilidad y litros) y las próximas 24 h.
   - **Lluvia de Meteored** (api.meteored.com). Necesita la API key del usuario, que él pega en la app y se guarda solo en el móvil (`mr_key`). Sin key, la lluvia sale de Open-Meteo.
   - **«Mostrar en la isla»** saca la tarjeta del tiempo en la isla.
   - **Resumen de la mañana:** la primera vez que se desbloquea el móvil a partir de las 5:00.
     - Antes, sobre las 4:40, un JobScheduler descarga la previsión.
     - Si no puede mostrarlo, lo reintenta cada 30 s y en cada desbloqueo.
     - Deja un registro visible en la pestaña.
   - También se muestra al abrir la app (opcional).
5. **Notificación fija + isla reloj**
   - En la cortina hay una notificación fija silenciosa.
   - **Al tocarla aparece la isla** sin abrir la app:
     - Con música, la de música.
     - Sin música, una píldora con la hora, ajustada al texto.
   - **Al tocar la píldora** se despliega con la hora grande, el día («Viernes, 18 de diciembre»), el tiempo de ahora y un selector **Hora | Tiempo**. «Tiempo» cambia la píldora a icono del tiempo + temperatura.
   - Al apagar la pantalla, el reloj se quita.
6. **Modos del teléfono**
   - Para cada modo hay un Sí/No de si sale la isla: juego, no molestar, hora de dormir, ahorro de batería, avión, silencio, coche, pantalla completa.
   - Si el modo juego dice «Sí», gana a «pantalla completa». El usuario **quiere** la isla en Clash Royale.
7. **Apps excluidas:** con una de ellas abierta, la isla no sale.
8. **Letras:**
   - Las letras sincronizadas vienen de LRCLIB.
   - Hay un contador de cuántas canciones de una playlist tienen letra:
     - por la API de Spotify, con PKCE y solo el Client ID, sin secreto;
     - o por la página pública como respaldo.

---

## 2. Cómo está hecha

- **Lenguaje y vistas:**
  - Kotlin, **sin AndroidX ni librerías en tiempo de ejecución**.
  - Las vistas están hechas por código, sin XML de layouts; solo hay unos drawables vectoriales.
  - No metas AndroidX ni Compose sin necesidad.
- **SDK:** minSdk 30, targetSdk/compileSdk 35.
- **Herramientas:** AGP 8.7.3, Kotlin 2.0.21, Gradle 8.14.3 y JDK 17 (también compila con JDK 21).
- **Tests:** Robolectric 4.14.1 con `@GraphicsMode(NATIVE)`; hacen capturas PNG en `app/screens/`.
  - Robolectric ejecuta los `ValueAnimator` al instante, así que los tests comprueban estados finales, no fotogramas.
  - En Robolectric todo parece «pantalla completa»: en los tests del controlador se activan todos los modos con `Prefs.setShowInMode(app, it, true)`.

### Archivos (`app/src/main/java/com/dinamicisland/app/`)

| Archivo | Qué hace |
|---|---|
| `MediaListenerService.kt` | `NotificationListenerService`, el corazón de la app. Crea el `IslandController`. Mira la sesión de Spotify con `MediaSessionManager` y lee las notificaciones de otras apps, FotMob incluida. Escucha desbloqueos (`USER_PRESENT`/`SCREEN_ON`) para el resumen de la mañana. En `companion`: `instance`, `showWeather()`, `summon()`, `restoreIsland()`, `testFotmob()`, `testNotification()`. |
| `IslandController.kt` | Gestiona la ventana superpuesta (`TYPE_APPLICATION_OVERLAY`, arriba en el centro, alineada con el recorte de la cámara). Decide cuándo se ve (`hiddenReason()`, `blockedReason()`, `musicReason()`), lleva la cola de notificaciones (`postNotification`, `nextNotif`, `finishNotif`), el deslizar para quitar, el reloj (`summon()`, `clockOn`, `wantsClock()`, `syncClockMode()`) y los colores (`baseScheme()`). |
| `IslandView.kt` | La isla. Capas `Layer.COMPACT`, `Layer.EXPANDED` y `Layer.NOTIF`. `morph(to, viaBall, atBall, done)` hace las transiciones (con `atBall` se cambia contenido y color con la bolita cerrada). También `appear()`, `disappear()` y `setScheme()` (color animado). Contiene las tarjetas de notificación genérica, FotMob (`fillMatch`, `fillEvent`) y tiempo (`fillWeather`), y el modo reloj (`setClockMode`, `setClockWeather`). Datos: `IslandState` (música) e `IslandNotif` (notificación). |
| `Views.kt` | Vistas propias: portada redonda, karaoke, ondas, barra de progreso, `CrestView` (escudo) y `WeatherIconView` (iconos del tiempo dibujados y animados). |
| `ArtColors.kt` | Saca la paleta de una imagen (`Scheme(bg, bg2, accent, accent2)`). |
| `Lyrics.kt`, `LyricsStore.kt` | LRCLIB, lector de LRC y caché de letras. |
| `Spotify.kt`, `PlaylistAnalyzer.kt` | Cuenta de Spotify con PKCE (redirect `http://127.0.0.1:<puerto>/callback`) y contador de letras de una playlist. |
| `Fotmob.kt` | `FotmobParser`: tipo de evento, equipos, marcador, quién marca y jugador. Además `Crests` (escudos y color) y `FotCards.build()`. |
| `Weather.kt` | Open-Meteo: búsqueda de lugares, previsión, caché, tramos de lluvia (`rainOf`, `rainText`) y colores por cielo. |
| `Meteored.kt` | API de Meteored: búsqueda de localidad (por nombre; no hay búsqueda por coordenadas), las 24 h de hoy, emparejado con el lugar elegido y caché de 30 min. `Weather.withMeteored()` mete esa lluvia en la previsión. |
| `Morning.kt` | Descarga de madrugada (`WxPrefetchJob`, JobScheduler a las 4:40) y registro del resumen. |
| `Persistent.kt` | Notificación fija (canal `isla_fija`, id 4242) y `SummonActivity` (sin pantalla: recibe el toque, llama a `summon()` y se cierra). |
| `ModeDetector.kt` | Qué modos están activos y qué app está delante (con acceso de uso). Detecta juegos por categoría y por las librerías del motor. |
| `Prefs.kt` | Todos los ajustes (SharedPreferences `dinamic_island`). |
| `MainActivity.kt` | Ajustes. Barra inferior: 0 Isla, 6 Avisos, 7 Tiempo, 2 Música. Subpantallas: 3 apps excluidas, 4 modos, 5 juegos, 8 Pausa, 9 avisos diarios, 10 apps que salen. Se puede abrir en una pantalla con el extra `tab`. |

### Flujo de una notificación

`MediaListenerService.onNotificationPosted`:

1. Filtra lo que no se muestra:
   - la propia app, y las apps no elegidas (o silenciadas en el modo «todas»);
   - las fijas, de servicio en primer plano y resúmenes de grupo;
   - las de sesión multimedia, y las categorías de llamada, alarma, transporte, progreso, servicio, sistema, estado, navegación y cronómetro;
   - las de importancia baja y las que «No molestar» está ocultando;
   - las repetidas.
2. Si es de FotMob y el estilo FotMob está activo, la lee y monta una `FotCard` (escudos por red, en otro hilo).
3. Crea un `IslandNotif(key, pkg, app, title, text, icon, tap, fot, wx)` y llama a `controller.postNotification(n)`. Devuelve `true` solo si de verdad va a salir; si no, `lastReject` dice por qué.
4. Si «Solo en la isla» está activo y salió, cancela la notificación original.

Duraciones en pantalla:

| Notificación | Tiempo |
|---|---|
| Normal | 6 s |
| Con música y bolita | 3 s |
| Tiempo | 9 s |

### Ajustes guardados (SharedPreferences `dinamic_island`)

**No cambies estos nombres:** el usuario perdería su configuración al actualizar.

| Grupo | Claves |
|---|---|
| General | `enabled`, `lyrics`, `lyrics_visible` |
| Geometría de la isla | `offset_dp`, `offset_x_dp`, `width_pct`, `height_pct` |
| Aspecto y apps | `art_color`, `excluded`, `games_add`, `games_remove`, `mode_<modo>` |
| Notificaciones | `notif_enabled`, `notif_apps`, `notif_all`, `notif_muted`, `notif_only_island`, `notif_ball`, `ball_speed`, `fot_style`, `fot_log` |
| Tiempo | `wx_place` (JSON del lugar), `wx_island`, `wx_open`, `wx_cache`, `wx_cache_at`, `wx_last_day`, `wx_log`, `wx_job_at` |
| Meteored | `mr_key` (API key del usuario), `mr_loc`, `mr_cache` |
| Reloj | `clock_pill_wx`, `persist_notif` |
| Spotify | `sp_client_id`, `sp_access`, `sp_refresh`, `sp_expires`, `sp_user`, `sp_user_id` |

### Permisos que el usuario concede a mano

- Acceso a notificaciones. Para concederlo en un APK instalado a mano puede hacer falta «Permitir ajustes restringidos».
- Mostrar sobre otras apps.
- Acceso de uso.
- Notificaciones (Android 13+).
- Sin restricción de batería: recomendado en Motorola para el resumen de la mañana.

El usuario ya los tiene concedidos. **Si cambias el paquete o la firma, tendría que desinstalar y volver a darlos todos.**

---

## 3. Compilar, probar y entregar

```
gradle --no-daemon testReleaseUnitTest assembleRelease
```

- Hace falta `local.properties` con `sdk.dir=<ruta del Android SDK>`, que no está en git. Build-tools 35.0.0.
- El APK queda en `app/build/outputs/apk/release/app-release.apk`.
- Tests: 43, todos pasan. Comprobado en un clon limpio desde GitHub con la caché de Gradle vacía.

### Firma (importante)

- La clave de firma **no está en el repositorio**, a propósito.
- `app/build.gradle.kts` la lee de `keystore.properties` en la raíz, que tampoco está en git:

```
storeFile=keystore/dinamic-island.jks
storePassword=…
keyAlias=dinamicisland
keyPassword=…
```

- El usuario tiene el archivo `dinamic-island.jks` y las contraseñas. **Pídeselos antes de entregar un APK.**
- Huella SHA-256 del certificado correcto: `099de9fd27e98c63467c9bb8bcf30b4c0daeba777e7863925f4fff944183fb55`.
- Sin `keystore.properties`, la build se firma con la clave de depuración. Ese APK **no se instala encima** del que tiene el usuario (firma distinta). Comprueba la firma antes de entregar:

```
apksigner verify --print-certs app-release.apk
```

### Entregas al usuario

- Cada versión sube `versionCode` en 1 y `versionName` en 0,1 (2.7 → 2.8 …) en `app/build.gradle.kts`.
- El APK se entrega con el nombre de su versión: **`dinamic-island-v2.8.apk`**.
- Si una tarea va a pasar de 2 minutos, hay que decirle siempre cuánto se va a tardar y la hora de final (hora de España), y avisarle si la previsión cambia a mitad.
- El usuario agradece capturas de cómo queda cuando hay cambios visuales. Los tests de Robolectric generan PNG.
- Todas las animaciones deben ser fluidas.
- Respóndele en español.

### Red que necesita la app (y los tests en vivo)

| Uso | Hosts |
|---|---|
| Tiempo | `api.open-meteo.com`, `geocoding-api.open-meteo.com`, `nominatim.openstreetmap.org` |
| Meteored | `api.meteored.com` |
| Letras | `lrclib.net` |
| Spotify | `api.spotify.com`, `accounts.spotify.com`, `open.spotify.com` |
| FotMob y escudos | `www.fotmob.com`, `apigw.fotmob.com`, `images.fotmob.com`, `www.thesportsdb.com` |

Los tests no usan red: usan los datos guardados en `app/src/test/resources/wx/`.

---

## 4. Conectar con otra app sin romper nada

**Cada app es un proyecto aparte**, con su propio paquete, su propia firma y su propio repositorio. Ninguna depende del código de la otra.

### Lo que ya funciona sin tocar código

Si la otra app publica una notificación normal de Android, la isla ya puede mostrarla. El usuario tiene que activar esa app en *dinamic island → Notificaciones* (o «Todas las apps»).

La notificación sale como tarjeta genérica (icono, app, título y texto) si cumple esto:
- no es fija (`ongoing`);
- no es de servicio en primer plano;
- su importancia es la normal o más alta.

### Conexión con Pausa (hecha en 2.8)

- `Pausa.kt`: permiso `com.dinamicisland.app.permission.POST_ISLAND` con `protectionLevel="signature|knownSigner"` y la huella de Pausa en `res/values/arrays.xml`. `PausaReceiver` recibe `com.dinamicisland.app.action.POST` (avisos de Loomy; `silent` solo guarda su imagen). La isla manda a Pausa `com.pausa.app.action.ADD_STUDY` (extras `start`, `end` en ms) y `com.pausa.app.action.PET_REQUEST`.
- `Study.kt`: tarjeta de estudio (`StudyUi`), sub-islas (`SubPill`) y reloj (`ClockDialView`).
- `Daily.kt`: notificaciones diarias (`wx`, `pausa`), su hora y su orden. Ajustes nuevos: `wx_at`, `daily_order`, `pausa_pet`, `pausa_daily`, `pausa_at`, `pausa_next_day`, `pausa_snooze_at`, `pausa_last_day`.
- Hay que instalar la isla antes que Pausa (Pausa recibe el permiso al instalarse).

### Propuesta original

Añadir a dinamic island una entrada pública, por ejemplo un `BroadcastReceiver` exportado y protegido por un permiso propio. La otra app le manda un `Intent` con los datos y el receptor monta un `IslandNotif` y llama a `MediaListenerService.instance?.controller?.postNotification(...)`.

1. **Permiso:** en el `AndroidManifest.xml` de dinamic island, un permiso nuevo:
   ```
   <permission android:name="com.dinamicisland.app.permission.POST_ISLAND" android:protectionLevel="signature"/>
   ```
   - `signature` solo vale si las dos apps se firman con la misma clave.
   - Si no, usar `normal` y comprobar el paquete que lo manda.
2. **Receptor:** acción `com.dinamicisland.app.action.POST`. Extras propuestos: `title`, `text`, `icon` (Bitmap pequeño o recurso), `color` (Int), `duration_ms`, `key` (para actualizar la misma), `tap` (PendingIntent).
3. **Otra app:** se declara `<uses-permission>` y `<queries><package android:name="com.dinamicisland.app"/></queries>`, y se envía el Intent con `setPackage("com.dinamicisland.app")`.
4. **Tarjeta propia (opcional):** como las de FotMob o el tiempo, añadiendo un campo nuevo a `IslandNotif` y su vista en `IslandView` (seguir el patrón de `wx`/`fillWeather`).

### Reglas para no romper nada

- No cambies `applicationId` (`com.dinamicisland.app`), la firma, ni los nombres de los ajustes guardados.
- No quites ni renombres `MediaListenerService`: el sistema lo tiene enlazado como servicio de notificaciones. Si cambia de nombre, el usuario tiene que volver a dar el permiso.
- Cualquier entrada nueva desde fuera debe pasar por `postNotification`, que ya respeta los modos, las apps excluidas, «Pantalla apagada», etc. No añadas ventanas propias.
- El estado de la isla se toca solo en el hilo principal.
- Pasa todos los tests antes de entregar y añade uno para lo nuevo.

---

## 5. Historial corto de versiones

| Versión | Cambios |
|---|---|
| 1.x | Isla de Spotify con letra, ajustes de tamaño, posición y color, ocultar con Spotify abierto o en pausa, contador de letras de playlists, arreglo de Clash Royale (modo juego frente a pantalla completa) |
| 1.8 | Notificaciones de FotMob en la isla |
| 1.9 | Todas las notificaciones en la isla, bolita, deslizar para quitar |
| 2.0 | Tarjetas de FotMob con las notificaciones reales, velocidad de la bolita |
| 2.1 | Pestaña Tiempo y resumen de la mañana |
| 2.2 | Arreglo: la tarjeta del tiempo salía vacía (la ventana aún no estaba puesta) |
| 2.3 | Lluvia de Meteored |
| 2.4 | Arreglo del icono «nublado de noche» |
| 2.5 | Resumen de la mañana más fiable (descarga de madrugada, reintentos, registro) |
| 2.6 | Con música, la isla desplegada no se recoge sola |
| 2.7 | Notificación fija e isla reloj (hora, día, píldora del tiempo) |
| 2.8 | Conexión con Pausa (permiso `POST_ISLAND` knownSigner): avisos de Loomy, tarjeta «Nuevo día de estudio» con sub-islas y reloj, notificaciones diarias con hora y orden de prioridad |

## 2.9 — «No molestar» con música

- `Quiet.kt`: con «No molestar» activado y música sonando (`AudioManager.isMusicActive`) no sale ninguna notificación.
  - En la isla: `onNotificationPosted` e `IslandController.postNotification` las descartan (salen el resumen del tiempo y el día de estudio).
  - En Android: se enciende una regla automática de «No molestar» propia («Música sonando», ZenPolicy: solo alarmas y multimedia, sin avisos emergentes). Se apaga 4 s después de parar la música.
- Ajuste «Silencio con música» en Notificaciones (`quiet_music`, por defecto sí). El id de la regla se guarda en `quiet_rule_id`.

## 2.10 — Arreglo de las diarias

- La del día de estudio solo se marca como hecha cuando de verdad se abre en la isla (`IslandController.pendingDailyStudy` + `onShown`). Antes se marcaba al ponerla en cola aunque luego no se viera.
- Si no se puede mostrar, se apunta el motivo en el registro y se reintenta cada 30 s (como el tiempo) y en el siguiente desbloqueo.
- Las diarias no las ocultan los modos «tranquilos» (`DAILY_IGNORES`: no molestar, hora de dormir, silencio, ahorro, avión, carga).
- `scheduleNextDaily()`: si estás usando el móvil justo a la hora, sale en ese momento.
- Registro visible en Diarias.

## 2.11 — Diarias: cambiar la hora las rearma

- Ya no hay límite de una al día: lo hecho se guarda como «día@hora» (`wx_done_slot`, `pausa_done_slot`). Si cambias la hora, vuelve a salir; al cambiarla se quita también el «Recuérdamelo» pendiente.
- El tiempo también se marca como hecho solo cuando se abre en pantalla (`pendingDailyWx`).
- No se muestran con el instalador o la pantalla de permisos delante (tapan la isla): se reintenta.
- A su hora (o al cambiarla) se apunta en el registro por qué no sale, si no sale.

## 2.12

- Al arrancar el servicio justo después de actualizar la app (menos de 3 min), las diarias esperan 30 s: la pantalla del instalador tapa la isla y la del tiempo se «mostraba» sin verse.

## 2.13

- A su hora, además del temporizador interno, salta una alarma del sistema (`DailyAlarmReceiver`, `setAndAllowWhileIdle`): el temporizador se para con el móvil en reposo.
- Al abrir la app también se comprueba si toca alguna diaria.
- Diagnóstico en el Registro: último desbloqueo detectado (`last_unlock_at`) y próxima comprobación (`daily_next_at`). Si a su hora el móvil está bloqueado, se apunta.

## 2.14

- Al desbloquear, Android aún puede decir que el móvil está bloqueado durante la animación: antes la diaria se descartaba en silencio. Ahora se espera (0,7 s y reintentos cada 0,6 s, hasta ~5 s) a que diga que está desbloqueado.

## 2.15 — Mantener activa

- En el Motorola la app se congela en segundo plano y el aviso de desbloqueo (`USER_PRESENT`) no le llega hasta que se abre: las diarias solo salían al abrir la app.
- `KeepAlive.kt`: servicio en primer plano (`specialUse`) mientras haya alguna diaria activada y el ajuste «Mantener activa» (`keep_alive`, por defecto sí) esté encendido. Usa la notificación fija (`Persistent.build`, mismo id 4242).
- `BootReceiver` lo vuelve a arrancar al reiniciar el móvil o al actualizar la app.

## 2.16

- En el móvil el aviso de desbloqueo nunca llegaba («Último desbloqueo detectado: ninguno», aunque la alarma de la hora sí saltó). Cambios:
  - El receptor se registra con `RECEIVER_EXPORTED` (son avisos protegidos del sistema) y también en `KeepAliveService`.
  - Plan B sin avisos: si a su hora el móvil está bloqueado, se mira cada 1,5 s si ya se desbloqueó (`unlockPoll`) y entonces salen. Con el móvil en reposo no gasta: el temporizador se para hasta que se enciende la pantalla.
  - El Registro dice si «Mantener activa» está funcionando y por qué vía se vio el desbloqueo (`last_unlock_at` = aviso, `last_unlock_poll_at` = comprobación).

## 2.17

- La tarjeta del día de estudio se cierra sola (cierre especial) si no la tocas en 5 s desde que se ve entera. Cada toque vuelve a contar los 5 s (`Study.touched()`, desde `IslandView.onInterceptTouchEvent`); con el reloj abierto no se cierra.

## 2.18 — El modo «Música sonando» se quita cuando dejan de cumplirse las condiciones

- El estado de la regla se guarda (`quiet_active`): antes estaba solo en memoria y, si la app se reiniciaba con la regla puesta, se quedaba puesta para siempre.
- Con la regla puesta no se ve si sigue tu «No molestar»: al revisar se quita un instante y se mira; si ya no lo tienes, se queda quitada.
- Se revisa en cada cambio de reproducción, al cambiar el filtro de «No molestar» y cada 15 s mientras está puesta (con la pantalla encendida).

## 2.19 — Cambio de canción más fluido

- Si la nueva canción llega sin portada (Spotify manda la portada después), se mantiene la anterior hasta 2,5 s y la portada pasa directamente de una a otra, sin el fogonazo del degradado.
- Entre dos canciones Spotify pausa un instante: durante 2,5 s tras cambiar de canción no se oculta la isla por «En pausa» (`SKIP_GRACE_MS`).
- Desplegada: título y artista cambian con un fundido (sale hacia arriba, entra desde abajo) y la barra vuelve al inicio deslizándose (420 ms).

## 2.20 — Solo lo que llega con el móvil desbloqueado, sin respuestas propias ni amagos

- `Incoming.kt` decide si una notificación es nueva. Con `MessagingStyle` se guía por cada mensaje (hora y texto): si el último es tuyo (remitente vacío o tu propia persona) no sale, y uno ya visto tampoco aunque la app lo publique otra vez.
- Las que llegan con el móvil bloqueado se apuntan pero no salen, ni al desbloquear. Las diarias (tiempo y estudio) siguen saliendo al desbloquear.
- Amagos corregidos (los tres primeros, reproducidos en `FalseStartTest`):
  - Al apagar la pantalla con una notificación puesta, volvía a salir al encenderla. Ahora se olvida.
  - Al cerrarse la sesión de Spotify se cerraba también la notificación que se estaba abriendo.
  - Spotify pasa un instante por «cargando»: la isla de música espera 0,5 s sonando de verdad (`MUSIC_SETTLE_MS`) antes de abrirse.
  - La misma notificación publicada otra vez mientras se abre cortaba la animación: ahora el cambio espera a que termine (`applyUpdate`).
  - La ventana que detecta la pantalla completa está siempre puesta: antes se creaba al abrir la isla y avisaba tarde.
- Si la isla se cierra a menos de 1,2 s de abrirse, el motivo queda en Diarias > Registro («⚠ La isla se cerró nada más abrirse»).

## 2.21 — La isla de música coge siempre el color de la portada

- `updateColors()` comparaba con la clave de la canción anterior (se llama antes de actualizar `trackKey`) y descartaba el color si la portada llegaba en el primer aviso: se quedaba el genérico o el de la canción previa. Ahora comprueba que la portada siga siendo la misma. Prueba: `SongColorTest`.
- El color se calcula en su propio hilo (`colorIo`): antes hacía cola detrás de la búsqueda de la letra por internet.

## 2.22 — Pantallas de la app rediseñadas

- `Palette.kt`: azul noche y celeste. Con música, el acento sale de la portada (`coverAccent()`), aclarado lo justo para que se lea (`readable()`, prueba `coverColorsReadable`).
- `GlassBar.kt`: barra inferior flotante semitransparente con desenfoque (Android 12+) y lente en los bordes (Android 13+; si no compila, queda solo el desenfoque). En Android 11 es casi opaca. Las capturas de las pruebas usan un desenfoque por software; `glassHardware` prueba el de verdad.
- Letra Rubik (licencia OFL) e iconos propios `g_*.xml` en lugar de emojis. La isla flotante no ha cambiado.
- La vista previa enseña la canción que suena, con su portada; sin música, una de ejemplo.
- Apps excluidas y Modos están dentro de Isla > «Cuándo se muestra».

## 2.23 — Barra sin halo al pulsar y previsión al día

- La onda de Android de cada pestaña medía el alto entero de la barra (64 dp) y la marca 52 dp: asomaba como un halo. Ahora el icono se encoge al pulsar (`pressAnimator`) y con teclado hay un borde del tamaño de la marca (`focusRing`). Prueba: `BarPressTest`.
- La pestaña Tiempo enseñaba la última previsión guardada aunque fuera de hace horas, con «Ahora» en una hora pasada. Si tiene más de 30 min (`Weather.stale`) se descarga otra al abrir la pestaña.

## 2.24 — Temas

- Isla > Aspecto > Tema: Noche (el de siempre), Bosque, Ciruela, Marino, Gris y Claro. Se guarda en `app_theme` con el `id` de `Palette.ALL`, que no se debe cambiar.
- `Palette` es ahora una clase y `MainActivity.pal` el tema puesto. Cambiarlo no reinicia la pantalla: `applyTheme` rehace la barra y la pestaña, y `chooseTheme` funde una foto de la anterior sobre la nueva.
- Cada tema tiene su estilo en `themes.xml` (arranque, cursor, ventanas emergentes). Si se toca un color hay que cambiarlo en los dos sitios.
- En Claro, `WeatherIconView.onLight` oscurece las nubes. La isla flotante no cambia con el tema: es negra o del color de la portada.
- Pruebas en `ScreenshotTest`: `themes`, `coverColorsReadable` (contraste en los seis temas) y `weatherOnLight`.

## 2.25 — Ajustar el momento de la letra

- Con la isla abierta y la letra a la vista hay un botón pequeño de reloj. Despliega debajo una píldora (`syncPill`, una `SubPill` como las de estudio) con − y +: cada toque atrasa o adelanta la letra 0,25 s, hasta 10 s.
- El ajuste se guarda por canción (título completo y artista) en las preferencias `lyrics_offset` (`LyricsStore.offset`). Solo mueve la letra (`lyrPos` en `IslandView.tick`), no la barra ni la canción.
- La píldora se recoge con la isla, al ocultar la letra o si la canción siguiente no tiene. `SubPill.reopen` la abre a medio cierre sin saltos.
- Prueba: `LyricsSyncTest`.

## 2.26 — El tiempo de la mañana ya no se queda en la bolita

- Cualquier toque fuera de la isla quitaba la tarjeta del tiempo, incluso mientras era una bolita. Al desbloquear se toca la pantalla enseguida, así que se cerraba y entraba la siguiente. Ahora las diarias no se quitan tocando fuera (solo deslizando, o a los 9 s la del tiempo) y ninguna notificación se quita mientras se está abriendo.
- Una diaria se da por mostrada al terminar de abrirse (`onShown` en el `done` de la animación), no al salir la bolita. Si se cierra antes, se apunta en el Registro y se reintenta a los 30 s (`retryDaily`); si se apaga la pantalla, sale en el siguiente desbloqueo.
- Prueba: `MorningTouchTest`.

## 2.27 — Letra animada

- Con la isla abierta, la letra entra palabra a palabra sobre un fondo vivo con los colores de la portada (`LyricStage.kt`). Un botón en la esquina vuelve a la lista de frases y se recuerda (`lyrics_stage`); también está en Música → «Letra animada».
- `LyricThemes.kt` prepara la canción (`StagePlan`): reparte el tiempo de cada frase entre sus palabras (LRCLIB solo da el de la frase, así que es aproximado), cambia de escena cada dos frases y vuelve al disco girando si no hay letra. El reparto cambia cada vez que suena una canción.
- Escenas: disco, luces, diagonal, puntos, horizonte y burbujas. Lo cantado muy deprisa va siempre en burbujas, con la frase entera, porque palabra a palabra no se leería.
- Según las palabras de la frase salen corazones, lágrimas, lluvia, luna y estrellas, fuego, sol, olas, nieve o notas. Es una lista de palabras en español e inglés; el idioma se decide con toda la canción («sea» no es el mar en español).
- No tiene reloj propio: avanza con `IslandView.tick`, solo con la isla abierta y sonando. En pausa se queda quieta. El ajuste de tiempo de cada canción también le afecta.

## 2.28 — Palabras de la letra animada

- Palabras con varios sentidos (`LyricThemes.esAfter`): «quiero» solo tras «te», «mañana» tras «la», «día» tras «de», «llama» tras «la» o «una» y «llamas» tras «las» o «en». «Días», «blue» y «blues» no sacan nada.
- `norm` conserva la ñ: «soñar» saca la luna y «sonar» no.
- El idioma se decide frase a frase; si no está claro, vale el de toda la canción.

## 2.29 — Seis efectos más y un solo idioma

- Efectos nuevos en la letra animada: corazón roto, flores, viento, ciudad, reloj y fiesta (`LyricTheme` BROKEN, FLOWERS, WIND, CITY, CLOCK, PARTY).
- Ya no se mira el idioma (lo pidió el usuario): una sola lista `LyricThemes.words` con español e inglés para todas las canciones. Sustituye a lo dicho en 2.27 y 2.28.
- «Sea» y «seas» solo son el mar tras «the», «deep», «open», «by», «my», «seven» o «high», porque en español («lo que sea») significan otra cosa. La lista de palabras condicionadas es `LyricThemes.after`.

## 2.30 — Tiempos reales de cada palabra

- LRCLIB sí da el momento de cada palabra en muchas canciones: `hasWordSync` y el campo `lyricsfile` (YAML). `LyricsFile.toLrc` lo pasa a LRC con `<mm:ss.mmm>` delante de cada palabra, y así se guarda en el móvil.
- `LrcLib.lookup` prefiere la ficha con tiempos por palabra: la exacta, luego título y artista, y luego solo título si la letra coincide al 80 %. Nunca con más de 2 s de diferencia de duración.
- Las letras ya guardadas se vuelven a buscar una vez al sonar (`LyricsStore.stale`) y, si no los tienen, otra vez al mes.
- Sin tiempos reales se reparten por sílabas (`LrcParser.estimate`) y la letra animada junta las palabras en grupos de hasta 3.
- Descartado: escuchar lo que suena en Spotify para sacar los tiempos; sus normas no lo permiten.

## 2.31 — Diez formas más y un probador

- Al usuario las cinco escenas se le hacían repetitivas. Nuevas en `LyricScenes.kt`: máquina, túnel, carrusel, neón, cartel, aeropuerto, líquido, piezas, foco y cintas. Son 15 (`Scene.lyric`), más el disco.
- `StagePlan` reparte como una baraja: no repite ninguna hasta que han salido todas. Las frases de 3,5 s o más cambian de escena cada una; las cortas, cada dos.
- Lo cantado muy deprisa usa una de las que enseñan la frase entera (`Scene.whole`).
- Música → «Probar las formas» (pantalla 11): toca una para verla o «Verlas todas seguidas», con los colores de lo que suena.
- Para añadir otra: un valor en `Scene`, su fondo en `moreBackground` y su texto en `moreText`. El probador la recoge solo.

## 2.32 — Seis dibujos más

- `LyricProps.kt`: pistola, coche, caballo, reloj de oro, cigarro y banderas. Palabras en `LyricThemes`, países en `LyricFlags`.
- Las banderas (`drawable-nodpi/flag_*.webp`) salen de flag-icons, licencia MIT: `docs/LICENCIA-banderas.txt`.
- Cintas se quitó del todo a petición del usuario: tapaba el fondo y los dibujos. Quedan 14 formas.
- El coche es un deportivo amarillo que llega de frente. El usuario lo eligió frente a un 4x4, que está en el historial de la rama `dibujos-letra`.

## 2.33 — Corazones rojos

- «cora» también saca corazones. Los corazones, enteros y rotos, son siempre rojos y no del color de la portada.

## Pendiente de aprobar (sería la 2.34) — Ocho dibujos de fiesta

Rama `dibujos-fiesta`. Salen de contar las palabras de 52 canciones de una playlist del usuario.

- Dinero, bola de discoteca, vaso ancho de whisky (alcohol y marcas; el usuario lo pidió así, en lugar de una copa de balón), champán (botella y copa), luz del cielo, cámara, diablo y diamantes. Están en `LyricPropsParty.kt`, dibujados en código: sin fotos ni logos.
- Una frase con «botella» y «champán» saca el champán. «bebe» no está en la lista porque sin tilde es igual que «bebé».
- «shot(s)» solo saca el vaso con palabras claras delante, porque también es disparo.
- «hielo» sigue siendo nieve; «infierno» pasa del fuego al diablo y «discoteca» de la música a la bola.
