# CamShooter MVP v0.3.0 (Táctico — Detección Humana Real)

Shooter móvil para **Android** en el mundo real (estilo *laser tag* digital sin hardware externo ni servidores en la nube). La cámara trasera muestra el entorno real a pantalla completa sin siluetas ni cajas; la detección anatómica local (**ML Kit Pose Detection**) y la red local (**Ktor WebSockets**) corren en el dispositivo del Host.

## Novedades en v0.3.0
- **Identidad visual táctica de alto contraste:** paleta `#0A0D10` / `#11161C`, tipografía monoespaciada, bordes geométricos de `1.dp`, sombras en HUD y retículas con contorno oscuro legibles al aire libre.
- **Armas renovadas y diferenciadas:**
  - Nombres limpios: **Pistola**, **Escopeta**, **Subfusil**, **Rifle**.
  - Íconos vectoriales propios listos para sustituir por PNGs.
  - **Munición persistente por arma** validada en el Host autoritativo (`WeaponLoadout`), con tiempo de cambio de `300 ms` (cambiar de arma ya no rellena el cargador).
  - **Escopeta multi-perdigón** (8 perdigones distribuidos en espiral dentro del cono).
  - **Subfusil automático con *bloom* progresivo** que se cierra al soltar el gatillo.
  - **Rifle con Zoom ADS** (`1.0x` ↔ `2.2x` y mira telescópica con *mil-dots*).
- **Feedback táctico mejorado:**
  - Audio con **SoundPool** (10 efectos `.wav` sintetizados y libres de derechos en `res/raw/`, con respaldo automático a `ToneGenerator` si algún archivo falta).
  - Retroceso (*recoil*) animado en la retícula, indicador flotante de daño (`-42`, `CABEZA -84`, `-55 ×5`) y **viñeta perimetral roja** al recibir impacto.
- **Controles físicos por botones de volumen** durante la partida activa (sin mostrar la barra de volumen de Android).
- **Flujo completo de partida:** protección de reaparición de `2 s`, estadísticas (`kills`, `deaths`, `headshots`, `shotsFired`, `shotsHit`), reglas configurables por el Host (5/10/15 bajas y tiempo opcional OFF/3m/5m/10m) y pantalla de resultados con **Revancha rápida**.

## Arsenal

| Arma | Daño | Cadencia | Cargador | Recarga | Comportamiento especial |
|---|---:|---:|---:|---:|---|
| **Pistola** | 25 | 300 ms | 12 | 1.1 s | Semiautomática, precisa y estable |
| **Escopeta** | 11 × perdigón | 900 ms | 6 | 2.1 s | 8 perdigones en cono + bonus de cercanía |
| **Subfusil** | 14 | 110 ms | 30 | 1.6 s | Automática con *bloom* progresivo |
| **Rifle** | 42 | 480 ms | 20 | 1.85 s | Imprecisa desde cadera; ADS `2.2x` preciso |

## Controles durante la partida
- **Táctiles:** botón `FIRE` (mantener pulsado para ráfaga en **Subfusil**), `RECARGAR`, `ADS 1.0x / 2.2x` (solo **Rifle**) y barra inferior de selección de armas.
- **Botones físicos:**
  - **`VOL+`:** Dispara (en **Subfusil** mantiene fuego automático mientras se presiona y se detiene al soltar).
  - **`VOL-`:** Alterna Zoom ADS cuando tienes el **Rifle** con balas; en cualquier otro caso (o Rifle vacío) recarga el arma.

## Personalizar íconos de armas (`res/drawable/`)
Los íconos base son vectores en `app/src/main/res/drawable/`:
- `ic_weapon_pistol.xml`
- `ic_weapon_shotgun.xml`
- `ic_weapon_smg.xml`
- `ic_weapon_rifle.xml`

Para reemplazar uno por tu propio `.png` (por ejemplo desde VS Code en Linux Mint):
1. Copia tu imagen en `app/src/main/res/drawable/` con el **mismo nombre en minúsculas** (ej. `ic_weapon_rifle.png`, recomendado fondo transparente y proporción 2:1, ej. `256×128`).
2. **Elimina** el archivo `.xml` correspondiente (ej. `ic_weapon_rifle.xml`) para evitar error de recurso duplicado.
3. No hace falta cambiar código Kotlin: la app no aplica tinte a los íconos, así que los PNG a color se muestran tal cual.

## Personalizar sonidos (`res/raw/`)
Los efectos base están en `app/src/main/res/raw/`:
- `sfx_shot_pistol.wav`, `sfx_shot_shotgun.wav`, `sfx_shot_smg.wav`, `sfx_shot_rifle.wav`
- `sfx_reload.wav`, `sfx_empty.wav`, `sfx_switch.wav`
- `sfx_hit.wav`, `sfx_headshot.wav`, `sfx_damage.wav`

Para reemplazar un sonido:
1. Sobrescribe el archivo con tu `.wav` o `.ogg` manteniendo el **mismo nombre base en minúsculas** (si usas `.ogg`, borra el `.wav` del mismo nombre).
2. Si eliminas algún archivo de audio, la app **compila igual** y usa automáticamente el pitido de respaldo (`ToneGenerator`).
3. Para regenerar los efectos sintéticos base:
   ```bash
   python3 tools/generate_sfx.py
   ```

## Compilar APK

### GitHub Actions (sin Android Studio)
1. Haz push a `main` o `master` (o ejecuta manualmente en **Actions -> Build Android APK**).
2. Descarga el artifact `CamShooterMVP-Pose-debug-apk` y extrae `app-debug.apk`.

### Localmente en Linux Mint (si tienes Android SDK y Gradle 8.9)
```bash
ANDROID_HOME="$HOME/Android/Sdk" ~/.local/opt/gradle-8.9/bin/gradle assembleDebug --no-daemon --stacktrace
```
El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.
