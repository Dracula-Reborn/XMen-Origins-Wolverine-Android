cmake_minimum_required(VERSION 3.25)
project(x360_universal_android LANGUAGES C CXX ASM)


# === X360 Android Studio: Force Full -O3 ARM64 Performance ===
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG -fomit-frame-pointer")
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG -fomit-frame-pointer")
add_compile_options(-O3 -DNDEBUG -fomit-frame-pointer)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(PROJECT_SOURCE_DIR "${REXGLUE_ROOT}")
set(REXGLUE_ENABLE_TRACY OFF)
set(REXGLUE_ENABLE_PERF_COUNTERS ON)
set(REXGLUE_GPU_D3D12 OFF)
set(CMAKE_INSTALL_INCLUDEDIR include)

add_compile_definitions(REXGLUE_BUILD_CONFIG="Release" VK_USE_PLATFORM_ANDROID_KHR NDEBUG)
add_compile_options(-fno-strict-aliasing -ffp-model=fast -fno-char8_t -O3 "SHELL:-Xclang -ftype-visibility=default")

include("${REXGLUE_ROOT}/cmake/rex_pch.cmake")
include("${REXGLUE_ROOT}/cmake/rex_header_set.cmake")
include("${REXGLUE_ROOT}/cmake/rex_version.cmake")
include("${REXGLUE_ROOT}/cmake/rexglue_target.cmake")
include("${REXGLUE_ROOT}/cmake/rexglue_module.cmake")
include("${REXGLUE_ROOT}/cmake/rexglue_metadata.cmake")
include("${REXGLUE_ROOT}/cmake/rexglue_init_audit.cmake")
include("${REXGLUE_ROOT}/cmake/rexglue_physical_offset.cmake")
rexglue_cpu_flags(REXGLUE_CPU_FLAGS)
add_compile_options(${REXGLUE_CPU_FLAGS} -march=armv8.2-a+dotprod+lse+fp16+rcpc)

set(REXGLUE_DERIVED_MAJOR 0)
set(REXGLUE_DERIVED_MINOR 11)
set(REXGLUE_DERIVED_PATCH 0)
set(REXGLUE_DERIVED_TWEAK 0)
set(REXGLUE_FULL_VERSION "0.11.0-x360-android")
set(REXGLUE_BUILD_IDENTITY "${REXGLUE_FULL_VERSION}")
set(REXGLUE_NUMERIC_VERSION "0.11.0")
set(REXGLUE_FLOOR_VERSION "0.11.0")
set(REXGLUE_VERSION_CHANNEL "x360-android")
set(REX_PLATFORM "linux-arm64")
string(TIMESTAMP REXGLUE_BUILD_TIMESTAMP "%Y%m%d_%H%M")
configure_file("${REXGLUE_ROOT}/include/rex/version.h.in" "${PROJECT_BINARY_DIR}/include/rex/version.h" @ONLY)
configure_file("${REXGLUE_ROOT}/src/base/build_stamp.cpp.in" "${PROJECT_BINARY_DIR}/generated/base/build_stamp.cpp" @ONLY)

set(DEPS "${REXGLUE_ROOT}/thirdparty")
set(U_ANDROID "${X360_TPL_DIR}/src/platform")

