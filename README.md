# Sonora 🎧

Reproductor de música para Android, minimalista y con estilo tipo Spotify. Eliges la carpeta donde guardas tu música y la app la organiza sola por álbumes. Funciona sin internet.

## Funciones

**Biblioteca**
- Eliges una o varias carpetas y Sonora encuentra la música (también en subcarpetas) y detecta canciones nuevas cada vez que la abres.
- Inicio estilo Spotify: accesos rápidos, escuchadas recientemente, más escuchadas, recién añadidas y mixes automáticos (Mix aleatorio, Mix de tu artista favorito, Sin escuchar, Favoritas del mes).
- **Tu año en Sonora**: minutos escuchados, top artistas y top canciones.
- Tu biblioteca con Playlists, Álbumes, Canciones y Artistas, y orden por nombre, artista, año, recientes, duración o más escuchadas.
- Carátula propia por canción (incrustada, `cancion.jpg` o `cover.jpg`); las canciones sin álbum se muestran como sencillos.
- Editar título, artista, álbum y carátula desde la app (sin tocar el archivo original).

**Reproducción**
- Ecualizador con estilos (Bajos, Vocal, Rock, Urbano, Acústico) y ajuste por banda.
- Fundido entre canciones, volumen nivelado (Android 9+), velocidad de 0.5x a 2x y temporizador para dormir.
- **Letra sincronizada** con archivos `.lrc` del mismo nombre que la canción.
- Colores dinámicos tomados de la carátula, gestos (desliza el mini reproductor para cambiar de canción, baja la pantalla de reproducción para cerrarla).
- Controles en la notificación, pantalla de bloqueo, audífonos Bluetooth, **widget** de pantalla de inicio y **Android Auto**.

**Playlists e integraciones**
- Crear, renombrar, reordenar, exportar e importar playlists `.m3u`. Incluye **Tus me gusta** (♥).
- **Importar playlists de Spotify** con tus canciones locales (necesita tus claves gratis de developer.spotify.com).
- **Descargar música libre de Jamendo** directo a tu biblioteca (necesita un Client ID gratis de devportal.jamendo.com).
- **Copia de seguridad** de playlists, estadísticas y cambios.
- Tema oscuro/claro y 4 íconos de app a elegir.

## Cómo conseguir el APK (sin instalar nada en tu PC)

1. Crea un repositorio nuevo en GitHub (por ejemplo `Sonora`).
2. Sube **todo el contenido** de esta carpeta (incluida la carpeta oculta `.github`).
   - Desde la web: *Add file → Upload files* y arrastra todo. Si la carpeta `.github` no se sube al arrastrar, créala a mano: *Add file → Create new file* y escribe `.github/workflows/build-apk.yml`, y pega el contenido del archivo.
   - Con git: `git init`, `git add .`, `git commit -m "Sonora"`, `git branch -M main`, `git remote add origin https://github.com/TU_USUARIO/Sonora.git`, `git push -u origin main`.
3. Ve a la pestaña **Actions** del repositorio. Verás "Compilar APK" ejecutándose (tarda unos 5–8 minutos la primera vez).
4. Cuando termine con ✅, entra a **Releases** (columna derecha de la página del repo) → **Sonora — última versión** → descarga **Sonora.apk** desde tu teléfono.
5. Ábrelo y permite "instalar apps de fuentes desconocidas" si Android te lo pide.

Cada vez que hagas un cambio y lo subas a `main`, GitHub genera un APK nuevo automáticamente y lo puedes instalar encima del anterior sin perder tu biblioteca ni tus playlists.

## Primer uso

1. Abre Sonora y toca **Elegir carpeta de música**.
2. Navega hasta tu carpeta (por ejemplo `Music` o `Música`) y toca **Usar esta carpeta → Permitir**.
3. Espera a que termine de leer las canciones. Listo.

Para agregar más carpetas, actualizar o quitar una, toca el ícono de biblioteca 📚 arriba a la derecha.

## Abrirlo en Android Studio (opcional)

Abre la carpeta del proyecto con Android Studio (Ladybug o más reciente), espera a que sincronice Gradle y dale a ▶️ con tu teléfono conectado.

## Estructura

```
app/src/main/java/com/saulpichardo/sonora/
├── MainActivity.kt        → arranque y tema
├── MainViewModel.kt       → estado, navegación, playlists y control del reproductor
├── PlaybackService.kt     → reproducción en segundo plano (Media3 / ExoPlayer)
├── data/
│   ├── Models.kt          → Canción, Álbum, Playlist
│   └── LibraryRepository.kt → escaneo de carpetas, etiquetas, portadas y guardado
└── ui/
    ├── App.kt             → pestañas, menús y diálogos
    ├── Screens.kt         → Álbumes, Canciones, Playlists, Buscar y detalles
    ├── Player.kt          → mini reproductor y pantalla de reproducción
    ├── Components.kt      → portadas, filas, encabezados
    └── Theme.kt           → colores del tema claro y oscuro
```

## Notas

- La llave `app/sonora.keystore` sirve para firmar el APK y que las actualizaciones se instalen encima. Es de uso personal; si algún día la publicas en Google Play, crea tu propia llave privada y no la subas al repositorio.
- Hecho con Kotlin, Jetpack Compose (Material 3), Media3 y Coil.
