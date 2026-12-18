<div align="center">

<img src="docs/icone.png" alt="Ícone do WR Connect" width="96">

# WR Connect

**O seu PC no bolso: acompanhe o Whale Rocket Suite pelo celular Android.**

![Versão](https://img.shields.io/badge/vers%C3%A3o-0.8.0-2ea8ff)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84)
![Licença](https://img.shields.io/badge/licen%C3%A7a-GPL--3.0-green)

</div>

> **English summary.** WR Connect is the Android companion of [Whale Rocket Suite](../../../WhaleRocket) (a Windows desktop app). It pairs with your PC by QR code on your local network, shows live CPU/GPU/RAM/disk/network, and, if the PC allows it, sends commands (volume, media, lock, Game Mode, power). Kotlin + Jetpack Compose, Android 10+, interface in Brazilian Portuguese.

## O que faz

- **Painel do PC:** CPU, GPU, memória, disco, rede, temperaturas e a nota de saúde (WR Score), ao vivo.
- **Controle:** volume, mídia, bloquear, Modo Gamer, plano de energia, suspender, reiniciar, desligar e Limpeza Rocket. Pede biometria ou PIN, e o **PC decide** o que aceita, em três níveis (Só leitura, Básico e Completo). Reiniciar e desligar têm aprovação e contagem de 30 s.
- **Wake-on-LAN:** liga o PC pelo celular.
- **Widgets na tela inicial** e serviço opcional em segundo plano, desligado por padrão.
- **10 temas** iguais aos do PC (ou "Seguir o tema do PC"), cards configuráveis, tablet e tamanhos de texto para acessibilidade.

## O que ele **não** faz

Não acessa arquivos, teclado e mouse do PC, não captura a tela e não instala programas. O **Cofre de senhas nunca passa por aqui.**

## Instalação

1. No PC, abra o Whale Rocket Suite › **WR Connect**: o instalador do celular está na primeira tela.
2. Ou baixe o `WR-Connect-<versão>.apk` nas [Releases](../../releases) e instale no celular (o Android pede para permitir instalar apps fora da loja).
3. Abra o app e leia o QR Code mostrado no PC. Os dois precisam estar na **mesma rede**.

Requer **Android 10** (API 29) ou mais novo e a versão do Whale Rocket Suite indicada em [docs/VERSIONAMENTO.md](docs/VERSIONAMENTO.md).

## Para desenvolvedores

Kotlin, Jetpack Compose e Glance. Precisa do JDK 17 e do Android SDK 35.

```powershell
.\gradlew.bat testDebugUnitTest     # testes
.\gradlew.bat assembleDebug         # APK de teste
```

O APK de distribuição é assinado com um arquivo `keystore.properties` que **não** fica no repositório. Sem ele, a variante release sai sem assinatura.

O protocolo de conversa com o PC está em `connect/PROTOCOLO.md` no repositório do [Whale Rocket Suite](../../../WhaleRocket).

## Licença

GNU GPL v3 ([LICENSE](LICENSE)). Fonte Plus Jakarta Sans sob SIL OFL 1.1 (veja [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)).