# Third-party libraries
set(SPDLOG_BUILD_SHARED OFF CACHE BOOL "" FORCE)
set(SPDLOG_BUILD_PIC ON CACHE BOOL "" FORCE)
set(SPDLOG_USE_STD_FORMAT ON CACHE BOOL "" FORCE)
set(SPDLOG_DISABLE_DEFAULT_LOGGER ON CACHE BOOL "" FORCE)
set(SPDLOG_BUILD_EXAMPLE OFF CACHE BOOL "" FORCE)
set(SPDLOG_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(SPDLOG_BUILD_BENCH OFF CACHE BOOL "" FORCE)
set(SPDLOG_INSTALL OFF CACHE BOOL "" FORCE)
set(SPDLOG_SYSTEM_INCLUDES ON CACHE BOOL "" FORCE)
add_subdirectory("${DEPS}/spdlog" spdlog)
target_compile_options(spdlog PRIVATE -w)

set(XXHASH_BUILD_XXHSUM OFF CACHE BOOL "" FORCE)
set(XXHASH_BUNDLED_MODE ON CACHE BOOL "" FORCE)
add_subdirectory("${DEPS}/xxHash/cmake_unofficial" xxhash)
target_compile_options(xxhash PRIVATE -w)

set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TESTS OFF CACHE BOOL "" FORCE)
add_subdirectory("${DEPS}/sdl3" sdl3 EXCLUDE_FROM_ALL)

foreach(dep tomlplusplus simde renderdoc)
    add_library(${dep} INTERFACE)
endforeach()
target_include_directories(tomlplusplus SYSTEM INTERFACE "${DEPS}/tomlplusplus/include")
target_include_directories(simde INTERFACE "${DEPS}/simde" "${DEPS}/simde/simde")
target_include_directories(renderdoc INTERFACE "${DEPS}/renderdoc")

# Vulkan headers & VMA for rexgpu-xenos-vulkan
add_library(Vulkan::Headers INTERFACE IMPORTED)
set_target_properties(Vulkan::Headers PROPERTIES INTERFACE_INCLUDE_DIRECTORIES "${X360_PLUME_CONTRIB}/Vulkan-Headers/include")
add_library(rex-vma INTERFACE)
target_include_directories(rex-vma INTERFACE "${X360_PLUME_CONTRIB}/VulkanMemoryAllocator/include" "${X360_PLUME_CONTRIB}/Vulkan-Headers/include")

# glslang for SPIR-V shader translation
set(ENABLE_OPT OFF CACHE BOOL "" FORCE)
set(ENABLE_RTTI ON CACHE BOOL "" FORCE)
set(ENABLE_GLSLANG_BINARIES OFF CACHE BOOL "" FORCE)
set(ENABLE_SPVREMAPPER OFF CACHE BOOL "" FORCE)
set(ENABLE_HLSL OFF CACHE BOOL "" FORCE)
set(BUILD_EXTERNAL OFF CACHE BOOL "" FORCE)
set(SKIP_GLSLANG_INSTALL ON CACHE BOOL "" FORCE)
set(ENABLE_CTEST OFF CACHE BOOL "" FORCE)
add_subdirectory("${DEPS}/glslang" glslang)
if(NOT TARGET glslang::SPIRV AND TARGET SPIRV)
    add_library(glslang::SPIRV ALIAS SPIRV)
endif()

add_library(mspack STATIC "${DEPS}/libmspack/libmspack/mspack/lzxd.c")
target_include_directories(mspack PUBLIC "${DEPS}/libmspack/libmspack/mspack")
target_compile_options(mspack PRIVATE -w)

set(EXCRYPT_DIR "${DEPS}/excrypt/src")
add_library(excrypt STATIC
    ${EXCRYPT_DIR}/excrypt_aes.c ${EXCRYPT_DIR}/excrypt_bn.c ${EXCRYPT_DIR}/excrypt_bn_key.cpp
    ${EXCRYPT_DIR}/excrypt_bn_mod.cpp ${EXCRYPT_DIR}/excrypt_bn_pkcs1.cpp ${EXCRYPT_DIR}/excrypt_bn_sig.c
    ${EXCRYPT_DIR}/excrypt_des.c ${EXCRYPT_DIR}/excrypt_ecc.c ${EXCRYPT_DIR}/excrypt_md5.c
    ${EXCRYPT_DIR}/excrypt_mem.cpp ${EXCRYPT_DIR}/excrypt_parve.c ${EXCRYPT_DIR}/excrypt_rc4.c
    ${EXCRYPT_DIR}/excrypt_rotsum.c ${EXCRYPT_DIR}/excrypt_sha.c ${EXCRYPT_DIR}/excrypt_sha2.c
    ${EXCRYPT_DIR}/rijndael.c)
