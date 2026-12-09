# ChessCoach · Vas1z Studio

Русскоязычный шахматный тренер для Android. Партии, локальный анализ Stockfish NNUE, калибровка и интерактивный курс доступны без регистрации и сетевых сервисов.

## Сборка

Нужны JDK 17 или 21, Linux x86_64 для сборки Stockfish, Android SDK Platform 36, Build Tools 35.0.0 и NDK 28.2.13676358.

```bash
sdkmanager 'platforms;android-36' 'build-tools;35.0.0' 'ndk;28.2.13676358'
export ANDROID_SDK_ROOT=/path/to/android-sdk
scripts/build-stockfish.sh
./gradlew :core:test :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease :app:bundleRelease
```

Первая сборка загружает зависимости Gradle и исходники с сетью NNUE. Для работы Android-приложения сеть не нужна. Debug APK подписывается отладочным ключом Android. Команды релизной сборки без настройки подписи создают неподписанные артефакты.

- [Архитектура](docs/ARCHITECTURE.md)
- [Устройство движка](docs/ENGINE.md)
- [Тесты](docs/TEST_REPORT.md)
- [Выпуск в RuStore](docs/RUSTORE.md)
- [Сторонние лицензии](LICENSES.md)
