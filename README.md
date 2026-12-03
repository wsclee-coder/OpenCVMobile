# OpenCVMobile

Minimal Android app demonstrating [nihui/opencv-mobile](https://github.com/nihui/opencv-mobile): live camera frames are captured with CameraX, converted to black & white with OpenCV (C++), and displayed with Jetpack Compose.

## Pipeline

```
CameraX ImageAnalysis (RGBA_8888, KEEP_ONLY_LATEST)
    -> direct ByteBuffer
    -> JNI toGrayRgba()           // native-bw.cpp
    -> cv::cvtColor RGBA -> GRAY -> RGBA
    -> Bitmap
    -> Compose Image
```

## Project structure

```
app/src/main/
├── java/com/example/opencvmobile/MainActivity.kt   # permission, CameraX analyzer, Compose UI
├── cpp/
│   ├── CMakeLists.txt          # find_package(OpenCV core imgproc), links libomp.a
│   ├── native-bw.cpp           # grayscale filter (in-place, handles row stride)
│   ├── libcxx-hash-shim.cpp    # std::__ndk1::__hash_memory shim (see below)
│   └── openmp-shim.cpp         # __kmpc_dispatch_deinit shim (see below)
├── AndroidManifest.xml
└── res/values/strings.xml
opencv-mobile-4.14.0-android/   # nihui opencv-mobile SDK (v38), headers + static libs
```

## Requirements

- JDK 17+ (tested with 21)
- Android SDK with build-tools 35.0.1, platform 35, NDK 27.1.12297006, CMake 3.22.1
- `ANDROID_HOME` environment variable set

## Build & run

```powershell
.\gradlew.bat assembleDebug   # build
.\gradlew.bat installDebug    # install to a connected arm64 device
```

Output: `app/build/outputs/apk/debug/app-debug.apk` (~14 MB, arm64-v8a only).

Launch the app and grant the camera permission — the live feed appears in black & white.

## JNI bridge in detail

nihui's opencv-mobile ships **no Java API** — only C/C++ headers and static libs — so the app crosses the Kotlin↔C++ boundary with one hand-written JNI function.

### Declaration and symbol mapping

Kotlin side ([MainActivity.kt](app/src/main/java/com/example/opencvmobile/MainActivity.kt)):

```kotlin
companion object {
    init { System.loadLibrary("nativebw") }
}

private external fun toGrayRgba(rgba: ByteBuffer, width: Int, height: Int, rowStride: Int)
```

The C++ symbol must follow the JNI naming convention
`Java_<package>_<class>_<method>` with dots replaced by underscores
([native-bw.cpp](app/src/main/cpp/native-bw.cpp)):

```cpp
extern "C" JNIEXPORT void JNICALL
Java_com_example_opencvmobile_MainActivity_toGrayRgba(
        JNIEnv* env, jobject, jobject rgbaBuffer, jint width, jint height, jint rowStride);
```

### Buffer handling (zero-copy in, packed out)

1. **RGBA_8888 frames** — `ImageAnalysis` is configured with
   `OUTPUT_IMAGE_FORMAT_RGBA_8888`, so CameraX delivers one plane of RGBA bytes
   instead of YUV. No YUV→RGB conversion is needed.
2. **Row stride padding** — the plane's `rowStride` may be larger than
   `width * 4`. The Kotlin side copies the plane into a reusable
   `ByteBuffer.allocateDirect(...)` and passes `rowStride` along.
   Only a *direct* buffer can be accessed from native code via
   `env->GetDirectBufferAddress()` with no extra copy.
3. **In-place processing** — the native side wraps the buffer twice:
   - `cv::Mat src(height, width, CV_8UC4, data, rowStride)` — honours the padding when reading;
   - after `cv::cvtColor(src, gray, COLOR_RGBA2GRAY)`, the result is written back through
     `cv::Mat dst(height, width, CV_8UC4, data)` — **tightly packed** (`width * 4` stride).
   The two `cvtColor` calls are sequential, so reading the padded source is finished
   before the packed write starts — the overlap is safe.
4. **Back to Kotlin** — because the output is packed,
   `bitmap.copyPixelsFromBuffer(buffer)` works directly, regardless of the
   original camera stride. The bitmap is then rotated by
   `image.imageInfo.rotationDegrees` and pushed into Compose state
   (`mutableStateOf<ImageBitmap?>`), which is safe to write from the analyzer thread.
5. **Threading & backpressure** — the analyzer runs on a single-threaded
   executor with `STRATEGY_KEEP_ONLY_LATEST`, so frames are dropped rather than
   queued when the filter can't keep up. No locks are needed since only one
   frame is processed at a time.

## NDK symbol shims in detail

The opencv-mobile v38 static libs were built with a different toolchain than
the installed NDK r27.1 (clang 18), so linking against them initially failed
with two undefined symbols. Both are supplied by small shim sources.

### `std::__ndk1::__hash_memory` → [libcxx-hash-shim.cpp](app/src/main/cpp/libcxx-hash-shim.cpp)

- **What it is**: the legacy murmur2 hash function that libc++ used to implement
  `std::hash<std::string>` for unordered containers. OpenCV's
  `logtagmanager.cpp.o` (in `libopencv_core.a`) references it.
- **Why it's missing**: newer libc++ versions (as shipped in NDK r27) removed
  the exported `__hash_memory` symbol in favour of an internal hash
  implementation.
- **The fix**: reimplement the exact legacy algorithm — murmur2, 64-bit variant
  on 64-bit ABIs and 32-bit variant on 32-bit ABIs, word loads via `memcpy` to
  avoid alignment UB — inside `namespace std { inline namespace __ndk1 }` so the
  mangled symbol name matches exactly. Hash values only need to be
  self-consistent within the process, but matching the original algorithm costs
  nothing.

### `__kmpc_dispatch_deinit` → [openmp-shim.cpp](app/src/main/cpp/openmp-shim.cpp)

- **What it is**: an OpenMP runtime entry point called at the end of a dispatch
  (dynamically-scheduled) loop region. OpenCV's `parallel.cpp.o` (the OpenMP
  parallel backend in `libopencv_core.a`) references it.