target_include_directories(excrypt PUBLIC "${EXCRYPT_DIR}")
set_source_files_properties(${EXCRYPT_DIR}/excrypt_bn_key.cpp ${EXCRYPT_DIR}/excrypt_bn_mod.cpp
    ${EXCRYPT_DIR}/excrypt_bn_pkcs1.cpp ${EXCRYPT_DIR}/excrypt_mem.cpp
    PROPERTIES COMPILE_OPTIONS "-include;cstring;-include;algorithm")
set_source_files_properties(${EXCRYPT_DIR}/excrypt_sha2.c PROPERTIES COMPILE_OPTIONS "-Dmin(a,b)=((a)<(b)?(a):(b))")
target_compile_options(excrypt PRIVATE -w)

add_library(tlsf STATIC "${DEPS}/tlsf/tlsf.c")
target_include_directories(tlsf PUBLIC "${DEPS}/tlsf")
target_compile_options(tlsf PRIVATE -w)

# FFmpeg for XMA audio decoding
file(READ "${DEPS}/CMakeLists.txt" THIRD_PARTY_CMAKE)
string(FIND "${THIRD_PARTY_CMAKE}" "set(FFMPEG_DIR" FFMPEG_START)
string(SUBSTRING "${THIRD_PARTY_CMAKE}" ${FFMPEG_START} -1 FFMPEG_CMAKE)
string(REPLACE "\${CMAKE_CURRENT_SOURCE_DIR}" "${DEPS}" FFMPEG_CMAKE "${FFMPEG_CMAKE}")
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/ffmpeg.cmake" "${FFMPEG_CMAKE}")
set(IS_ARM64 ON)
set(IS_X86_64 OFF)
include("${CMAKE_CURRENT_BINARY_DIR}/ffmpeg.cmake")

# libucontext for Android AArch64 fibers
set(UCONTEXT "${X360_TPL_DIR}/thirdparty/libucontext")
add_library(ucontext_a64 STATIC "${UCONTEXT}/arch/aarch64/getcontext.S"
    "${UCONTEXT}/arch/aarch64/setcontext.S" "${UCONTEXT}/arch/aarch64/swapcontext.S"
    "${UCONTEXT}/arch/aarch64/makecontext.c" "${UCONTEXT}/arch/aarch64/trampoline.c")
target_include_directories(ucontext_a64 PUBLIC "${UCONTEXT}/include" "${UCONTEXT}/arch/common/include"
    PRIVATE "${UCONTEXT}/arch/aarch64" "${UCONTEXT}/arch/common")

add_library(pthread INTERFACE)
add_library(rt INTERFACE)

# ReXGlue 0.11.0 Core Modules
add_subdirectory("${REXGLUE_ROOT}/src/base" base)
target_link_libraries(rexbase PRIVATE ucontext_a64)
add_subdirectory("${REXGLUE_ROOT}/src/xenos" xenos)
add_subdirectory("${REXGLUE_ROOT}/src/ppc" ppc)
add_subdirectory("${REXGLUE_ROOT}/src/filesystem" filesystem)
add_subdirectory("${REXGLUE_ROOT}/src/apu" apu)
add_subdirectory("${REXGLUE_ROOT}/src/hid" hid)
add_subdirectory("${REXGLUE_ROOT}/src/ui" ui)
add_subdirectory("${REXGLUE_ROOT}/src/kernel" kernel)
add_subdirectory("${REXGLUE_ROOT}/src/xam" xam)
add_subdirectory("${REXGLUE_ROOT}/src/xbdm" xbdm)
add_subdirectory("${REXGLUE_ROOT}/src/app" app)

