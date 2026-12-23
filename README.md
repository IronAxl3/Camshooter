# CamShooter MVP (Android - Kotlin)

Prototipo funcional de shooter con camara en tiempo real y multijugador en red local (costo cero, sin servidores externos).

## Generar el APK sin instalar Android Studio (GitHub Actions)
1. Crea un repositorio nuevo en GitHub (publico o privado).
2. Sube el contenido de esta carpeta `CamShooterMVP/` (asegurandote de incluir la carpeta oculta `.github/workflows/build-apk.yml`).
3. Ve a la pestana **Actions** de tu repositorio -> abre el workflow **Build Android APK**.
4. Cuando termine en verde (~2-3 minutos), descarga el archivo **CamShooterMVP-debug-apk** en la seccion **Artifacts** y descomprime `app-debug.apk`.
5. Pasa `app-debug.apk` a ambos celulares Android e instalalo (habilitando "Instalar apps desconocidas" si Android lo pide).
