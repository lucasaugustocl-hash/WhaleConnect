# Histórico de versões

Formato baseado em [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/). Cada versão tem um APK nas [Releases](../../releases).

## Não lançado

## 0.11.0
- **Hub de Widgets completo** (`12 widgets` com filtros `Todos / Celular / Dia a dia / PC`):
  - **Configuração individual por widget:** tema próprio (10 temas do Whale Rocket ou *Seguir app*), opacidade do fundo (15%–100%), fundo transparente, métricas visíveis e botão **+ Tela** (`requestPinAppWidget`).
  - **Novos widgets do dia a dia:** **Relógio & Data (12h/24h)**, **Clima Local** (cidade configurável), **Nota Rápida** (texto fixado editável) e entrada de **Atalhos de Apps** no Hub.
  - Widgets **Saúde do celular** e **Bateria do celular** agora respeitam a configuração individual de cada um.
- **Animações fluidas:** entrada suave ao abrir o app (`fadeIn` + `scaleIn`), transições animadas entre as abas principais e sub-abas de *Celular*, e mola tátil (`spring`) com transição de cor na pílula da barra inferior.

## 0.10.0
- **App independente (sem exigir pareamento com o PC):** agora o **Whale Rocket Mobile** abre direto na aba **Celular**, funcionando 100% sozinho! A conexão com o PC vira apenas mais uma função na aba **PC**.
- **2 novos widgets da tela inicial do celular (offline, sem precisar do PC):** **Saúde do celular** (2×2: bateria, temperatura, RAM, espaço livre e rede) e **Bateria do celular** (2×1 compacto com barra segmentada e saúde).
- **Nova aba `Celular` (layout V3 com logo oficial Whale Rocket):** ferramentas locais completas que funcionam mesmo longe do PC!
  - **Saúde & Hardware do Celular:** bateria real (nível, temperatura, voltagem, saúde), alerta de bateria inteligente (80% / 85% / 90% ou ≥ 42 °C), RAM, armazenamento livre e ficha técnica do aparelho.
  - **Diagnóstico de Rede:** tipo de conexão (Wi-Fi/5G), IP local, velocidade do link Wi-Fi e medição de ping real (`1.1.1.1` / `8.8.8.8`).
  - **Cofre & 2FA (Offline):** gerador de senhas fortes (`SecureRandom`) com medidor de força e autenticador 2FA (TOTP RFC 6238) com segredos cifrados no **Android Keystore**.
  - **Foco & QR:** timer Pomodoro (25/5/15 min) com feedback háptico e leitor de QR Code rápido sem anúncios.
- **Logo oficial Whale Rocket** adicionada no topo do Painel, na aba Celular e com suporte automático a tema claro/escuro.
- **Alertas** movido para botão de sino no topo do Painel, mantendo a barra inferior equilibrada com 5 abas.

## 0.9.0
- Renomeado para **Whale Rocket Mobile** (nome do app, widgets, notificações e instalador APK).
- Faixa única de resumo **V3** no topo do Painel com ícones coloridos (CPU, GPU, RAM e Rede/FPS ao vivo).
- Cartão de conexão offline aprimorado com **Wake-on-LAN** em destaque e dicas rápidas de rede.
- Feedback háptico (vibração sutil) nos botões da aba **Controle** e remoção de cortes em nomes de PC e processos (`maxLines = 2`).

## 0.8.0
- Padronizado como **WR Connect**; APK com metade do tamanho.
- Ícone da baleia nas notificações, ícones 100% Lucide, chave verde padronizada e Configurações em folha deslizante.

## 0.7.0
- Barra inferior igual à do PC (ilha flutuante com pílula deslizante).
- Tela Controle reorganizada: Som e mídia, Atalhos, Desempenho, Energia e Manutenção.
- Sem espera entre toques nos comandos.

## 0.6.0
- Aba **Controle** com biometria ou PIN e widget "Controle rápido".

## 0.5.0
- Tablet e acessibilidade, ícone da baleia com ondas e assinatura de distribuição.

## 0.4.0
- 5 widgets na tela inicial e serviço opcional em segundo plano.

## 0.3.0
- Cards configuráveis, Relógio, Notas e Contagem regressiva.

## 0.2.0
- 10 temas iguais aos do PC e "Seguir o tema do PC".

## 0.1.0
- Painel só de leitura e pareamento por QR Code.
