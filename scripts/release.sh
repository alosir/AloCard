#!/usr/bin/env bash
# AloCard 发版脚本。
# 用法：bash scripts/release.sh <versionName> <versionCode>
#   如：bash scripts/release.sh 1.1.0 2
# 前置：android/keystore/alocard-release.keystore 与 keystore.properties 已就位（见 android/README.md）
# 可选：环境变量 GITHUB_TOKEN 有效时自动创建 GitHub Release 并上传 APK；否则输出手动指引。
# 流程：CHANGELOG 条目校验 → 更新版本号（回读校验）→ 构建 Release APK → 归档 releases/
#       → 提交/打标签/推送 → GitHub Release → 更新官网静态回退版本号 → 同步阿里云。
set -euo pipefail
cd "$(dirname "$0")/.."

if [ $# -lt 2 ]; then
  echo "用法: bash scripts/release.sh <versionName> <versionCode>  （如 1.1.0 2）" >&2
  exit 1
fi
VERSION_NAME="$1"
VERSION_CODE="$2"
TAG="v${VERSION_NAME}"

# 0. 前置校验：CHANGELOG.md 必须已有当前版本条目且内容非空
#    （GitHub Release 说明与应用内「更新日志」弹窗文案均取自该段落，缺失会产生空 body 的 Release）
if ! grep -q "^## ${TAG}" CHANGELOG.md; then
  echo "错误：CHANGELOG.md 中找不到「## ${TAG}」条目。请先在 CHANGELOG.md 顶部补充该版本的更新内容再发版。" >&2
  exit 1
fi
if [ -z "$(awk -v tag="## ${TAG}" '
  index($0, tag) == 1 { p=1; next }
  p && /^## / { p=0 }
  p { print }
' CHANGELOG.md | tr -d '[:space:]')" ]; then
  echo "错误：CHANGELOG.md 中「## ${TAG}」条目内容为空。请补充更新内容后再发版。" >&2
  exit 1
fi
echo "→ CHANGELOG 校验通过：${TAG} 条目已存在"

# 1. 更新版本号（单一事实来源：android/gradle.properties）
sed -i "s/^alocard.versionName=.*/alocard.versionName=${VERSION_NAME}/" android/gradle.properties
sed -i "s/^alocard.versionCode=.*/alocard.versionCode=${VERSION_CODE}/" android/gradle.properties
# 回读校验：确认 sed 真正生效（属性名漂移或格式变化时 fail-fast，而不是带着旧版本号继续构建）
ACTUAL_NAME=$(grep '^alocard.versionName=' android/gradle.properties | cut -d= -f2- | tr -d '[:space:]')
ACTUAL_CODE=$(grep '^alocard.versionCode=' android/gradle.properties | cut -d= -f2- | tr -d '[:space:]')
if [ "$ACTUAL_NAME" != "$VERSION_NAME" ] || [ "$ACTUAL_CODE" != "$VERSION_CODE" ]; then
  echo "错误：android/gradle.properties 版本号回读校验失败（期望 ${VERSION_NAME}/${VERSION_CODE}，实际 ${ACTUAL_NAME:-空}/${ACTUAL_CODE:-空}）" >&2
  exit 1
fi
echo "→ 版本：versionName=${VERSION_NAME} versionCode=${VERSION_CODE}（已回读确认）"

# 2. 构建 Release APK
echo "→ 构建 Release APK…"
(cd android && JAVA_HOME="${JAVA_HOME:-F:/Program Files/Android/Android Studio/jbr}" ./gradlew assembleRelease --console=plain)

# 构建输出已重定向到项目所在盘根目录（NAS 同步盘会损坏构建产物，见 app/build.gradle.kts）
DRIVE=$(cd android && pwd -W | cut -c1)
APK_SRC="${DRIVE}:/AloCardBuild/app/outputs/apk/release/app-release.apk"
[ -f "$APK_SRC" ] || { echo "Release APK 未生成：$APK_SRC" >&2; exit 1; }

# 3. 归档到 releases/
mkdir -p releases
APK_OUT="releases/AloCard-${TAG}.apk"
cp "$APK_SRC" "$APK_OUT"
echo "→ APK：$APK_OUT（$(du -h "$APK_OUT" | cut -f1)）"

# 4. 提交版本变更 + 标签 + 推送
git add android/gradle.properties CHANGELOG.md
git commit -m "release: ${TAG}" || true
git push origin main
git tag -a "$TAG" -m "AloCard ${TAG}"
git push origin "$TAG"
echo "→ 已推送标签 ${TAG}"

# 5. GitHub Release（需要 token；公开仓库的读取不需要，创建需要）
if [ -n "${GITHUB_TOKEN:-}" ]; then
  echo "→ 创建 GitHub Release…"
  # Release 说明 = CHANGELOG 中当前版本的段落（应用内更新弹窗直接展示该文案）
  RELEASE_BODY=$(awk -v tag="## ${TAG}" '
    index($0, tag) == 1 { p=1; next }
    p && /^## / { p=0 }
    p { print }
  ' CHANGELOG.md)
  PAYLOAD=$(TAG="$TAG" RELEASE_BODY="$RELEASE_BODY" python -c \
    "import json,os;print(json.dumps({'tag_name':os.environ['TAG'],'name':'AloCard '+os.environ['TAG'],'body':os.environ['RELEASE_BODY'].strip()}))")
  RELEASE_ID=$(curl -s -X POST -H "Authorization: token ${GITHUB_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "$PAYLOAD" \
    https://api.github.com/repos/alosir/AloCard/releases | grep -o '"id": *[0-9]*' | head -1 | grep -o '[0-9]*')
  curl --http1.1 -fS -H "Expect:" -X POST -H "Authorization: token ${GITHUB_TOKEN}" \
    -H "Content-Type: application/vnd.android.package-archive" \
    --data-binary @"$APK_OUT" \
    "https://uploads.github.com/repos/alosir/AloCard/releases/${RELEASE_ID}/assets?name=AloCard-${TAG}.apk" \
    -o /dev/null -w "APK 上传：HTTP %{http_code}\n"
  echo "→ 完成：https://github.com/alosir/AloCard/releases/tag/${TAG}"
else
  echo ""
  echo "未设置 GITHUB_TOKEN（或已失效）。请二选一："
  echo "  1) 在浏览器打开 https://github.com/alosir/AloCard/releases/new?tag=${TAG} 上传 $APK_OUT"
  echo "  2) 提供有效 PAT 后重跑本脚本自动发布"
fi

# 6. 更新官网下载按钮的静态回退版本号（website/index.html 中 id="ver"/"ver2" 两处，
#    仅在前端 JS 拉取 latest release 失败时展示，但也必须与本次发布版本一致）
SITE_INDEX="website/index.html"
SITE_VER_COUNT=$(grep -cE 'id="ver2?">v[0-9.]+' "$SITE_INDEX" || true)
if [ "$SITE_VER_COUNT" -eq 0 ]; then
  echo "错误：$SITE_INDEX 中未找到 id=\"ver\"/\"ver2\" 的版本号文本，官网结构可能已变更，请人工核对后再发版。" >&2
  exit 1
fi
sed -i -E "s/(id=\"ver2?\">)v[0-9.]+/\1v${VERSION_NAME}/g" "$SITE_INDEX"
# 替换后校验：版本号位总数不变，且每一处都已是新版本（无旧版本残留）
SITE_VER_TOTAL=$(grep -oE 'id="ver2?">v' "$SITE_INDEX" | wc -l | tr -d ' ')
SITE_VER_UPDATED=$(grep -oE "id=\"ver2?\">v${VERSION_NAME}" "$SITE_INDEX" | wc -l | tr -d ' ')
if [ "$SITE_VER_TOTAL" -ne "$SITE_VER_COUNT" ] || [ "$SITE_VER_UPDATED" -ne "$SITE_VER_COUNT" ]; then
  echo "错误：$SITE_INDEX 版本号替换校验失败（替换前 ${SITE_VER_COUNT} 处；替换后共 ${SITE_VER_TOTAL} 处版本号，其中 ${SITE_VER_UPDATED} 处为 v${VERSION_NAME}）" >&2
  exit 1
fi
echo "→ 官网回退版本号已更新为 v${VERSION_NAME}（${SITE_VER_COUNT} 处）"

# 7. 同步 APK 与官网到阿里云（card.alosir.com，每次发版必做）
echo "→ 同步 APK 与官网到阿里云…"
if bash scripts/deploy-website.sh "$VERSION_NAME"; then
  echo "→ 阿里云镜像已更新：https://card.alosir.com/download/AloCard-latest.apk"
else
  echo "⚠ 阿里云同步失败（GitHub Release 已完成）。请手动补跑：bash scripts/deploy-website.sh $VERSION_NAME" >&2
  exit 1
fi
