# Сборка TerraT / Building TerraT

[Русский](#ru) · [English](#en)

<a id="ru"></a>
## Русский

`TerraT-lspatch.apk` содержит модуль для LSPatch с отдельным экраном предпросмотра. Для работы внутри TikTok подключи модуль по инструкции из [README](../README.md).

### Сборка на своём компьютере

Установи JDK 17, Android SDK Command-Line Tools и Python 3. Укажи каталог SDK в `ANDROID_HOME`, добавь `$ANDROID_HOME/cmdline-tools/latest/bin` в `PATH`. Запусти команды из корня проекта в Bash. При первом запуске `sdkmanager` предложит принять лицензии Android SDK.

```bash
sdkmanager 'platforms;android-35' 'build-tools;35.0.0'
python3 sample_plugins/make.py
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :installer:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk TerraT-lspatch.apk
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs TerraT-lspatch.apk
```

Gradle Wrapper сам скачает Gradle 8.10.2. Первая сборка требует доступа к сервисам Gradle, Google Maven, Maven Central и `https://api.xposed.info/`. Xposed API 82 подключается через `compileOnly`. Тесты запускаются на JVM. Отчёт сохраняется в `app/build/reports/tests/testDebugUnitTest/index.html`. Они не проверяют совместимость с конкретной сборкой TikTok.

### Подпись и обновления

**Каждый новый исполнитель GitHub Actions создаёт свой отладочный ключ.** Android проверяет подпись при обновлении. Если она изменилась, установка нового APK поверх прежнего может завершиться ошибкой. Для последовательных локальных сборок сохраняй собственный `~/.android/debug.keystore` в закрытом месте. Не публикуй его и пароли.

При смене подписи сохрани настройки через «Настройки в JSON» до удаления старого предпросмотра. Его настройки и данные внутри TikTok хранятся отдельно. Для обновления пропатченного TikTok важен ключ, которым LSPatch подписывает приложение. Удаление приложения может привести к потере локальных данных и черновиков.

### GitHub Releases

[Workflow](../.github/workflows/build.yml) запускается при каждом push. Он проверяет контрольную сумму Gradle Wrapper и воспроизводимость [демоплагина](../sample_plugins/hello_terrat.tph), выполняет тесты, собирает новый APK и проверяет его подпись и `assets/xposed_init`. Отдельное задание публикует релиз с тегом `terrat-<run_id>-<run_attempt>` для исходного коммита. У него есть право `contents: write`. Используется временный токен GitHub Actions, дополнительные секреты не нужны.

Загрузи из одного релиза `TerraT.apk`, `TerraT-lspatch.apk`, `hello_terrat.tph` и `SHA256SUMS`. Для проверки целостности запусти в их каталоге `sha256sum --check SHA256SUMS`. Релиз содержит свежую сборку именно этого коммита. Workflow оставляет отслеживаемый APK в репозитории без изменений.

<a id="en"></a>
## English

`TerraT-lspatch.apk` is an LSPatch module with a standalone preview. Follow the [README](../README.md) to use it inside TikTok.

### Local build

Install JDK 17, Android SDK Command-Line Tools and Python 3. Set `ANDROID_HOME` to your SDK directory and add `$ANDROID_HOME/cmdline-tools/latest/bin` to `PATH`. Run the [Bash commands above](#ru) from the project root and review the SDK licences when prompted.

The wrapper downloads Gradle 8.10.2. The first build also needs Google Maven, Maven Central and `https://api.xposed.info/`. Xposed API 82 is a compile-only dependency. The JVM test report is at `app/build/reports/tests/testDebugUnitTest/index.html`. These tests do not establish compatibility with a specific TikTok build.

### Signing and updates

**Each fresh GitHub Actions runner creates a new debug key.** Android can reject in-place updates when the signer changes. For consistent local builds, keep your own `~/.android/debug.keystore` private and backed up. Never commit signing keys or passwords.

Export settings as JSON before uninstalling a preview with a different signature. The preview and TikTok have separate storage. Updates to a patched TikTok installation depend on the key used by LSPatch to sign TikTok. Uninstalling an app can erase its local data, including drafts.

### GitHub Releases

The [workflow](../.github/workflows/build.yml) runs on every push. It verifies the wrapper checksum, rebuilds and compares the sample plugin, runs tests, builds the APK and checks its signature and `assets/xposed_init`. A separate job with `contents: write` publishes tag `terrat-<run_id>-<run_attempt>` at the source commit. It uses the temporary GitHub Actions token and needs no custom secrets.

Download `TerraT.apk`, `TerraT-lspatch.apk`, `hello_terrat.tph` and `SHA256SUMS` from the same release. Run `sha256sum --check SHA256SUMS` in that directory. Releases contain a fresh APK for the specified commit. The workflow leaves the tracked APK in the repository unchanged.


[Сборщик на устройстве / On-device builder](../installer/NOTICE.md)
