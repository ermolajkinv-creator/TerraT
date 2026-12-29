# TerraT Plugin Archive · .tph

[Русский](#ru) · [English](#en)

<a id="ru"></a>
## Русский

### Первый запуск

1. Скопируй [hello_terrat.tph](../sample_plugins/hello_terrat.tph) на устройство. В меню TerraT внутри TikTok открой «Плагины» и нажми «Импортировать .tph».
2. Проверь автора и описание. Новые плагины выключены. Включи Hello TerraT и полностью закрой TikTok, затем запусти снова.
3. Открой вкладку «Плагины». Вверху должно появиться «Привет из Hello TerraT! Плагин работает.». Если сообщение не изменилось, проверь журнал. Изменения хуков, включая отключение и удаление, вступают в силу после перезапуска процесса.

В отдельном приложении TerraT можно проверить импорт. Оно хранит собственные данные. Для работы в TikTok импортируй тот же архив из встроенного меню. Пример не содержит исполняемого кода. Для повторной сборки запусти `python3 sample_plugins/make.py`.

### Структура

Создай ZIP с расширением `.tph`. В его корне должны находиться `manifest.json`, `hooks.json` в UTF-8 и, при необходимости, `patch.dex`. Не добавляй каталог-обёртку, скрытые файлы, дубликаты или другие пути. Пример манифеста и правил приведён в [исходнике генератора](../sample_plugins/make.py).

Все поля манифеста строковые и обязательные. Поле `id` начинается с латинской буквы, допускает латинские буквы, цифры, дефис, подчёркивание и точку между сегментами. Максимум 64 символа. Поля `name`, `version`, `author`, `description` отображаются в карточке. Поле `target_version` сравнивается с версией приложения при запуске. Допускаются `*`, точная версия или префикс вида `35.*`. Для замены уже установленного плагина сначала удали старую версию.

В `hooks.json` размести массив от 1 до 32 объектов. Каждая пара `class` и `method` может встретиться один раз. Поддерживаются только перечисленные ниже методы без параметров.

| Класс / Class | Метод / Method | Результат / Result |
| --- | --- | --- |
| `dev.terra.t.Greeting` | `text` | string |
| `com.ss.android.ugc.aweme.feed.model.Aweme` | `isAd` | boolean |
| `com.ss.android.ugc.aweme.feed.model.Aweme` | `getDesc` | string |
| `com.ss.android.ugc.aweme.feed.model.Aweme` | `getAwemeType` | int |
| `com.ss.android.ugc.aweme.feed.model.Video` | `getDuration` | int |

```json
[
  {
    "class": "dev.terra.t.Greeting",
    "method": "text",
    "type": "replace",
    "value": "string:Hello TerraT!"
  }
]
```

- `before` с фиксированным результатом и `replace` завершают вызов до оригинального метода. `after` меняет только результат успешного вызова.
- Тип `value` должен совпадать с типом результата. Используй `boolean:true`, `boolean:false`, `int:0` или `string:US`. У `before` и `replace` вместо `value` можно задать `"block": true`. Метод пропускается, возвращается `false`, `0` или пустая строка.
- Обфускация и новые версии TikTok могут менять имена методов. При несовпадении TerraT пропускает конкретное правило и пишет причину в журнал.
- Ограничения на размер составляют 4 МиБ для архива, 16 КиБ для манифеста, 64 КиБ для правил и 3 МиБ для DEX. Можно установить до 32 плагинов.

### Опциональный DEX

**Исполняемый код получает права процесса TikTok.** Устанавливай только собственный проверенный код. Отпечаток SHA-256 помогает обнаружить изменение файла, но не гарантирует безопасность. Проверка доверия запрашивается отдельно для каждой конкретной сборки. Отключение отзывает доверие для последующего запуска.

DEX должен содержать класс `terrat.plugin.Patch` с методом `public static String transform(String text)`. В Kotlin используй `object Patch` и `@JvmStatic`. Требуется правило `Greeting.text`. На старте процесса TerraT вызывает функцию один раз с фиксированным текстом из правила. Вызов не передаёт контекст приложения, данные ленты или аккаунта. Результат ограничен 1024 символами. Загрузчик классов не изолирует код от возможностей процесса.

Архивы находятся в приватной папке `filesDir/terrat_plugins/`. Состояние и отпечатки привязаны к текущей установке. Перенос настроек не должен выдавать доверие исполняемому коду.

<a id="en"></a>
## English

### Quick start

1. Copy [hello_terrat.tph](../sample_plugins/hello_terrat.tph) to the device. Open TerraT inside TikTok and choose **Плагины → Импортировать .tph**.
2. Review the manifest and enable Hello TerraT. New plugins are disabled by default. Exit the host process completely, then reopen it.
3. The greeting on the Plugins tab should change to “Привет из Hello TerraT! Плагин работает.” Check the log if the original greeting remains. Enabling, disabling or removing hooks requires a process restart.

The standalone preview has its own private storage. Import the file again inside the host to activate it there. The sample contains only data. Run `python3 sample_plugins/make.py` to recreate it.

### Authoring

Create a ZIP named `example.tph` with UTF-8 files `manifest.json` and `hooks.json` at its root. Only one additional file, `patch.dex`, is accepted. Do not include subdirectories, duplicate entries or hidden metadata. See [the sample generator](../sample_plugins/make.py) for a complete manifest.

All six manifest fields are required strings. The `id` starts with an ASCII letter and contains up to 64 ASCII letters, digits, underscores, hyphens and dots between segments. Provide `name`, `version`, `author`, `description` and `target_version`. The latter accepts `*`, an exact host version, or a prefix such as `35.*`. Remove an existing plugin before replacing its ID.

The rules file is an array containing 1–32 objects. Use only the zero-argument methods and return types in the table above. A given pair of `class` and `method` is allowed once per archive.

- A fixed result for `before` or `replace` skips the original call. An `after` rule changes a successful return value and preserves thrown exceptions.
- The `value` string must match the method type, for example `boolean:true`, `int:0` or `string:US`. For `before` and `replace`, use `"block": true` without `value` to skip the call and return false, zero or an empty string.
- Host classes vary across TikTok builds. An incompatible rule is logged and skipped.
- Limits are 4 MiB per archive, 16 KiB for the manifest, 64 KiB for rules, 3 MiB for DEX and 32 installed archives.

### Optional DEX

**Code executes with the host application's privileges.** Enable only code you have reviewed and trust. A SHA-256 digest detects file changes but cannot establish safety. Each DEX archive requires an explicit confirmation tied to its exact digest. Disabling a plugin revokes trust for the next run.

Provide `terrat.plugin.Patch` with `public static String transform(String text)` and include a rule for `Greeting.text`. In Kotlin use an object with an `@JvmStatic` method. TerraT calls the method once at startup with the rule's literal greeting. It passes no context, feed data or account information. Output is limited to 1024 characters. A class loader provides no security sandbox.

The host stores archives privately under `filesDir/terrat_plugins/`. Trust is local to this installation. A settings import must never grant executable code permission.