# Core rexgpu + Universal Vulkan Xenos GPU Driver
add_library(rexgpu SHARED "${REXGLUE_ROOT}/src/gpu/graphics_module.cpp"
    "${REXGLUE_ROOT}/src/gpu/graphics_system.cpp" "${REXGLUE_ROOT}/src/gpu/present_thread.cpp")
add_library(rex::gpu ALIAS rexgpu)
rexglue_link_host_allocator(rexgpu)
set_target_properties(rexgpu PROPERTIES EXPORT_NAME gpu CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
target_compile_definitions(rexgpu PRIVATE REX_BUILDING_GPU)
rex_target_pch(rexgpu)
target_include_directories(rexgpu PRIVATE "${PROJECT_SOURCE_DIR}" "${PROJECT_SOURCE_DIR}/src" "${PROJECT_SOURCE_DIR}/thirdparty")
target_link_libraries(rexgpu PUBLIC rexbase)
rexglue_add_version_resource(rexgpu DESCRIPTION "ReXGlue graphics")

add_subdirectory("${REXGLUE_ROOT}/src/gpu/xenos" gpu-xenos)
target_link_libraries(rexgpu-xenos-vulkan PRIVATE android log dl)

# Android Bionic Shims
target_include_directories(rexbase PRIVATE "${U_ANDROID}/include")
target_include_directories(rexfilesystem-objects PRIVATE "${U_ANDROID}/include")
set_source_files_properties("${REXGLUE_ROOT}/src/base/threading_posix.cpp" "${REXGLUE_ROOT}/src/base/crash_posix.cpp"
    "${REXGLUE_ROOT}/src/base/memory_posix.cpp" TARGET_DIRECTORY rexbase PROPERTIES
    COMPILE_OPTIONS "-include;${U_ANDROID}/shims/android_core.h")
set_source_files_properties("${REXGLUE_ROOT}/src/filesystem/host_file_posix.cpp"
    TARGET_DIRECTORY rexfilesystem-objects PROPERTIES
    COMPILE_OPTIONS "-include;${U_ANDROID}/shims/android_core.h")
set_source_files_properties("${REXGLUE_ROOT}/src/base/fiber_posix.cpp" TARGET_DIRECTORY rexbase PROPERTIES
    COMPILE_OPTIONS "-include;${U_ANDROID}/shims/android_ucontext.h")

# Recompiled Xbox 360 Guest Code (Universal for ANY game!)
include("${X360_GAME_DIR}/sources.cmake")
add_library(x360_guest OBJECT ${GENERATED_SOURCES})
target_include_directories(x360_guest PRIVATE "${X360_GAME_DIR}")
target_link_libraries(x360_guest PRIVATE rexbase rexppc rexkernel)
target_compile_options(x360_guest PRIVATE -O3 -g0 -march=armv8.2-a+dotprod+lse+fp16+rcpc -Wno-unused-variable -Wno-unused-label)

# Universal Runtime Shared Library
add_library(x360_runtime SHARED
    universal_runtime.cpp
    "${U_ANDROID}/android_drivers.cpp"
    "${U_ANDROID}/audio_threads.cpp"
    "${U_ANDROID}/hardware_concurrency.cpp"
    $<TARGET_OBJECTS:x360_guest>)
target_compile_definitions(x360_runtime PRIVATE
    X360_GAME_INIT_HEADER="${X360_GAME_SLUG}_init.h"
    X360_GAME_SLUG_STR="${X360_GAME_SLUG}")
target_include_directories(x360_runtime PRIVATE "${X360_GAME_DIR}" "${X360_TPL_DIR}/src" "${U_ANDROID}")
rexglue_link_host_allocator(x360_runtime)
target_link_libraries(x360_runtime PRIVATE
    rexapp rexkernel rexxam rexxbdm rexgpu rexgpu-xenos-vulkan rexui rexhid rexapu
    rexfilesystem rexppc rexxenos rexbase xxHash::xxhash android log dl aaudio)
target_link_options(x360_runtime PRIVATE -Wl,-Bsymbolic-functions)
