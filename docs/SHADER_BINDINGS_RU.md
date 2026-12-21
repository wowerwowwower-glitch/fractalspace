# GLSL perturbation slice — host binding notes (0.5.0)

Этот файл описывает контракт между `mandelbulb_perturbation_slice.frag`, `.fsg` и будущим Minecraft/Fabric render pass. Он не означает, что загрузчик уже реализован.

## Texture upload

Загрузить восемь массивов `.fsg` как восемь `GL_TEXTURE_2D` с внутренним форматом `GL_RGBA32F`, размер `width = referenceCount`, `height = 1`:

- `positionHi`, `positionLo`;
- `shapeHi`, `shapeLo`;
- `angleHi`, `angleLo`;
- `mappedHi`, `mappedLo`.

Для всех орбитальных текстур использовать `GL_NEAREST`, без mipmaps. Шаги орбиты — дискретная последовательность; линейная интерполяция между соседними шагами математически неверна.

До upload проверить magic `FSOG`, версию, размеры массивов и CRC32. Для каждого тайла `.fsg` должен соответствовать `.fso` из той же строки `manifest.tsv`.

## Uniforms

| Uniform | Смысл |
|---|---|
| `uReferenceHi/Lo` | sampler2D, опорные координаты `Z_n` |
| `uShapeHi/Lo` | sampler2D: `r`, `rho`, `r^power` |
| `uAnglesHi/Lo` | sampler2D: `sin(pθ)`, `cos(pθ)`, `sin(pφ)`, `cos(pφ)` |
| `uMappedHi/Lo` | sampler2D: `B_p(Z_n)` |
| `uReferenceCount` | число сохранённых шагов |
| `uReferenceEscaped` | 1, если опорная орбита вышла за bailout |
| `uMaxIterations` | лимит итераций; статический GLSL loop ограничен 2048 |
| `uPower` | показатель Mandelbulb, для текущего reference fixture 8 |
| `uSlicePlane` | 0 = XY, 1 = XZ, 2 = YZ |
| `uBailout` | радиус выхода, демонстрация использует 2 |
| `uReferenceCentreHi/Lo` | high/low компоненты `C_ref` из строки manifest |
| `uMaxRelativeDelta` | защитный порог perturbation; 16 проверен только на конкретной тестовой сетке 2^-48 |
| `uDeltaSpanX/Y` | double-single пары полуразмеров текущего тайла в двух экранных направлениях |

`uDeltaSpanX/Y` задают максимальное отклонение от центра reference tile до внешнего центра пикселя по соответствующей оси. Для тайла `1×1` обе величины равны нулю.

`vUv` должен линейно покрывать UV-прямоугольник текущего тайла; shader рассчитывает смещение относительно центра тайла. Режим `uSlicePlane` определяет, в какие компоненты `δC` попадают X/Y экранные отклонения.

## Rebase sentinel

Цвет `vec4(0.92, 0.12, 0.72, 1.0)` зарезервирован как диагностический sentinel. Это не цвет фрактала. Он означает, что пиксель не может безопасно использовать текущую reference orbit: host должен выбрать более близкую орбиту/тайл, разбить тайл или выполнить fallback.

Пиксель не должен попадать в финальный composite с этим цветом.

## Ограничения текущего shader

- Это 2-D параметрическое сечение, не 3-D camera raymarch.
- Он не пишет `gl_FragDepth`.
- Здесь нет освещения 3-D поверхности, нормалей, теней, столкновений или физики.
- Максимум цикла — 2048 итераций.
- Используется double-single arithmetic из пары float; это существенно меньше точности CPU double-double.
- Локальная угловая карта намеренно запрашивает rebase при выходе из выбранной angular chart или при превышении perturbation budget.
- Shader не прошёл внешнюю GLSL-компиляцию или тест на GPU в текущем окружении.
