# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [Polski](README.pl.md) · **Português** · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Um mod de Minecraft (1.20.1, Forge) para jogar com o seu próprio avatar do VRChat. Coloque o pacote Unity do avatar em uma pasta, como um shader pack, e use-o.

## O que contém

- **Avatares de arquivos `.unitypackage`.** O Unity não é necessário e o seu arquivo nunca é alterado.
- **O menu radial do próprio avatar**: roupas, cores, poses, danças, GoGo Loco. O menu pode ser editado.
- **Cabelo, orelhas e caudas com movimento**, piscar de olhos e prévia 3D com configurações.
- **Multijogador**: os outros baixam o seu avatar automaticamente, com barra de progresso.
- **Chat de voz por proximidade**; a boca do avatar acompanha a sua voz.
- **Espelhos**: painel de espelho e espelho de parede, também espelho no espelho.
- **VR** (opcional, com Vivecraft): cabeça, braços e dedos seguem você, a barra rápida fica no braço esquerdo e os outros também veem.
- **11 idiomas**, conforme o idioma do jogo.

## O menu radial

Segure **R** para abrir o menu radial do próprio avatar. Ele mostra os menus que vêm com o avatar, aqui roupas, acessórios, corpo e cores, além dos seus avatares e da redefinição.

![O menu radial](../images/radial-menu.jpg)

## Requisitos

- Minecraft 1.20.1 com Forge 47 ou mais recente, Java 17
- Pelo menos 4 GB de memória para o jogo
- Só para VR: [Vivecraft](https://modrinth.com/mod/vivecraft) para 1.20.1 Forge (testado com 1.3.19) e SteamVR

## Instalação

1. Baixe o jar do mod em [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) e coloque-o na pasta `mods`.
2. Inicie o jogo uma vez. A pasta `avatars` aparece ao lado de `mods`.
3. Coloque nela o `.unitypackage` do seu avatar e reinicie o jogo, ou clique em **Atualizar** no menu. A leitura leva cerca de um minuto, uma única vez.
4. Pressione **O**, escolha o avatar e clique em **Usar**.

## Controles

- **O**: menu de avatares e configurações
- **R**: segurar: menu radial
- **V**: silenciar ou ativar o microfone

## Multijogador

- O servidor e todos os jogadores precisam da mesma versão do mod.
- Compartilhar o seu avatar fica desligado até você ativar nas configurações. Muitos avatares pagos não podem ser compartilhados: verifique a licença antes.
- Os avatares baixados ficam criptografados nos outros computadores. Isso impede a cópia simples, não um atacante determinado.
- Após a instalação, o microfone está silenciado. A fala não é gravada.

## O seu avatar não funciona?

Até agora o mod foi testado **somente com os meus próprios avatares**. O seu pode aparecer errado ou não carregar.

Nesse caso posso ajustar o mod depois. [Abra uma issue](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) com o nome do avatar, o problema, uma captura de tela e `logs/latest.log`.

**Não anexe o avatar**: as issues são públicas. Escreva que quer enviá-lo em particular e responderei como.

Envie apenas avatares feitos por você ou cuja licença permita repassá-los.

## Limitações conhecidas

- Os shaders são aproximados; partículas não aparecem.
- Complementos adultos (DPS, TPS, SPS) são excluídos de propósito.
- Só funcionam avatares humanoides em `.unitypackage`, não arquivos `.fbx` ou `.vrca` avulsos.
- Não testado com shader packs nem modpacks grandes.

## Compilar por conta própria

Instale o Java 17 e execute `./gradlew build` (Windows: `gradlew build`). O jar fica em `build/libs`.

Os testes com avatares reais são ignorados se `VRCAVATARS_TEST_DIR` não apontar para uma pasta com os pacotes.

## Aviso legal

Por enquanto, todos os direitos reservados: você pode ler o código e compilá-lo para si; pergunte antes de distribuir versões modificadas.

Projeto de fã, sem vínculo com VRChat, Mojang, Microsoft ou Vivecraft. Nenhum avatar está incluído.
