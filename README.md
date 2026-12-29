# TerraT

[Русский](#ru) · [English](#en) · [TerraT.apk](TerraT.apk) · [Модуль](TerraT-lspatch.apk) · [Hello TerraT](sample_plugins/hello_terrat.tph) · [Build](docs/BUILD.md)

<p>
  <img src="docs/images/amoled.png" width="275" alt="TerraT Settings · AMOLED">
  <img src="docs/images/plugins.png" width="275" alt="TerraT Plugins · Hello TerraT">
</p>

<a id="ru"></a>
## Русский

TerraT — экспериментальный модуль Xposed API 82 для локальной настройки TikTok через LSPatch без root. Kotlin, Android 8.0+ (API 26), основной процесс `com.zhiliaoapp.musically` или `com.ss.android.ugc.trill`. Поддержка конкретной версии TikTok зависит от доступных в ней классов. В репозитории есть сборщик для телефона, модуль и меню предпросмотра. Сам TikTok сюда не входит.

### На телефоне · Android 9+

1. Скачай **[TerraT.apk](TerraT.apk)**, установи и открой его. Внутри уже есть движок LSPatch 0.6 и модуль TerraT. Интернет и root сборщику не нужны.
2. Выбери свой оригинальный, разрешённый для модификации **единый APK TikTok**. Приложение проверяет имя пакета и наличие подписи. Происхождение файла проверь самостоятельно. Не используй split APK, APKS, XAPK, другие моды или уже пропатченную копию.
3. Выбери место сохранения `TikTok-TerraT.apk`, дождись окончания сборки и открой результат в системном установщике Android. **Сначала сохрани черновики**. Подпись изменится, поэтому установка поверх оригинала может быть недоступна. Сборщик ничего не удаляет сам.
4. Внутри TikTok открой **Профиль → ☰ → Настройки и конфиденциальность → TerraT**. Попробуй удержать «Главную» или «Профиль» для быстрых параметров. Если строка не появилась, используй плавающую кнопку TerraT. Входы через разметку рассчитаны на распознаваемые русские и английские экраны. Стандартное действие долгого нажатия может также сработать.

Для обновлений сохраняй приложение-сборщик **вместе с его данными**. Оно создаёт индивидуальный ключ подписи в закрытом каталоге устройства и повторно использует его. Очистка данных, удаление приложения или переход на другой телефон лишат доступа к этому ключу. Для CI используются временные отладочные ключи. Если новая версия сборщика не ставится поверх старой, не удаляй старую без учёта этого ограничения.

Исходный APK целиком встраивается в выходной файл. Оставь место под несколько копий и учитывай лимит входного файла 800 МиБ. Сборщик проверяет встроенный модуль, имя пакета, версию и наличие подписи. Совместимость LSPatch с конкретным устройством и запуск TikTok зависят от версии Android и приложения. Вход в аккаунт и функции сервиса могут быть недоступны на изменённых сборках.

### Ручное подключение отдельного модуля

1. Сохрани важные черновики и данные. LSPatch меняет подпись приложения. Если Android не принимает обновление, не удаляй прежнюю установку, пока не сделана резервная копия.
2. Возьми [TerraT-lspatch.apk](TerraT-lspatch.apk), [LSPatch](https://github.com/LSPosed/LSPatch/releases) и законно полученный совместимый APK TikTok. Убедись, что версия патчера поддерживает твою систему и формат APK. Сборки из нескольких APK могут не поддерживаться.
3. В LSPatch выбери APK TikTok, автономный режим **Portable** и встрой TerraT через **Embed modules**. Названия пунктов могут различаться. Сохрани результат и установи подписанную сборку. Для следующих обновлений сохрани ключ подписи LSPatch в защищённом месте.
4. Открой TikTok и нажми **TerraT**. Кнопку можно перемещать. Долгое нажатие скроет её до перезапуска процесса. Вернуть её можно тремя быстрыми нажатиями громкости вверх, если текущая Activity получает эти события. Системная громкость при этом тоже увеличивается.
5. Если хочешь сначала посмотреть интерфейс, установи только модуль и открой TerraT. У предпросмотра отдельное хранилище. Перенеси параметры через экспорт JSON и импорт внутри TikTok. Удаление приложения очистит его локальные настройки.

### Что включать

| Раздел | Возможности |
| --- | --- |
| Оформление | Системная палитра на Android 12+, светлая и тёмная темы, чёрный фон меню и отдельный переключатель для распознанных тёмных поверхностей TikTok |
| Лента | Фильтры рекламы, LIVE, ключевых слов и хештегов. Разделяй слова запятой или переносом строки |
| Плеер | Перемотка, шесть скоростей от 0,5× до 3×, удержание для 2×, автопереход к следующему ролику и быстрый выход из чистого режима |
| Приватность | Очистка параметров ссылок TikTok при копировании, копирование доступного текста и адаптеры уведомлений о прочтении и просмотрах |
| Регион | США, Германия, Япония, Корея, Великобритания или буквенный ISO-код. Подмена кода SIM, сети, Locale и известных заголовков действует внутри приложения. IP и регион аккаунта остаются прежними |
| Загрузки | Включи сохранение, перейди на нужный ролик и выбери видео или аудио. DownloadManager помещает доступный поток в `Download/TerraT/`. Только для своих или разрешённых материалов |
| Журнал | Копирование и экспорт записей. Секреты, ссылки на потоки и данные переписки не нужны для отчёта об ошибке |

Хуки зависят от версии и обфускации. Не полагайся на скрытие отметок как на гарантию приватности. Нулевые счётчики методов в журнале означают, что соответствующий адаптер не нашёл цель. Сервер может учитывать просмотры независимо. Для видео используется доступный поток воспроизведения. Наличие версии без водяного знака не гарантируется. Модуль не перекодирует звук, не получает DRM-ключи и не меняет серверные права. На Android 8–9 запись в общую папку может требовать разрешения у самого приложения.

### Плагины и файлы

Открой **Плагины → Импортировать .tph**, выбери [hello_terrat.tph](sample_plugins/hello_terrat.tph) и включи его. В предпросмотре приветствие изменится сразу. Внутри TikTok после изменения плагинов перезапусти процесс. Архив ZIP содержит `manifest.json`, `hooks.json` и при необходимости `patch.dex`. Для декларативных правил есть ограниченный список методов и варианты `before`, `after`, `replace` и `block`. Не доверяй незнакомым DEX. Они выполняются с доступом приложения. [Схема, допустимые методы и пример](docs/PLUGINS.md#ru).

Настройки, журнал и разрешения хранятся в закрытых `terrat_prefs`, плагины — в `filesDir/terrat_plugins/`. Резервная копия JSON переносит пользовательские параметры, список слов и положение кнопки. Плагины, доверие к DEX и журнал в неё не входят. UI создаётся программно без ресурсов модуля в хуках.

[Сборка и релизы](docs/BUILD.md#ru) · [Как работают фильтры и плеер](docs/FEED.md). Для локальной проверки запусти `./gradlew testDebugUnitTest assembleDebug`. В корне находится подписанный debug APK. Снимки выше сделаны на эмуляторе Android 10 в режиме предпросмотра. Проверка с конкретной сборкой TikTok и LSPatch остаётся отдельным этапом.

<a id="en"></a>
## English

TerraT is an experimental Kotlin Xposed API 82 module for non-root use with LSPatch. It targets the main process of `com.zhiliaoapp.musically` and `com.ss.android.ugc.trill` on Android 8.0 and up. The project includes a local Android builder, the module and a standalone preview. You supply a compatible TikTok APK separately.

### Build directly on Android 9+

1. Install **[TerraT.apk](TerraT.apk)**. This offline builder already includes the module and the portable LSPatch engine. It needs no root or network permissions.
2. Choose a trusted, complete original TikTok APK you are allowed to modify. The builder checks package identity and presence of a signature, not the publisher. Use a single APK up to 800 MiB. Split bundles, XAPK and previously patched files are unsupported.
3. Choose a location for `TikTok-TerraT.apk`. The builder stores the original inside the output, so leave space for several copies. After saving your drafts, open the output in Android's installer. A local signature may prevent installation over the original. The builder never uninstalls anything.
4. In TikTok, try **Profile → ☰ → Settings and privacy → TerraT** or hold the Home or Profile tab for quick settings. The row and gestures depend on recognizable English or Russian views. Use the floating badge as a fallback.

Keep the builder and its private data to retain your unique local signing key. Clearing data or reinstalling loses that key. Debug CI builds can have different signer certificates, so plan for update compatibility. Runtime compatibility with TikTok, including login, is unverified.

### Manual LSPatch installation

1. Back up drafts and important data first. Patching changes the app signature and can prevent in-place updates. Uninstalling the original app can erase local data.
2. Obtain [LSPatch](https://github.com/LSPosed/LSPatch/releases), [TerraT-lspatch.apk](TerraT-lspatch.apk) and a compatible TikTok APK that you may modify. Check OS and split APK support in your patcher.
3. Select the host APK in LSPatch, use **Portable** mode and **Embed modules**, select TerraT and install the signed output. Keep your patcher signing key private for future updates.
4. Tap the **TerraT** badge in the host. Drag to move it or hold it to hide until process restart. Three quick volume-up presses can restore the badge where the activity receives the events. This also raises system volume.
5. The standalone preview uses its own private preferences. Transfer settings via JSON export and import. To use a plugin, import it separately inside the patched app.

### Features and limits

- Programmatic Material-style cards, Android 12+ dynamic colors, light and dark themes, pure-black menu and selected host surfaces.
- [Feed and player](docs/FEED.md) options for ads, LIVE, keywords, hashtags, seeking, six playback speeds, hold for 2×, clear mode, quick restore, long-press text copying and auto-advance.
- Local SIM, network and locale country overrides plus selected region headers. Your IP and account region do not change. Share link cleanup applies to plain TikTok URLs.
- Read-receipt and view-history adapters depend on matching methods. Server-side tracking may still occur. Check the log for missing methods. No anonymity guarantee.
- For owned or licensed media, enable saving and select a new video. If the playback URL is available, DownloadManager saves the stream in `Download/TerraT/`. Availability, watermark status and audio encoding depend on the original stream. No transcoding or DRM handling. Older Android versions may require storage permissions in the host.
- Copy or export a bounded log. Settings and logs use private `terrat_prefs`. Archives live under `filesDir/terrat_plugins/`. JSON restores settings, the keyword list and badge position. It excludes logs, executable plugins and trust decisions.

### Plugin quick start

Import [hello_terrat.tph](sample_plugins/hello_terrat.tph) in the plugin tab, enable it, then restart the host. The preview simulates the greeting rule immediately. A `.tph` is ZIP with `manifest.json` and `hooks.json`, plus optional `patch.dex`. Supported rules use a method allowlist, typed results and before, after, replacement or blocking behavior. Only approve trusted DEX files. They run with the app's privileges. See [plugin authoring](docs/PLUGINS.md#en) and [build and CI](docs/BUILD.md#en).

Run `./gradlew testDebugUnitTest assembleDebug`. The checked-in module is debug-signed. The preview, document picker and greeting sample were exercised on an Android 10 emulator. Compatibility with a patched TikTok installation is unverified. Host adapters use named methods and may need updates after obfuscation.


### Components and credits

The Android builder uses [LSPosed/LSPatch v0.6](https://github.com/LSPosed/LSPatch/tree/v0.6), distributed under [GPL-3.0](installer/LICENSE). See [source, build steps and notices](installer/NOTICE.md). The settings entry follows the interaction described by [TikTok You](https://tiktokyou.ru/kb/settings/) and [MargyT](https://git.narez.xyz/narezany/MargyT). TerraT is independent and unaffiliated with those projects or TikTok.
