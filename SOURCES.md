# 来源与改动

- [三月七助手 Android](https://github.com/moesnow/March7thAssistant/tree/d6dc741f7d7192fde75a6547e813a269893108c6/Android)，moesnow 及贡献者，GPL-3.0。保留 Gradle Wrapper，移植 WebCloudHost 的 UA 生成方式和 webcloud/bridge.js 的可见性检查、逻辑坐标与鼠标键盘事件构造。替换星铁页面选择器、任务、更新服务和 UI，改用 Kotlin 任务执行、OpenCV 识别和本机中文 OCR。
- [BetterGI](https://github.com/babalae/better-genshin-impact/tree/1395748400f77682ca59be2f91e0de4e40a41b6f/BetterGenshinImpact)，babalae 及贡献者，GPL-3.0。使用 Resources/JavaScript/ys-input-inject.js、AutoTrackPath/Assets/tp.json、Common/Element、QuickTeleport、AutoFishing、AutoMusicGame、AutoWood、AutoEat、AutoPick 等识别模板。保留原版六份冒险家协会路线、四份合成台路线与 combat_avatar.json。参考 ClaimEncounterPointsRewardsTask、AutoDomainTask、CombatCommand、MiniMapMatchConfig 的流程与坐标。Android 端实现了受限的脚本解释器和云画面适配，不包含 Windows .NET 运行时。
- [BetterGI Pocket](https://github.com/babalae/bettergi-pocket/tree/645a323eda70339b2560a5bf3e4565cccf29c609/app/src/main/assets/recognition)。手机端参考 AutoSkip、Pathing 的标定、识别和输入思路。使用 chat_icon.png、talk_history.png、main_paimon.png 三张模板。使用应用内 PixelCopy 和 WebView 触摸派发，拾取增加材料名筛选。
- [BetterGI.Assets.Map 1.0.26](https://www.nuget.org/packages/BetterGI.Assets.Map/1.0.26)。提瓦特 366 个图层的描述、彩色地图、灰度底图，另包含 Teyvat_0_256_SIFT.kp.bin 与 Teyvat_0_256_SIFT.mat.png。构建程序锁定 SHA-256 为 `bfe9fa05e5817e2d92510a5bcb5443adab710c02fa4ef886c18df9563559b833`。
- [BetterGI 脚本仓库](https://github.com/babalae/bettergi-scripts-list/tree/82ab72887726d8ebcdfa972c5fa7b286c1a89131/repo)。离线路线保留 JSON 内的作者与说明，战斗策略保留原文注释。资源、脚本、游戏名称与图像权利均归相应作者或权利人所有。

原网页入口为[云·原神](https://ys.mihoyo.com/cloud/)及[网易云游戏](https://cg.163.com/)。