- **Why it's missing**: it was added to the LLVM OpenMP runtime in LLVM 19
  (NDK r28+). NDK r27's `libomp.a` only provides the older per-size
  `__kmpc_dispatch_fini_{4,4u,8,8u}` entry points.
- **The fix**: a no-op `extern "C"` definition. This is semantically safe: in
  upstream libomp both the old `fini_*` functions and the new `deinit` are
  effectively no-ops — dispatch resources are reclaimed when the worker thread
  exits, not at the end of each loop.

### Linking the OpenMP runtime

The `-fopenmp -static-openmp` flags injected by opencv-mobile's
`OpenCVConfig.cmake` did not make the clang driver pull in the OpenMP runtime
during this shared-library link, so `libomp.a` is linked **explicitly** in
[CMakeLists.txt](app/src/main/cpp/CMakeLists.txt), resolved per ABI from the
NDK's clang resource directory:

```
${ANDROID_NDK}/toolchains/llvm/prebuilt/*/lib/clang/*/lib/linux/<arch>/libomp.a
```

where `<arch>` is `aarch64`, `arm`, `i386`, or `x86_64`.

### Eliminating the shims

The shims only bridge the toolchain gap between nihui's prebuilt binaries and
NDK r27. They become unnecessary if you:

- rebuild opencv-mobile from source against your NDK, or
- install the NDK version matching the prebuilt libs and set
  `ndkVersion` accordingly in `app/build.gradle.kts`.

## Notes

- **ABIs**: only `arm64-v8a` is built (see `abiFilters` in `app/build.gradle.kts`). Add `armeabi-v7a`, `x86`, `x86_64` back if needed — the SDK ships static libs for all four.
