# Sonora — guía para Claude Code

Reproductor de música local para Android (estilo Spotify), hecho por Saul Pichardo. Responde en español.

## Stack
- Kotlin 2.1, Jetpack Compose (Material 3, BOM 2024.12.01), minSdk 26, targetSdk 35
- Media3 1.5.1 (ExoPlayer + MediaLibraryService), Coil 2.7, Palette
- AGP 8.7.3, Gradle 8.11.1, Java 17
- Sin base de datos: la biblioteca, playlists, estadísticas y cambios manuales se guardan en JSON en `filesDir`

## Compilar
- No hay Gradle wrapper. Se compila con Gradle 8.11.1 instalado: `gradle assembleRelease` (o `assembleDebug`).
- GitHub Actions (`.github/workflows/build-apk.yml`) compila en cada push a `main` y publica `Sonora.apk` en el release `ultima-version`. Si falla, el paso "Mostrar errores" deja los errores como anotaciones.
- El APK se firma con `app/sonora.keystore` (contraseña `android`, alias `sonora`) para que las actualizaciones se instalen encima. No cambiarla sin avisar: obliga a desinstalar.

## Estructura (`app/src/main/java/com/saulpichardo/sonora/`)
- `MainActivity.kt` — arranque, tema, `onResume` → busca música nueva
- `MainViewModel.kt` — estado, navegación (`Screen`, `LibSection`), playlists, control del reproductor (MediaController), Spotify, Jamendo, m3u, copia de seguridad, ícono
- `PlaybackService.kt` — `MediaLibraryService`: ExoPlayer, ecualizador, volumen nivelado (DynamicsProcessing), fundido, temporizador, conteo de reproducciones, widget, Android Auto
- `Engine.kt` — ajustes de sonido compartidos (StateFlows) entre app y servicio
- `SonoraWidget.kt` — widget de pantalla de inicio
- `data/Models.kt` — `Track`, `Album`, `Artist`, `Playlist`, `LibraryState` (agrupa álbumes/artistas), `SCAN_VERSION`
- `data/LibraryRepository.kt` — escaneo SAF de carpetas + carpeta local de descargas, etiquetas con MediaMetadataRetriever, carátulas, `.lrc`, JSON
- `data/Stats.kt` — historial y conteo de reproducciones
- `data/Extras.kt` — red, letras `.lrc`, Spotify (importar playlists), Jamendo, m3u, copia de seguridad
- `data/Podcasts.kt` — modelos de podcast/episodio, búsqueda en Apple Podcasts, lectura de RSS, guardado (`podcasts.json`, `podcast_state.json`)
- `PodcastManager.kt` — suscripciones, progreso por episodio, descargas (lo crea `MainViewModel` como `vm.podcasts`)
- `ui/` — `App.kt` (pestañas Inicio/Buscar/Podcasts/Biblioteca/Descargar, hojas y diálogos), `Home.kt`, `Screens.kt`, `PodcastScreens.kt`, `Player.kt`, `Settings.kt`, `Components.kt`, `Theme.kt`
- Los episodios usan ids `pod:…` (`isEpisodeId`) y se convierten en `Track` con `Episode.toTrack`; no cuentan en las estadísticas y `pruneQueue` no los quita de la cola.

## Reglas importantes
- Si cambias cómo se leen las etiquetas o carátulas, sube `SCAN_VERSION` en `Models.kt` para que se vuelva a leer la biblioteca.
- Un `Track.id` es la URI del archivo; los ids de MediaItem también lo son.
- La app nunca descarga música protegida: solo archivos del usuario y Jamendo (licencia libre). No integrar descargadores de Spotify/YouTube.
- Textos de la interfaz en español.
