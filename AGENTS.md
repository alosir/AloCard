# AloCard 工作区指令

## 工程规则

- 日期计算唯一事实来源是 `engine/dateEngine.js`；Kotlin 移植版必须与它行为一致，两侧共用同一组测试用例。
- 金额一律以「分」存 Long；日历日一律以 epochDay 存 Long；任何日期推导只允许出现在 DateEngine。
- 根目录 `README.md`、`CHANGELOG.md` 和各子目录 README 正常维护并入库。
- 更新日志以根 `CHANGELOG.md` 为单一事实来源，构建时拷入应用 assets，应用内「更新日志」展示同一份内容。

## 构建与测试

- JDK 使用 Android Studio 自带 JBR 21；Android SDK 使用 compileSdk 35。
- 构建：`cd android && ./gradlew assembleDebug`。
- 测试：`node --test engine/dateEngine.test.js`、`node android/run-jvm-tests.js test`。

## 仓库边界

- 产品设计与技术实施文档（`PRODUCT.md`、`DESIGN.md`、`CONTEXT.md`、`docs/`）、`.impeccable/`、`.workbuddy/`、签名 keystore（`android/keystore/`）、构建产物与 APK（`releases/`）留在本地，不提交到公开仓库。
- 不提交个人账单数据、账号密码、访问令牌、签名文件或本机配置。
