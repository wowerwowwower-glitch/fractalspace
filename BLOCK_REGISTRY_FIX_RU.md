# Исправление запуска Minecraft: registry key для Fractal Anchor

## Симптом

Клиент Minecraft 1.21.11 падал при инициализации entrypoint `fractalspace`:

```text
Caused by: java.lang.NullPointerException: Block id not set
  at BlockBehaviour$Properties.effectiveDrops(...)
  at BlockBehaviour.<init>(...)
  at Block.<init>(...)
  at FractalBlocks.<clinit>(FractalBlocks.java:22)
```

Gradle-сборка завершалась успешно, потому что это ошибка времени выполнения, возникающая при создании блока в статическом инициализаторе.

## Причина

Начиная с Minecraft 1.21.2, registry key должен быть установлен в свойства блока до вызова конструктора `Block`. У свойства предмета также задаётся собственный item key. Ранее Fractal Anchor регистрировался только после создания объектов, а `.setId(...)` не вызывался.

## Исправление в 0.7.1

- Создаются `ResourceKey<Block>` и `ResourceKey<Item>` для `fractalspace:fractal_anchor`.
- Ключ блока передаётся через `BlockBehaviour.Properties.setId(...)` до `new Block(...)`.
- Ключ предмета передаётся через `Item.Properties.setId(...)` до `new BlockItem(...)`.
- Регистрация производится через `Registry.register(..., ResourceKey, object)`.

Это соответствует примеру Fabric Documentation для Minecraft 1.21.11:
https://docs.fabricmc.net/develop/blocks/first-block

## Что делать

1. Удалить старую папку проекта или распаковать 0.7.1 в отдельную папку.
2. Выполнить `./tools/run-v07-tests.sh`.
3. Выполнить `./tools/build-arch.sh`.
4. Запустить `./tools/run-client-arch.sh`.

Если клиент проходит инициализацию, но падает позже, прислать новый `latest.log` или crash report — это уже будет следующая отдельная ошибка, не связанная с registry key блока.
