# Сборка и запуск Fractal Space 0.8.0 на Arch Linux

Целевая версия: Minecraft Java 1.21.11, Fabric Loader 0.18.5, Fabric API 0.141.7+1.21.11, Java 21, Fabric Loom 1.14.10 и Gradle 9.2.1+.

> Arch Linux — rolling release. Не закрепляйте номер Gradle из этого документа: перед сборкой скрипт проверяет фактическую версию, установленную pacman.

## 1. Установить зависимости

```bash
sudo pacman -Syu
sudo pacman -S --needed \
  jdk21-openjdk \
  gradle \
  git \
  unzip \
  python \
  python-pillow \
  mesa \
  libglvnd \
  mesa-utils
```

Выбрать Java 21:

```bash
archlinux-java status
sudo archlinux-java set java-21-openjdk
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
```

Проверить:

```bash
java -version
javac -version
gradle --version
python --version
```

Требуется Java 21 и Gradle не ниже 9.2.1. В проекте используется Loom 1.14.10. Если `gradle --version` показывает более старую версию, обновите пакет:

```bash
sudo pacman -Syu gradle
```

## 2. Распаковать проект

Если архив лежит в `~/Downloads`:

```bash
mkdir -p "$HOME/src"
unzip "$HOME/Downloads/fractalspace-prototype-0.8.0.zip" -d "$HOME/src"
cd "$HOME/src/fractalspace-prototype"
```

Проверить корень проекта:

```bash
ls -l build.gradle settings.gradle gradle.properties
```

## 3. Прогнать быстрые тесты

```bash
./tools/run-v08-tests.sh
```

Скрипт компилирует и запускает Java self-tests для world transform и capsule collision, затем создаёт Mesa EGL context, компилирует реальный GLSL и проверяет запись depth/окклюзию синтетическим блоком. В конце выполняется статическая проверка структуры Fabric-мода.

Ожидаемая последняя строка:

```text
FRACTAL_SPACE_0_8_TESTS=PASS
```

Если нужно пропустить EGL-проверку (например, запускаете через контейнер без EGL):

```bash
SKIP_EGL_TEST=1 ./tools/run-v08-tests.sh
```

Исторические регрессии 0.1–0.4:

```bash
./tools/run-core-tests.sh
./tools/run-core-v02-tests.sh
./tools/run-core-v03-tests.sh
./tools/run-core-v04-tests.sh
```

## 4. Собрать Fabric JAR

Рекомендуемая команда проверяет Java 21 и Gradle, очищает старую сборку, запускает Gradle и проверяет выходной JAR:

```bash
./tools/build-arch.sh
```

Эквивалент:

```bash
gradle --no-daemon clean build
```

Ожидаемый файл:

```text
build/libs/fractalspace-0.8.0.jar
```

Проверить состав JAR:

```bash
ls -lh build/libs/fractalspace-0.8.0.jar
jar tf build/libs/fractalspace-0.8.0.jar | grep -E \
  'fabric.mod.json|fractalspace.mixins.json|fractalspace_volume.fsh|fractal_anchor.png'
```

Первая сборка требует подключения к Maven Fabric, Maven Central и Gradle Plugin Portal для загрузки Minecraft, mappings и зависимостей.

## 5. Запустить dev-клиент

```bash
./tools/run-client-arch.sh
```

Эквивалент:

```bash
gradle --no-daemon runClient
```

Loom создаёт отдельный каталог `run/` и не должен использовать основной игровой мир. Для запуска необходима активная графическая сессия X11 или Wayland и рабочий OpenGL-драйвер.

## 6. Установить JAR в обычный Minecraft-профиль

Сначала убедитесь, что профиль использует Minecraft 1.21.11 + Fabric Loader 0.18.5 и в той же папке `mods` установлен Fabric API 0.141.7+1.21.11.

Для стандартного лаунчера:

```bash
mkdir -p "$HOME/.minecraft/mods"
rm -f "$HOME/.minecraft/mods"/fractalspace-0.7*.jar
cp build/libs/fractalspace-0.8.0.jar "$HOME/.minecraft/mods/"
```

