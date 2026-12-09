# Stockfish 19

ChessCoach запускает штатный исполняемый файл Stockfish через отдельный процесс и UCI. Расширение файла в APK позволяет Android извлечь исполняемый ELF в `nativeLibraryDir`. Сборка использует Android NDK r28c, API 26 и отдельную сеть NNUE, которую приложение передаёт по UCI EvalFile. Нативный интерфейс приложения не связывается с кодом движка.

Скрипт `scripts/build-stockfish.sh` использует архив тега `sf_19` и сверяет SHA-256 исходников и полный SHA-256 сети. Можно предварительно поместить оба файла в `STOCKFISH_CACHE`. Результат включает отдельный архив с исходниками, сетью, скриптом и лицензией. В распакованном архиве переместите этот README и GPL-3.0.txt в `native/stockfish/`, скрипт в `scripts/`, укажите каталог исходного архива и сети через `STOCKFISH_CACHE` и запустите скрипт из корня.

- [Stockfish 19](https://github.com/official-stockfish/Stockfish/tree/sf_19)
- [NNUE](https://github.com/official-stockfish/networks)
- [GPLv3](GPL-3.0.txt)
