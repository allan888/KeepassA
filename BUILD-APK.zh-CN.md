# KeepassA Fork 的 OneDrive 配置和 APK 构建

## Android Studio 本地导入

直接打开包含 `settings.gradle` 的根目录。使用 Android SDK 35、CMake 3.22.1 和 JDK 21 或 JDK 17。默认 NDK 与 CI 一致，为 28.2.13676358。请检查本机 `local.properties` 中的 `ndkVersion` 是否覆盖了默认版本。

导入无需运行 `ci/prepare.py`。未配置 `storeFile` 时，Debug 使用默认调试签名，Release 不签名。调试证书与下方登记的发布证书不同，测试 OneDrive 登录时需要为调试签名单独配置回调。未提供 `google-services.json` 时跳过 Google Services 和 Crashlytics 插件。

## 16 KB 内存页

默认 Debug 和 Release 均打包 arm64-v8a。KeepassLib 0.4.0 的 Argon2 和 final-key 由本仓库历史版本 `0ae1f27a` 的 JNI 源码重新编译。构建后运行 `python ci/check_alignment.py app/build/outputs/apk/dev/debug/app-dev-debug.apk`，检查 64 位原生库的 ELF 加载段和 APK 内未压缩库的偏移。发布流程会自动检查。

WCDB 和 Mars Xlog 的原版 arm64 库在 16 KB 设备上会因 RELRO 保护范围覆盖可写数据而崩溃。重新编译的库放在 `app/src/main/jniLibs/arm64-v8a`，对应的源码版本、补丁和构建步骤见 [原生库构建说明](thrid/native16k/README.md)。

如需原有的 x86、x86_64 和 armeabi-v7a 调试包，可在 Gradle 命令中添加 `-PlegacyDebugAbis=true`。其中 WCDB 的 x86_64 库只支持 4 KB 内存页。

## Microsoft Entra

在应用注册中打开对应的应用。此 fork 使用个人 Microsoft 账户。客户端 ID 是公开标识符，无需创建客户端密码。

| 项目 | 这份 fork 的默认值 |
| --- | --- |
| 应用程序（客户端）ID | `13678a9d-36dc-4b31-89a0-929f0db00fe1` |
| Android 包名 | `io.github.ldkfinal108888max.kpa` |
| Android 签名哈希（Base64） | `BUlau5o+JZwSYlofUA7BSV2gf/E=` |
| 应用内的回调 URI | `msauth://io.github.ldkfinal108888max.kpa/BUlau5o%2BJZwSYlofUA7BSV2gf%2FE%3D` |
| Microsoft Graph 委托权限 | `User.Read` 和 `Files.ReadWrite.AppFolder` |

1. 在 [Microsoft Entra](https://entra.microsoft.com/) 的「应用注册」中选择应用，进入「身份验证」，添加 Android 平台。填写包名和原始签名哈希，包括末尾的等号，保存配置。表中 URI 是编码后的应用配置，不能填入签名哈希栏。
2. 在「API 权限」中添加上表的两个 Microsoft Graph 委托权限。个人账号在首次登录时按页面提示授权。
3. 登录后在新应用的 OneDrive 专用目录用测试库验证新建、刷新、修改、重新下载和解锁。旧应用的专用文件夹与新注册的应用彼此独立。不要公开上传原始调试日志。

## 首次设置签名

本仓库使用第 6、7 版相同的 Android 签名密钥，证书 SHA-256 为 `a04270525083a9acab2dd981714f963031970f803f83ad5802734ccf9629c931`。证书和指纹可公开，私钥及密码必须保密。

1. 在 [Settings → Environments](https://github.com/ldkfinal108888-max/KeepassA/settings/environments) 创建或选择 `android-signing`。
2. 将 Deployment branches and tags 设为 Selected branches and tags。只添加 Branch 规则 `master`。自动发布无需每次人工审批。
3. 在该环境的 Environment secrets 中添加下表的两项。请勿放在 Variables 或提交到仓库。若已在仓库级别设置同名密钥，请先迁移并验证，再移除多余副本。
4. 限制能够修改 master、工作流和环境设置的人员。建议为 master 启用分支保护，禁止强制推送，审查工作流变更。保留一份受保护的离线备份。

| Secret | 内容 |
| --- | --- |
| `ANDROID_KEYSTORE_B64` | 原 PKCS12 密钥库的 Base64 文本，别名为 `keepassa` |
| `ANDROID_KEYSTORE_PASSWORD` | 该密钥库的密码，私钥密码与之相同 |

Base64 是编码，不提供加密。签名任务仍需在运行时访问私钥。能修改受信任工作流的人可能读取密钥或签署恶意更新。若要求私钥在运行时也不可导出，需改用支持原密钥导入的硬件或远程签名服务。

## 自动发布

- 向 master 推送工作流所列的项目改动，或在 [Actions](https://github.com/ldkfinal108888-max/KeepassA/actions/workflows/build-apk.yml) 选择 master 并点击 Run workflow。其他分支、标签及拉取请求不会触发这套自动签名。
- 编译任务在独立机器运行 OneDrive 和自动填充测试，生成未签名包并检查回调配置。签名任务不检出源码，仅签名步骤读取密钥。它先核对原证书指纹，在内存文件系统中临时处理密钥，完成后清理，再验签。
- 发布任务核对 SHA-256 后将 `KeepassA-arm64.apk` 和 `SHA256SUMS` 发布到 [Releases](https://github.com/ldkfinal108888-max/KeepassA/releases)，再下载核对。APK 版本名和发布说明取自同一提交的 `version_log_zh_CN.md` 顶部版本，标签格式为 `v2.8.2`。同版本再次构建会保留已发布的文件。versionCode 为 100005 加运行编号，重试同一构建保持版本号。
- 缺少密钥、证书不符或验签失败会阻止发布。修正配置后可对最近一次构建选择 Re-run failed jobs。如果临时产物已过期，重新运行全部任务。不要安装 unsigned-internal 临时构建产物。
- 仅发布任务使用 GitHub 临时令牌的 contents: write 权限。无需将个人访问令牌写入 Secrets。仓库规则必须允许该令牌创建发布标签和 Release。

构建使用 JDK 17、Android SDK 35 和 ARM64。CI 工作目录会禁用 Firebase 上报、混淆及资源压缩。上游指定的四个内部组件 0.4.3 版未在 Maven Central 提供，本地和 CI 均采用公开的 0.4.0 版，接口适配已包含在源码中。请先用无真实凭据的测试库验证。

参考 [GitHub 部署环境](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)、[Android 应用签名](https://developer.android.com/studio/publish/app-signing) 和 [MSAL Android 配置](https://learn.microsoft.com/en-us/entra/msal/android/msal-configuration)。
