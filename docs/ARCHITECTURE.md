# Архитектура Cargo Business Simulator

## Почему такой стек

| Требование | Решение |
|---|---|
| Реальная физика грузов (контакты, трение, ремни) | Rust + Rapier3D 0.30 (impulse solver, trimesh terrain, contact force events) |
| Стабильно на Android среднего класса | Один поток физики 120 Гц с фиксированным шагом, trimesh-террейн, до ~100 тел |
| Мобильный рендер | Java + OpenGL ES 3.0 (`GLSurfaceView`), простые шейдеры, без тяжёлых движков |
| Сборка без Android Studio и без локального SDK | GitHub Actions (ubuntu-latest): rust + NDK + aapt2/javac/d8/apksigner |
| Расширяемость | `core/` (физика/игра) и `android/` (рендер/UI) разделены; данные для рендера — плоский буфер |

Почему не Unity/Godot: в окружении нет SDK/лицензий/GPU-пайплайна, размер и время сборки неконтролируемы. Почему не «своя физика»: нужна устойчивая физика контактов и связей; Rapier — проверенный solver, собирается под `aarch64-linux-android`.

## Слои

```
core/ (cbs-core, Rust)
  terrain.rs  — процедурный террейн 240×240 м, trimesh-коллайдер
  vehicle.rs  — грузовик: 1 динамическое тело + raycast-подвеска и шины
  cargo.rs    — типы грузов, прочность, повреждения
  straps.rs   — физические ремни (пружина+демпфер, разрыв по усилию)
  crane.rs    — состояния кран-балки
  world.rs    — мир: шаг 120 Гц, заказы, деньги, события повреждений, буфер рендера
  jni.rs      — JNI-мост (фича `android`)

android/ (Java)
  Native.java       — native-методы
  MainActivity.java — HUD, кнопки, клавиши ТВ-пульта, сохранение денег
  GameSurface.java  — GLSurfaceView, ввод, камера
  SceneRenderer.java— GLES3-рендер, камера, меши, шейдеры
  Mesh.java         — VBO/EBO/VAO
```

## Контракт рендера

`Native.fillObjects(float[])` возвращает количество объектов; на объект 14 float:
`pos(3), quat(4, xyzw), scale(3), color(3), shape(1)`; `shape`: 0 — единичный куб (±0.5), 1 — цилиндр по Y (диаметр 1, высота 1). Террейн отдельно: `terrainInfo` + `terrainHeights`, меш строится в Java.

## Сборка

GitHub Actions: `.github/workflows/build.yml`
1. `cargo test` (host) — физические тесты.
2. `cargo build --target aarch64-linux-android --features android` через NDK clang.
3. `scripts/build_apk.sh`: aapt2 link → javac → d8 → zip (classes.dex + libcbs.so) → zipalign → apksigner.
4. APK публикуется в Release `latest`.

При падении CI лог коммитится в ветку `ci-logs` (чтобы читать ошибки без доступа к логам Actions).
