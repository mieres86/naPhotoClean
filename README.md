# naPhotoClean (Android)

Aplicación nativa para **Android** (100 % *on-device*) diseñada para liberar espacio en el dispositivo detectando **fotos similares**, **fotos borrosas**, **capturas de pantalla** y **fotos sin personas**, permitiendo filtrar por carpetas o analizar la galería completa y enviar a la papelera de forma masiva y segura.

## Stack Técnico

- **Lenguaje y UI:** Kotlin + Jetpack Compose (Material 3)
- **Base de datos local:** Room + KSP (caché de análisis por `MediaStore ID` y `dateModified`)
- **Procesamiento en segundo plano:** Kotlin Coroutines + Flow + WorkManager
- **Acceso a galería:** `MediaStore` con *Scoped Storage* (`READ_MEDIA_IMAGES` en Android 13+ y `READ_EXTERNAL_STORAGE` en versiones anteriores) y borrado seguro mediante `MediaStore.createTrashRequest()`
- **IA / Visión local:** Google ML Kit Face Detection + Perceptual Hashing (dHash) + varianza del Laplaciano para nitidez
- **Carga de imágenes:** Coil Compose

## Estructura del Proyecto

```text
app/src/main/java/com/naphotoclean/app/
├── NaPhotoCleanApp.kt          # Application y contenedor de dependencias
├── MainActivity.kt             # Punto de entrada Jetpack Compose (Material 3)
├── data/
│   ├── local/                  # Room Database, Entities y DAOs
│   └── mediastore/             # Modelos y repositorio de MediaStore / Carpetas
├── domain/
│   └── analyzer/               # Configuración y motor de similitud, nitidez y ML Kit
├── worker/                     # WorkManager para escaneo en segundo plano
└── ui/
    └── theme/                  # Tema Material 3 (Color, Type, Theme)
scripts/
└── build_and_upload_apk.sh     # Compilación y subida automática del APK a Google Drive
```

## Compilación y Despliegue a Google Drive

```bash
# Compilar APK debug
./gradlew assembleDebug

# Compilar y subir automáticamente a Google Drive (carpeta apks/)
./scripts/build_and_upload_apk.sh debug
```

El script genera `dist/naPhotoClean-vX.Y.Z.apk` tomando la versión desde `app/build.gradle.kts` y lo sube a la carpeta de proyecto configurada en Google Drive.
