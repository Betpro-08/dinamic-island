# dinamic island

App Android que dibuja una isla dinámica sobre la cámara del móvil (hecha para un Motorola Edge 70 Fusion).

![Isla compacta](docs/island_compact_lyrics.png)
![Isla expandida](docs/island_expanded.png)

## Qué hace

- **Música (Spotify):** portada en un círculo y la letra sincronizada línea a línea (LRCLIB). Al tocarla se despliega con más letra, barra de progreso y botones. El color sale de la portada.
- **Notificaciones en la isla:** las notificaciones de las apps elegidas salen como isla, con transición de bolita. Tarjetas propias para FotMob (gol, roja, penalti fallado, descanso…).
- **Tiempo:** previsión de Open-Meteo y lluvia de Meteored (con API key propia, guardada solo en el móvil). Resumen por la mañana al desbloquear.
- **Reloj:** desde una notificación fija se saca la isla sin abrir la app; sin música enseña la hora, el día y el tiempo.
- **Modos del móvil:** decide en qué modos (juego, no molestar, pantalla completa…) se muestra.
- Deslizar la isla a un lado la quita.

## Código

Kotlin, vistas hechas por código, sin dependencias de AndroidX en tiempo de ejecución.

| Archivo | Qué hay |
|---|---|
| `IslandView.kt` | La isla: capas (compacta, expandida, notificación), morph con bolita, reloj |
| `IslandController.kt` | Ventana superpuesta, reglas de cuándo se ve, cola de notificaciones |
| `MediaListenerService.kt` | Servicio de notificaciones: Spotify, notificaciones de otras apps, resumen del tiempo |
| `Fotmob.kt` | Lector de notificaciones de FotMob y escudos |
| `Weather.kt`, `Meteored.kt`, `Morning.kt` | Tiempo, lluvia de Meteored y resumen de la mañana |
| `Persistent.kt` | Notificación fija que saca la isla |
| `MainActivity.kt` | Ajustes |

Para que otra app mande algo a la isla, el punto de entrada es `IslandController.postNotification(IslandNotif)`.

## Compilar

Requisitos: JDK 17, Android SDK 35.

```
gradle testReleaseUnitTest assembleRelease
```

El APK queda en `app/build/outputs/apk/release/`. La clave de firma no está en el repositorio: si existe `keystore.properties` en la raíz (con `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) se usa; si no, se firma con la clave de depuración.
