cmake_minimum_required(VERSION 3.22.1)
project(nativebw CXX)

# nihui/opencv-mobile SDK (static libs, extracted at repo root)
set(OpenCV_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../opencv-mobile-4.14.0-android/sdk/native/jni)
find_package(OpenCV REQUIRED core imgproc)

# OpenMP static runtime required by opencv-mobile's parallel backend
set(OPENMP_ARCH aarch64)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(OPENMP_ARCH arm)
elseif(ANDROID_ABI STREQUAL "x86")
    set(OPENMP_ARCH i386)
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(OPENMP_ARCH x86_64)
endif()
file(GLOB LIBOMP_A "${ANDROID_NDK}/toolchains/llvm/prebuilt/*/lib/clang/*/lib/linux/${OPENMP_ARCH}/libomp.a")

add_library(nativebw SHARED native-bw.cpp libcxx-hash-shim.cpp openmp-shim.cpp)
target_link_libraries(nativebw ${OpenCV_LIBS} ${LIBOMP_A})
