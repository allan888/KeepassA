# KeepassA-Lite 代码导读

第一次读代码，建议跟着一次“打开已有库 → 修改条目 → 同步”走。先看 [OpenDbFragment](app/src/main/java/com/lyy/keepassa/view/launcher/OpenDbFragment.kt) 在哪里发起开库，再看 [KdbOpenService](app/src/main/java/com/lyy/keepassa/service/feat/KdbOpenService.kt) 如何建立会话，最后看 [KdbHandlerService](app/src/main/java/com/lyy/keepassa/service/feat/KdbHandlerService.kt) 如何写回文件。

## 1. 项目边界

[settings.gradle](settings.gradle) 决定实际参与构建的模块。Android Studio 中的 `devDebug` 由 `dev` 渠道和 `debug` 构建类型组成。

| 位置 | 职责 |
| --- | --- |
| [app](app/build.gradle) | Android 主应用。主要使用 Kotlin，部分 Java，界面使用 XML、Data Binding 和 View Binding。 |
| [thrid/Sardine](thrid/Sardine) | WebDAV 客户端库。目录名在仓库中拼作 `thrid`。 |
| [thrid/EasyProtector](thrid/EasyProtector) | 环境检测相关代码与原生库 `antitrace`。 |
| [app/src/main/jni](app/src/main/jni/CMakeLists.txt) | 应用自己的原生库 `keepassA`，包含 C/C++ 和 AES 源文件。 |
| [libs.versions.toml](libs.versions.toml) 与 [app/build.gradle](app/build.gradle) | 依赖与版本。KeepassLib、KPAFrame、KeepassIcon 和 UIWidget 由 app 直接声明。查看 `com.keepassdroid` 里的底层实现可从 Android Studio 的 External Libraries 进入。 |
| [ci/prepare.py](ci/prepare.py) 与 [发布工作流](.github/workflows/build-apk.yml) | 在 CI 临时工作区准备构建、测试和发布。日常导入见[本地构建说明](BUILD-APK.zh-CN.md)。 |

`VersionManager` 在 settings 中已注释。主源码位于 [com/lyy/keepassa](app/src/main/java/com/lyy/keepassa)，代码命名空间为 `com.lyy.keepassa`，安装包名为 `io.github.ldkfinal108888max.kpa`。查类用前者，核对安装包和 OneDrive 回调用后者。

## 2. 数据在哪里

| 数据 | 代码入口 | 读代码时关注 |
| --- | --- | --- |
| 当前打开的 KeePass 库 | [BaseApp.java](app/src/main/java/com/lyy/keepassa/base/BaseApp.java) | `KDB` 指向当前数据库，`KDB.pm` 管理条目和分组。先检查 `KDB` 是否为空，以及 `isLocked`。 |
| 应用自己的 Room 数据库 | [AppDatabase](app/src/main/java/com/lyy/keepassa/dao/AppDatabase.kt)、[entity](app/src/main/java/com/lyy/keepassa/entity) | `keepassA.db` 保存开库历史、条目记录、搜索记录、云服务信息和快速解锁记录。当前库对应的历史记录是 `BaseApp.dbRecord`。 |
| 设置与偏好 | [KpaSdkService](app/src/main/java/com/lyy/keepassa/service/feat/KpaSdkService.kt)、[KVStorage](app/src/main/java/com/lyy/keepassa/util/KVStorage.kt)、[设置页](app/src/main/java/com/lyy/keepassa/view/setting) | 初始化 MMKV，也有通过 SharedPreferences 读取的设置。 |
| 云端文件 | [DbSynUtil](app/src/main/java/com/lyy/keepassa/util/cloud/DbSynUtil.kt)、[ICloudUtil](app/src/main/java/com/lyy/keepassa/util/cloud/ICloudUtil.kt) | 先确认存储类型、当前库记录和云端路径，再看下载、比对和上传结果。 |

## 3. 跟一次完整操作

### 启动与解锁

