# Fractal Space 0.8.0 — world-space geometry and local-player collision

## Почему версия отличается от 0.7.x

0.7.x рисовала fullscreen-проход и не меняла реальную геометрию мира. В 0.8.0 этот путь заменён конечным world-space implicit Mandelbulb volume.

## Основные изменения

- Объём имеет мировой центр, ориентацию и физический масштаб; он не перемещается вслед за камерой.
- Fractal Anchor служит триггером/ручкой. При пересечении игроком создаётся объём перед якорем в направлении взгляда.
- Raymarcher ограничивает работу мировой bounding sphere и записывает глубину в основной framebuffer Minecraft.
- Добавлен EGL depth test с синтетическим непрозрачным препятствием для проверки корректной окклюзии.
- Добавлен второй EGL проход с камерой внутри заполненного множества для проверки внутреннего raymarch path.
- `EntityMoveMixin` перенаправляет перемещение локального игрока через CPU capsule collision solver.
- Solver использует семь высотных сечений, шестнадцать угловых проб, hard step cap, endpoint inspection, bisection, recovery и tangent slide.
- При неудаче recovery движение полностью блокируется (fail closed).
- После удаления anchor/смены измерения/закрытия мира объём и collision state очищаются.
- Размер world-space объекта изменяется от 0.25× до 4×.
- Архив содержит Arch Linux build/run/test scripts и русскую инструкцию.

## Проверки в подготовительной среде

- Java core tests: world frame, anchor placement, capsule sweep, no-tunnelling на тестовой траектории, normal, tangent slide, reverse exit — PASS.
- EGL/Mesa: исходные проектные GLSL vertex/fragment shaders компилируются и линкуются — PASS.
- Depth test: синтетический непрозрачный foreground blocker остаётся перед fractal pixels — PASS.
- Внутренний raymarch smoke test: камера начинается в точке, которую CPU классифицирует как non-escaped, и луч доходит до внутренней escape-boundary — PASS.
- Статический validator Fabric resources, descriptor, mixin, registry keys, lifecycle, collision hook и Arch scripts — PASS.
- Исторические core tests 0.1–0.4 — PASS.

EGL-рендер использует Mesa software OpenGL и не заменяет запуск Minecraft на целевом компьютере. Fabric Gradle build и игровой запуск здесь не выполнялись.

## Известные границы

- Не бесконечное рекурсивное измерение и не 1000³ предвычисленный мир.
- Live GPU renderer ещё использует float; perturbation/reference orbit из 0.5 не подключён.
- Коллизия является приближённой дискретной capsule-vs-field проверкой, а DE не является точной SDF.
- Гравитация остаётся обычной мировой гравитацией.
- Нет server-side collision/multiplayer synchronization.
- Fabric Gradle build и Minecraft runtime требуют проверки на Arch Linux пользователя.
