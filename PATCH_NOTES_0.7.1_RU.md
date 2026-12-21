# Fractal Space 0.7.1 — исправление запуска клиента

## Что сообщил пользователь

Gradle `build` завершился успешно, однако `runClient` завершился аварийно во время Fabric main entrypoint:

```text
Caused by: java.lang.NullPointerException: Block id not set
  at BlockBehaviour$Properties.effectiveDrops(...)
  at BlockBehaviour.<init>(...)
  at Block.<init>(...)
  at dev.fractalspace.fabric.FractalBlocks.<clinit>(FractalBlocks.java:22)
```

## Точная причина

В Minecraft 1.21.11 блок должен быть создан с registry key, уже записанным в `BlockBehaviour.Properties`. В исходном 0.7.0 объект создавался до регистрации и без `.setId(...)`. Ошибка возникает при статической инициализации класса `FractalBlocks`, поэтому игра падает до открытия окна.

Fabric Documentation для 1.21.11 явно показывает последовательность:

1. Создать `ResourceKey<Block>`.
2. Вызвать `properties.setId(blockKey)`.
3. Только после этого вызвать конструктор `Block`.
4. Зарегистрировать объект с тем же ключом.

Аналогично для предмета: `Item.Properties.setId(itemKey)` должен быть вызван до `new BlockItem(...)`.

Источник: https://docs.fabricmc.net/develop/blocks/first-block

## Что изменено

- Добавлен `FRACTAL_ANCHOR_KEY` типа `ResourceKey<Block>`.
- Добавлен `FRACTAL_ANCHOR_ITEM_KEY` типа `ResourceKey<Item>`.
- `BlockBehaviour.Properties.of().setId(FRACTAL_ANCHOR_KEY)` вызывается до `new Block(...)`.
- `new Item.Properties().useBlockDescriptionPrefix().setId(FRACTAL_ANCHOR_ITEM_KEY)` вызывается до `new BlockItem(...)`.
- `Registry.register` принимает эти же `ResourceKey`, чтобы ключи в свойствах и реестрах совпадали.
- Версия проекта поднята до 0.7.1; Arch build script теперь ожидает `build/libs/fractalspace-0.7.1.jar`.
- Статический validator проверяет наличие обоих registry keys и обоих `setId(...)`.

## Команды на Arch Linux

Из корня проекта:

```bash
./tools/run-v07-tests.sh
./tools/build-arch.sh
./tools/run-client-arch.sh
```

`build-arch.sh` выполняет `gradle --no-daemon clean build`, поэтому старые классы 0.7.0 не должны остаться в сборке.

## Статус проверки этого патча

- Boundary Chart Java tests: PASS.
- GLSL compile/link tests: PASS.
- Outside/inside rendering smoke tests: PASS.
- Static Fabric project validation including both registry IDs: PASS.
- Полную Gradle-сборку и запуск Minecraft 1.21.11 для 0.7.1 в среде подготовки патча выполнить не удалось: Gradle здесь не установлен. Поэтому следующий `runClient` на машине пользователя является обязательной runtime-проверкой исправления.