1. [AndroidManifest.xml](app/src/main/AndroidManifest.xml) 注册 `BaseApp` 和桌面入口 [LauncherActivity](app/src/main/java/com/lyy/keepassa/view/launcher/LauncherActivity.kt)。`BaseApp.onCreate()` 初始化框架和 ARouter，通过 [ServiceRouter](app/src/main/java/com/lyy/keepassa/router/ServiceRouter.kt) 获取 `KpaSdkService`。
2. [LauncherModule](app/src/main/java/com/lyy/keepassa/view/launcher/LauncherModule.kt) 读取历史和解锁配置。[ChangeDbFragment](app/src/main/java/com/lyy/keepassa/view/launcher/ChangeDbFragment.kt) 按来源选择 `OpenAFSDelegate`、`OpenOneDriveDelegate` 等文件选择逻辑。[OpenDbFragment](app/src/main/java/com/lyy/keepassa/view/launcher/OpenDbFragment.kt) 负责已有库的解锁交互。
3. `KdbOpenService.openDb()` 按库记录分流。本地 AFS 直接进入 `openDbFile()`，Dropbox、WebDAV、OneDrive 先走各自的云端处理。底层调用 `KDBHandlerHelper.openDb()`。
4. 成功后更新 `BaseApp.KDB`、锁定状态和收藏缓存，随后通过 `openDbFlow` 返回结果。`OpenDbFragment.listenerOpenDb()` 普通启动时进入首页，自动填充启动时交回相应代理。
5. 新建库从 [CreateDbActivity](app/src/main/java/com/lyy/keepassa/view/create/CreateDbActivity.kt) 和 [CreateDbModule](app/src/main/java/com/lyy/keepassa/view/create/CreateDbModule.kt) 开始，继续追踪 `KdbOpenService.createDb()`。

**注意**　选择页和 [CloudUtilFactory](app/src/main/java/com/lyy/keepassa/util/cloud/CloudUtilFactory.kt) 中有 Google Drive，但当前 `KdbOpenService.openDb()` 没有对应分支。排查该功能时要单独确认调用路径。

### 浏览与编辑

[MainActivity](app/src/main/java/com/lyy/keepassa/view/main/MainActivity.kt) 通过 [FragmentRouter](app/src/main/java/com/lyy/keepassa/router/FragmentRouter.kt) 组装首页和列表。首页由 [HomeModule.getRootEntry()](app/src/main/java/com/lyy/keepassa/view/main/HomeModule.kt) 加载根目录，历史和 TOTP 复用 [EntryListFragment](app/src/main/java/com/lyy/keepassa/view/main/EntryListFragment.kt)，以不同的 type 区分。

| 操作 | 调用路径 |
| --- | --- |
| 查看条目 | [EntryDetailActivityNew](app/src/main/java/com/lyy/keepassa/view/detail/EntryDetailActivityNew.kt) → [EntryDetailModule](app/src/main/java/com/lyy/keepassa/view/detail/EntryDetailModule.kt) → [字段卡片](app/src/main/java/com/lyy/keepassa/view/detail/card) |
| 新增条目 | [CreateEntryActivity](app/src/main/java/com/lyy/keepassa/view/create/entry/CreateEntryActivity.kt) → [CreateEntryHandler](app/src/main/java/com/lyy/keepassa/view/create/entry/CreateEntryHandler.kt) → 选择分组 → [CreateEntryModule.updateEntryGroupIdAndSave()](app/src/main/java/com/lyy/keepassa/view/create/entry/CreateEntryModule.kt) → `createEntry()` 和 `saveOnly()` |
| 修改条目 | 同一个编辑页 → [ModifyEntryHandler.saveDb()](app/src/main/java/com/lyy/keepassa/view/create/entry/ModifyEntryHandler.kt) → `saveOnly()` |
| 移动、删除、收藏 | [KdbHandlerService](app/src/main/java/com/lyy/keepassa/service/feat/KdbHandlerService.kt) 的 `moveEntry()`、`deleteEntry()`、`collection()`。界面未刷新时追踪 `entryStateChangeFlow`、`groupStateChangeFlow` 和 `collectionStateFlow`。 |

### 保存与云同步

编辑后本地已生效、另一台设备看不到时，按下表定位触发点。

| 触发点 | 实际行为 |
| --- | --- |
| 编辑页调用 `saveOnly()` | 写入当前库文件并发出保存事件。此方法不调用云上传。 |
| 首页调用 `HomeModule.syncDb()` | 调用 `saveDbByForeground()`，默认开启上传。 |
| 应用进入后台 | [KpaSdkService.listenerAppBackground()](app/src/main/java/com/lyy/keepassa/service/feat/KpaSdkService.kt) 调用 `saveDbByBackground(true)`。编辑页进入后台时跳过，库为空或已锁定时也会提前返回。 |

