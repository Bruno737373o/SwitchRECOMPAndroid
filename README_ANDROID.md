# SwitchRecomp Android

Versão para **Android (ARM64 / arm64-v8a)** baseada no fork [SwitchRECOMPAndroid](https://github.com/Bruno737373o/SwitchRECOMPAndroid) (SwitchRecomp by MZ Labs).

## O que foi adicionado / alterado

1. **Recompilador (`switchrecomp.py`)**:
   - Suporte a `--target android` e `--backend android`.
   - Detecção automática do compilador Clang do Android NDK (`aarch64-linux-android*-clang`).
   - Geração do módulo nativo `lib<Jogo>_code.so` para `arm64-v8a`.
2. **Runtime C para Android (`runtime/`)**:
   - `runtime/backend_android.c`: Backend EGL / OpenGL ES 3.2 + fallback via `ANativeWindow` + ponte JNI (`NativeBridge`).
   - `runtime/gles_compat.h` e `runtime/gl_load.c`: Camada de compatibilidade de GL 4.3 para OpenGL ES 3.2.
   - `runtime/audio.c`: Saída de áudio nativa com **AAudio** (48 kHz estéreo PCM16, baixa latência).
   - `runtime/plat.c` e `runtime/main.c`: Integração com Logcat, bateria do Android e carregamento de `libswr_game.so` a partir de `nativeLibraryDir` (compatível com SELinux no Android 10+).
3. **Projeto Android Studio / Gradle (`android/`)**:
   - `MainActivity`: Launcher para importar a pasta `<Jogo>_data` (`exefs/` e `romfs/`), configurar Docked Mode, limite de 60 FPS e controles na tela.
   - `GameActivity` + `VirtualControllerView`: Execução em tela cheia com controles virtuais multi-touch e suporte automático a controles Bluetooth/USB.

## Como recompilar um jogo para Android

No PC (com o Android NDK instalado e `ANDROID_NDK_HOME` definido):

```bash
python3 switchrecomp.py /caminho/do/jogo -o MeuJogo --target android --backend android
```

Isso gera:
- `libMeuJogo_code.so` (módulo ARM64 recompilado)
- `MeuJogo_data/` (`exefs/` + `romfs/`)

## Como gerar o APK

1. Copie `libMeuJogo_code.so` para `android/app/src/main/jniLibs/arm64-v8a/libswr_game.so`.
2. Compile o APK:
   - **Localmente** (Android Studio ou Gradle):
     ```bash
     cd android
     gradle assembleDebug
     ```
     O APK será gerado em `android/app/build/outputs/apk/debug/app-debug.apk`.
   - **Pelo GitHub Actions**: envie as alterações para o seu repositório e baixe o artefato `SwitchRecompAndroid-debug-apk` na aba **Actions**.
3. Instale o APK no aparelho Android, abra o app, toque em **Select Recompiled Game Folder** para importar a pasta `MeuJogo_data` e toque em **Launch Game**.
