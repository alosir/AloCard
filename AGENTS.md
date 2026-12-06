# AloCard 工作区指令

## GitHub 自动同步（每次更新后必做）

任何代码/文档变更完成后，运行：

```bash
bash scripts/sync-github.sh "提交说明"
```

脚本自动 `git add -A` + commit + push 到 `git@github.com:alosir/AloCard.git`（main 分支，SSH 密钥已配置）。
不带参数时使用带时间戳的默认提交信息。

## 发布新版本

```bash
bash scripts/release.sh <versionName> <versionCode>   # 如：release.sh 1.1.0 2
```

脚本会：校验 `CHANGELOG.md` 已含该版本条目（缺失则退出）→ 更新 `android/gradle.properties` 版本号并回读校验 →
构建 Release APK → 复制到 `releases/` → 把官网 `website/index.html` 的静态回退版本号替换为新版本 →
打 `v<versionName>` 标签并推送 → 若环境变量 `GITHUB_TOKEN` 有效则自动创建 GitHub Release 并上传 APK，
否则输出网页端手动发布指引。

发版前记得在 `CHANGELOG.md` 顶部补充该版本的更新条目（格式见文件头注释；脚本会强制校验）。

## 官网与阿里云镜像（每次发版自动同步）

- **新功能必更清单（长期规则）**：每次新增功能或发版时，必须同步更新 ① 根 `README.md` 功能清单、
  ② 官网 `website/index.html`（本地维护，不入库；静态回退版本号由 `release.sh` 发版时自动更新）、
  ③ `CHANGELOG.md`；涉及架构或产品决策变化时，还须 ④ 在 `docs/adr/` 补 ADR 或更新既有 ADR 状态、
  ⑤ 同步 `PRODUCT.md` 能力口径。ADR 须在标题下标注状态行（有效 / 已被 vX.X.X 修订 / 已失效）。
  官网改完运行 `bash scripts/deploy-website.sh` 上线；发版时 `release.sh` 会自动部署，无需重复执行。
- 官网源码在本地 `website/`（**不入库**，已 gitignore），线上地址 <https://card.alosir.com>，
  托管在阿里云 ECS 的 `/var/www/card`（Apache vhost `card.alosir.com.conf`，
  `/download/` 为 APK 直链目录）。域名 `card.allosir.com` 在 vhost 中兼容保留（该域名尚未注册）。
- **敏感配置不入库**：ECS 实例 ID 等放在本地 `scripts/local-config.sh`（已 gitignore，
  模板 `scripts/local-config.example.sh`），`deploy-website.sh` 自动 source；也可用环境变量 `ALOCARD_ECS_INSTANCE` 覆盖。
- `scripts/release.sh` 发版后会自动调用 `scripts/deploy-website.sh <versionName>`：
  同步官网文件（md5 对比）并把 `releases/AloCard-v<X>.apk` 上传为
  `/var/www/card/download/AloCard-latest.apk`（及版本名副本），sha256 校验一致才算完成。
- 改了官网想单独上线：`bash scripts/deploy-website.sh`（不带版本号则只同步网页）。
- 设计源稿与三方向探索在 `website/design-demos/`（含 spec、方向卡、打磨日志、截图）。

## 仓库边界（开源准备，勿越界）

- **不上传**：产品设计与技术实施文档（`PRODUCT.md` `DESIGN.md` `CONTEXT.md` `docs/`）、`.impeccable/`、`.workbuddy/`、
  签名 keystore（`android/keystore/`）、构建产物与 APK（`releases/`）。
- 根目录 `README.md`、`CHANGELOG.md`、各子目录 README 正常维护并入库。
- 更新日志为单一事实来源：根 `CHANGELOG.md` 在构建时拷入应用 assets，应用内「更新日志」展示同一份内容。

## 工程要点

- 日期计算唯一事实来源是 `engine/dateEngine.js`；Kotlin 移植版必须与它行为一致（两侧同一组测试用例）。
- 金额一律「分」存 Long；日历日一律 epochDay 存 Long；任何日期推导只允许出现在 DateEngine。
- 构建：`cd android && ./gradlew assembleDebug`（JDK 用 Android Studio 自带 JBR 21）。
