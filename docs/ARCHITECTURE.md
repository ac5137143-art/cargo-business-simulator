# Архитектура Cargo Business Simulator

## Почему такой стек

| Требование | Решение |
|---|---|
| Реальная физика грузов (контакты, трение, ремни) | Rust + Rapier3D 0.30 (impulse solver, trimesh terrain, contact force events) |
| Стабильно на Android среднего класса | Один поток физики 120 Гц с фиксированным шагом, trimesh-террейн, до ~100 тел |
| Мобильный рендер | Java + OpenGL ES 3.0 (`GLSurfaceView`), простые шейдеры, без тяжёлых движков |
| Сборка без Android Studio и без локального SDK | GitHub Actions (ubuntu-latest): rust + NDK + aapt2/javac/d8/apksigner |
| Большой мир | Генерация по функции координат + подгрузка участка 1000×1000 м вокруг машины |

Почему не Unity/Godot: в окружении нет SDK/лицензий/GPU-пайплайна, размер и время сборки неконтролируемы. Почему не «своя физика»: нужна устойчивая физика контактов и связей; Rapier — проверенный solver, собирается под `aarch64-linux-android`.

## Слои

```
core/ (cbs-core, Rust)
  terrain.rs  — участок мира 1000×1000 м (251×251 высот), trimesh-коллайдер; include! world_map.rs
  world_map.rs— процедурный мир: 12 узлов, 17 извилистых дорог, горы, озёра, реки, биомы, лес
  stream.rs   — подгрузка следующего участка в фоновом потоке, устойчивость машины
  vehicle.rs  — пикап: 1 динамическое тело + raycast-подвеска и шины
  forklift.rs — погрузчик (вилы, захват) с собственной кинематикой
  cargo.rs    — типы грузов, прочность, повреждения
  straps.rs   — физические ремни (пружина+демпфер, разрыв по усилию)
  crane.rs    — состояния кран-балки
  world.rs    — мир: шаг 120 Гц, заказы (dest_idx, job_ms), деньги, урон, буфер рендера
  render.rs   — контракт рендера: fillObjects, hud, truckPose, terrainInfo/Heights
  jni.rs      — JNI-мост (фича `android`); include! stream.rs, forklift.rs

android/ (Java)
  Native.java       — native-методы
  MainActivity.java — HUD, кнопки, клавиши ТВ-пульта, слоты, качество, байк, земляные работы
  GameSurface.java  — GLSurfaceView, ввод, свайп камеры, настройки EGL (MSAA 4x)
  SceneRenderer.java— GLES3-рендер, камера, меши, шейдеры, стрим-подгрузка, дорожная текстура
  Scenery.java      — лес и объекты (инстансинг, атлас)
  Extras.java       — миникарта по реальным дорогам, аналоговый руль, вид из кабины
  Career.java       — режимы слота: топливо, износ, ремонт, блокировки после аварии
  Bike.java         — спортбайк (аркадная физика, скорость, спидометр)
  Mesh.java         — VBO/EBO/VAO

scripts/
  build_assets.py   — процедурные .cbt-модели (машина, грузы, байк, дерево) и атлас
  make_models.py / make_bike.py — описание геометрии
  build_apk.sh      — aapt2 → javac → d8 → zip → zipalign → apksigner
```

## Контракт рендера

`Native.fillObjects(float[])` возвращает количество объектов; на объект 14 float:
`pos(3), quat(4, xyzw), scale(3), color(3), shape(1)`; `shape`: 0 — единичный куб (±0.5), 1 — цилиндр по Y (диаметр 1, высота 1). Террейн отдельно: `terrainInfo` + `terrainHeights`, меш строится в Java.

`Native.hud(float[16])`: `[0]` скорость км/ч, `[1]` грузов, `[2]` ремней, `[3]` средний урон,
`[4]` деньги, `[5]` натяжение, `[6]` кран занят, `[7]` заказ выполнен, `[8]` ящиков в кузове,
`[9]` последняя выплата, `[10]` таймер сообщения, `[11]` руль, `[12]` индекс точки заказа,
`[13]` остаток лимита времени, `[14]` дистанция до точки, `[15]` направление на точку (0..7).

## Сборка

GitHub Actions: `.github/workflows/build.yml`
1. `cargo test --features android` (host) — физические тесты.
2. `cargo build --target aarch64-linux-android --features android` (и armv7) через NDK clang.
3. `scripts/build_apk.sh`: `python3 scripts/build_assets.py` → aapt2 link → javac → d8 →
   zip (classes.dex + libcbs.so + assets) → zipalign → apksigner.
4. APK публикуется в Release `latest`.

При падении CI лог коммитится в ветку `ci-logs` (чтобы читать ошибки без доступа к логам Actions).