Для Prism Launcher откройте папку нужного экземпляра через **Folder → Minecraft** и скопируйте JAR в папку `mods` этого экземпляра. Не кладите одновременно несколько версий `fractalspace-*.jar` в один `mods`.

## 7. Первый игровой тест

1. Создайте новый одиночный мир в Creative Mode.
2. Получите якорь через `/fractal give` или творческий инвентарь → «Ингредиенты».
3. Поставьте блок в свободном месте.
4. Встаньте перед блоком, посмотрите в направлении свободного пространства и пройдите сквозь блок.
5. Клиент создаст фрактальный объём с центром примерно в 9 блоках перед якорем. Сам якорь является триггером, он не является поверхностью Mandelbulb.
6. Идите к видимой поверхности фрактала. Капсула игрока должна останавливаться у implicit-поверхности и скользить по ней при движении вдоль неё.
7. Используйте `]` для увеличения физического размера объекта и `[` для уменьшения.
8. Удалите якорь: активный объём и его коллизия должны очиститься. Повторная установка и пересечение создают новый объём.

Клавиши:

| Клавиша | Действие |
|---|---|
| `V` | Ручное включение/выключение фрактального объёма |
| `]` | Увеличить физический размер |
| `[` | Уменьшить физический размер |
| `K` | Сменить качество LOW / MEDIUM / HIGH |

## 8. Настройки для Ryzen 5 3500U + Vega 8

Начните с `LOW`. Если изображение плавное и нет артефактов, попробуйте `MEDIUM`. `HIGH` оставьте для проверки, а не включайте сразу.

Проверить, какой OpenGL renderer выбран:

```bash
glxinfo -B
```

Если `OpenGL renderer string` содержит `llvmpipe`, применяется программный рендеринг CPU, а не Vega 8. Для оценки производительности игры нужен hardware renderer Radeon/RADV или radeonsi. Mesa EGL self-test может работать на llvmpipe и не является FPS-тестом Vega 8.

## 9. Диагностика

Лог dev-клиента:

```bash
tail -n 200 run/logs/latest.log
```

Crash reports:

```bash
ls -lt run/crash-reports | head
```

Подробный лог сборки:

```bash
gradle --no-daemon clean build --stacktrace --info 2>&1 | tee build-0.8.log
```

Частые случаи:

- **`Block id not set`:** убедитесь, что проект 0.8.0, в `FractalBlocks` блок и предмет получают registry keys до создания объектов. Не копируйте старый класс из 0.7.0.
- **Нет класса/метода из Minecraft:** проверьте, что распакован именно 0.8.0 и Gradle не использует старый build cache; запустите `gradle --stop`, затем `./tools/build-arch.sh`.
- **Нет Fabric API:** добавьте Fabric API 0.141.7+1.21.11 в профиль игры.
- **Чёрный фрактал или сообщение Renderer disabled:** найдите в `run/logs/latest.log` строку `Fractal world-volume renderer disabled` и приложите полный stack trace.
- **Не видно объекта после пересечения якоря:** убедитесь, что игрок действительно пересёк AABB блока, направленное вперёд пространство не занято землёй/стеной, затем попробуйте `V` для ручного создания объёма.
- **Сильные просадки FPS:** используйте LOW, уменьшите разрешение Minecraft и проверьте `glxinfo -B`.

## 10. Ограничения 0.8

Текущая версия формирует конечный 3D Mandelbulb в мировых координатах, записывает глубину и использует приближённый capsule-vs-field collision для локального игрока. Это реальная world-space геометрия, а не fullscreen overlay.

При этом 0.8 ещё не является бесконечным фрактальным измерением: deep zoom perturbation не подключён к live shader, гравитация остаётся мировой вертикальной, метрика Minecraft вне объёма не меняется, полости не гарантированно связаны, мультиплеер не синхронизирован. Java Fabric-сборка и запуск клиента должны быть проверены на целевой Arch-машине; Mesa EGL тесты отдельно не заменяют такой запуск.
