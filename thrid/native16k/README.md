# 重建 arm64 原生库

日常 Gradle 构建直接使用 `app/src/main/jniLibs/arm64-v8a` 的两个文件。升级依赖时需要同时核对 JNI 接口和原生库。以下命令在项目根目录用 PowerShell 执行，使用空的临时构建目录、NDK r28c、CMake 3.22.1 和 Git。

WCDB 使用 Tencent/wcdb v1.0.8 自带的 SQLCipher 和 libcrypto。补丁处理新版 NDK 的 strerror_r 声明、VERSION 文件与标准头文件冲突及未提供的构建标记。数据库格式、密钥派生参数和数据库页大小均保持原值。

Mars 使用 Tencent/mars 的 Xlog 1.2.5 静态链接 C++ 运行库。补丁处理 Windows 链接参数引号和未定义的导出符号。两份补丁均允许旧源码产生编译警告。

```powershell
$root = $PWD.Path
$patch = "$root/thrid/native16k"
$dest = "$root/app/src/main/jniLibs/arm64-v8a"
$ndk = "$env:ANDROID_HOME/ndk/28.2.13676358"
$cm = "$env:ANDROID_HOME/cmake/3.22.1/bin"
New-Item -ItemType Directory "$root/app/build/rebuild16k"
Set-Location "$root/app/build/rebuild16k"

git clone --filter=blob:none --no-checkout https://github.com/Tencent/wcdb.git
git -C wcdb checkout --detach 336d399bd7fa3a782edbfa820a47c6f9b607c18a
git -C wcdb apply "$patch/wcdb.patch"
Push-Location wcdb/android
& "$ndk/ndk-build.cmd" -j6 NDK_PROJECT_PATH=. "NDK_APPLICATION_MK=$PWD/Application.mk" APP_ABI=arm64-v8a APP_PLATFORM=android-23 APP_STL=c++_static APP_SUPPORT_FLEXIBLE_PAGE_SIZES=true
Copy-Item libs/arm64-v8a/libwcdb.so $dest
Pop-Location

git clone --filter=blob:none --no-checkout https://github.com/Tencent/mars.git
git -C mars checkout --detach 209695fc1fa39819211b29b460ddb9b653f2cb04
git -C mars apply "$patch/mars.patch"
Push-Location mars/mars
& "$cm/cmake.exe" -S . -B out -G Ninja "-DCMAKE_MAKE_PROGRAM=$cm/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-23 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384,-z,common-page-size=16384" "-DCMAKE_CXX_FLAGS=-D_LIBCPP_ENABLE_CXX17_REMOVED_AUTO_PTR -D_LIBCPP_ENABLE_CXX17_REMOVED_UNARY_BINARY_FUNCTION" -DCRYPT_LIB=crypto -DSSL_LIB=ssl
& "$cm/ninja.exe" -C out -j6 marsxlog
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded -o "$dest/libmarsxlog.so" out/libmarsxlog.so
Pop-Location
Set-Location $root
```

构建 APK 后运行 `python ci/check_alignment.py app/build/outputs/apk/dev/debug/app-dev-debug.apk`。在 `adb shell getconf PAGE_SIZE` 输出 16384 的设备上验证冷启动、数据库打开、进入后台和恢复。旧版 WCDB 和 Xlog 的加载段对齐检查可以通过，运行时却会因 RELRO 页覆盖可写数据触发 SIGSEGV。
