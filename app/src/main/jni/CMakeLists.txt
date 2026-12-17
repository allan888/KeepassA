cmake_minimum_required(VERSION 3.4.1)

# 仅 ARM 目标需要限制非对齐内存访问，x86 和 x86_64 不支持这些选项。
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -mstrict-align")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -mno-unaligned-access")
endif()
# 设置链接器标志（强制 16KB 页面对齐）
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384,-z,common-page-size=16384")

# KeepassLib JNI sources from this repository at 0ae1f27a (before modularization).
add_subdirectory(argon2)
add_subdirectory(final_key)

add_library(
        keepassA SHARED
        encrypt_str.cpp
        aes/aes_cbc.c
        aes/aes_core.c
        aes/aes_ecb.c
        aes/cbc128.c
)

#find_library(
#        aesUtil
#        final_key
#)