[DbSynUtil.uploadSyn()](app/src/main/java/com/lyy/keepassa/util/cloud/DbSynUtil.kt) 对本地 AFS 直接返回成功。新建云库只执行上传，已有云库依次进入 [检查](app/src/main/java/com/lyy/keepassa/util/cloud/interceptor/DbSyncCheckInterceptor.kt) → [比对](app/src/main/java/com/lyy/keepassa/util/cloud/interceptor/DbSyncCompareInterceptor.kt) → [上传](app/src/main/java/com/lyy/keepassa/util/cloud/interceptor/DbSyncUploadInterceptor.kt)。冲突处理看 [DbMergeDelegate.compareDb()](app/src/main/java/com/lyy/keepassa/util/cloud/interceptor/DbMergeDelegate.kt)。

OneDrive 登录和账号状态看 [OneDriveUtil](app/src/main/java/com/lyy/keepassa/util/cloud/OneDriveUtil.kt)，网络接口看 [ondrive/MsalApi.kt](app/src/main/java/com/lyy/keepassa/ondrive/MsalApi.kt)，回调配置看 [res/raw](app/src/main/res/raw) 和 Manifest。仓库中的包名拼作 `ondrive`。

## 4. 系统自动填充

[AutoFillService](app/src/main/java/com/lyy/keepassa/service/autofill/AutoFillService.kt) 是独立的系统入口，可直接从这里调试。

- **请求填充**　`onFillRequest()` 使用 [StructureParser](app/src/main/java/com/lyy/keepassa/service/autofill/StructureParser.kt) 解析表单。需要认证时转入开库或快速解锁。已解锁时由 [KDBAutoFillRepository](app/src/main/java/com/lyy/keepassa/service/autofill/datasource/KDBAutoFillRepository.kt) 按包名或域名匹配。没有匹配结果时进入 [AutoFillEntrySearchActivity](app/src/main/java/com/lyy/keepassa/view/search/AutoFillEntrySearchActivity.kt)。
- **请求保存**　`onSaveRequest()` 提取表单信息。需要认证时先走 `LauncherActivity.authAndSaveDb()`，已解锁时走 `CreateEntryActivity.authAndSaveDb()`。
- **输入法**　[InputIMEService](app/src/main/java/com/lyy/keepassa/service/input/InputIMEService.kt) 是另一个系统入口。输入法候选条问题从 [service/input](app/src/main/java/com/lyy/keepassa/service/input) 看起。

## 5. 按需求找代码

| 需求 | 推荐入口 |
| --- | --- |
| 修改页面和文案 | [布局](app/src/main/res/layout)、[默认字符串](app/src/main/res/values/strings.xml)、[页面目录](app/src/main/java/com/lyy/keepassa/view) |
| 查找页面跳转或服务实例 | [router](app/src/main/java/com/lyy/keepassa/router) 下的 ActivityRouter、FragmentRouter、DialogRouter、ServiceRouter，以及 [KpaUtil](app/src/main/java/com/lyy/keepassa/util/KpaUtil.kt) 的懒加载属性 |
| 搜索与历史记录 | [SearchModule](app/src/main/java/com/lyy/keepassa/view/search/SearchModule.kt)、[SearchDao](app/src/main/java/com/lyy/keepassa/dao/SearchDao.kt) |
| 自动锁定与快速解锁 | [AutoLockDbUtil](app/src/main/java/com/lyy/keepassa/util/AutoLockDbUtil.kt)、[QuickUnlockActivity](app/src/main/java/com/lyy/keepassa/view/main/QuickUnlockActivity.kt)、[QuickUnLockUtil](app/src/main/java/com/lyy/keepassa/util/QuickUnLockUtil.java) |
| 动态验证码与密码生成 | [util/totp](app/src/main/java/com/lyy/keepassa/util/totp) 中的各格式转换器、TokenCalculator，以及 [PasswordBuildUtil](app/src/main/java/com/lyy/keepassa/util/PasswordBuildUtil.kt) |
| 验证改动 | [本地单元测试](app/src/test/java/com/lyy/keepassa) 包含 OneDrive、小米自动填充策略等测试。[设备测试](app/src/androidTest/java/com/lyy/keepassa) 包含数据库、自动填充和 OTP 测试。 |
