# CamShooter MVP v0.2 (Deteccion Humana Real - Sin QR de Disparo)

Prototipo funcional de shooter en Android con camara limpia como mira, deteccion anatomica local (cabeza, torso y extremidades) mediante **ML Kit Pose Detection** y multijugador en red local sin servidores externos.

## Que cambio en esta version
- **Cero QR para disparar:** apuntas directamente a la persona real. No se dibuja ninguna silueta ni caja en pantalla.
- **Zonas anatomicas reales:**
  - Cabeza: multiplicador x2 (o modo opcional **Solo Cabeza** configurable por el Host).
  - Torso: poligono hombros-caderas (con extrapolacion automatica si las caderas estan cubiertas detras de una mesa o muro).
  - Extremidades: multiplicador x0.65.
- **Identificacion sin accesorios:** automatica en 1 vs. 1; en partidas de 3 o mas jugadores, compara el color HSV muestreado en el torso con el color de polo/casaca elegido en el Lobby.
- **Sensores anti-trampa activos:** penaliza bloquear/minimizar la app, tapar el sensor de proximidad o voltear el celular boca abajo.

## Compilar APK automaticamente con GitHub Actions (sin Android Studio)
1. Sube esta carpeta a un repositorio de GitHub (incluyendo `.github/workflows/build-apk.yml`).
2. Entra a **Actions -> Build Android APK**.
3. Descarga el artifact `CamShooterMVP-Pose-debug-apk` y extrae `app-debug.apk`.
