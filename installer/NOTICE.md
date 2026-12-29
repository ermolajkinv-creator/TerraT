# TerraT · сборщик на устройстве / On-device builder

## Русский

Сборщик распространяется на условиях [GNU GPL версии 3](LICENSE). Включает движок [LSPatch v0.6 от LSPosed](https://github.com/LSPosed/LSPatch/releases/tag/v0.6). Исходный код движка, загрузчика и инструкции сборки доступны [в исходном проекте](https://github.com/LSPosed/LSPatch/tree/v0.6). Движок используется как библиотека. При сборке скрипт [prepare.py](tools/prepare.py) проверяет SHA-256 опубликованного JAR и берёт классы, загрузчик и ресурсы, исключая тестовые ключи. Для своего результата пользователь получает отдельную локальную подпись. Режим обхода проверки подписи не запрашивается.

Для сборки нужны JDK 17 или 21, Android SDK 35 и Python 3. Из корня проекта запусти команды ниже. Результат появится в папке installer/build/outputs/apk/debug. В репозитории и в CI нет APK TikTok, паролей и личных ключей. Ключ, который приложение создаёт на телефоне, находится в закрытом каталоге без резервного копирования. Никому его не передавай.

## English

The builder is distributed under [GNU GPL version 3](LICENSE). It includes LSPosed's [LSPatch 0.6 build 398](https://github.com/LSPosed/LSPatch/releases/tag/v0.6). The upstream source, including the native loader and build instructions, is available from the [corresponding source tag](https://github.com/LSPosed/LSPatch/tree/v0.6). The [preparation script](tools/prepare.py) validates the release JAR, splits library classes and Android assets, and excludes upstream test signing keys. The builder embeds exactly one module, creates a device-local signing identity in private no-backup storage, keeps the original package name and version, and leaves signature bypass disabled. No TikTok binary is shipped with these sources.

Use JDK 17 or 21, Android SDK 35 and Python 3. Run these commands from the repository root.

~~~sh
./gradlew :installer:assembleDebug :app:testDebugUnitTest
cp installer/build/outputs/apk/debug/installer-debug.apk TerraT.apk
cp app/build/outputs/apk/debug/app-debug.apk TerraT-lspatch.apk
unzip -p TerraT.apk assets/TerraT-lspatch.apk | cmp - TerraT-lspatch.apk
~~~

For an offline integration test, the optional AssemblySmoke instrumentation expects a locally generated fixture named fixture.apk in the builder's app-private files directory on a test device. The test runs the same builder API and writes fixture-result.apk to that directory. The test APK is separate from the builder and is never packaged in releases.
