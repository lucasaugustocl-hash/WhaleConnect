# Versionamento

A versão do app fica em `app/build.gradle.kts`:

- `versionName`: `0.8.0` (o mesmo número aparece no nome do APK).
- `versionCode`: número inteiro que **sobe a cada APK publicado** (hoje `8`). O Android só aceita atualizar para um `versionCode` maior.

## Publicar

1. Subir `versionName` e `versionCode` juntos.
2. Passar as linhas de "Não lançado" do [CHANGELOG.md](../CHANGELOG.md) para a nova versão.
3. Rodar `.\gradlew.bat testDebugUnitTest`.
4. Commit `chore: versão <nova>` e tag `v<nova>`.
5. Criar a **Release** com o APK assinado e o SHA256 dele.

Compatibilidade com o PC: veja a tabela em [Whale Rocket Suite › VERSIONAMENTO](../../../WhaleRocket/blob/main/docs/VERSIONAMENTO.md).
