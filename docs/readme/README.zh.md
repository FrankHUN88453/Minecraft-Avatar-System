# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · **简体中文**

一个 Minecraft 模组（1.20.1，Forge），让你用自己的 VRChat 虚拟形象游玩。像光影包一样把形象的 Unity 包放进文件夹，然后穿上即可。

## 包含内容

- **从 `.unitypackage` 文件读取形象。** 无需 Unity，也不会改动你的文件。
- **形象自带的轮盘菜单**：服装、颜色、姿势、舞蹈、GoGo Loco。菜单可编辑。
- **会摆动的头发、耳朵和尾巴**、眨眼，以及带设置的 3D 预览。
- **多人游戏**：其他玩家自动下载你的形象，并显示进度条。
- **近距离语音聊天**，形象的嘴会随声音动作。
- **镜子**：镜面板和挂墙镜，支持镜中镜。
- **VR**（可选，需要 Vivecraft）：头、手臂和手指跟随你的动作，快捷栏在左臂上，其他人也能看到。
- **11 种语言**，跟随游戏语言。

## 轮盘菜单

按住 **R** 打开形象自带的轮盘菜单。其中显示形象附带的菜单（此处为服装、配饰、身体和颜色），以及你的形象列表和重置。

![轮盘菜单](../images/radial-menu.jpg)

## 需求

- Minecraft 1.20.1，Forge 47 或更新版本，Java 17
- 至少为游戏分配 4 GB 内存
- 仅 VR 需要：适用于 1.20.1 Forge 的 [Vivecraft](https://modrinth.com/mod/vivecraft)（已用 1.3.19 测试）和 SteamVR

## 安装

1. 从 [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) 下载模组 jar，放入 `mods` 文件夹。
2. 启动一次游戏，`mods` 旁会出现 `avatars` 文件夹。
3. 把形象的 `.unitypackage` 放进去并重启游戏，或在菜单中点击 **刷新**。读取约需一分钟，仅一次。
4. 按 **O**，选择形象，然后点击 **使用**。

## 操作

- **O**: 形象菜单和设置
- **R**: 按住：轮盘菜单
- **V**: 麦克风静音或取消静音

## 多人游戏

- 服务器和所有玩家需要相同版本的模组。
- 在设置中开启之前，不会分享你的形象。许多付费形象不允许分享，请先查看许可。
- 下载的形象在他人电脑上加密保存。这能防止简单复制，但挡不住有决心的攻击者。
- 安装后麦克风默认静音。语音不会被录制。

## 你的形象无法使用？

目前**只用我自己的形象测试过**。你的形象可能显示错误或无法加载。

遇到这种情况，我可以之后进行适配。请[提交 issue](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues)，写明形象名称、问题、截图和 `logs/latest.log`。

**请不要附上形象本身**：issue 是公开的。请写明你想私下发送，我会回复具体方式。

只发送你自己制作的，或许可允许转交的形象。

## 已知限制

- 着色器为近似效果，不显示粒子。
- 成人附加内容（DPS、TPS、SPS）被有意排除。
- 仅支持 `.unitypackage` 中的人形形象，不支持单独的 `.fbx` 或 `.vrca` 文件。
- 未与光影包或大型整合包一起测试。

## 自行构建

安装 Java 17 并运行 `./gradlew build`（Windows：`gradlew build`）。jar 位于 `build/libs`。

如果 `VRCAVATARS_TEST_DIR` 没有指向存放包的文件夹，真实形象的测试会被跳过。

## 法律信息

目前保留所有权利：你可以阅读代码并为自己构建；分发修改版之前请先询问。

粉丝项目，与 VRChat、Mojang、Microsoft 或 Vivecraft 无关。不包含任何形象。
