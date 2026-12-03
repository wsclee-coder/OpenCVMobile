#include <jni.h>
#include <cstdint>
#include <opencv2/imgproc.hpp>

// Applies a black & white (grayscale) filter to an RGBA camera frame in place.
// The input buffer holds `height` rows of `rowStride` bytes (possibly padded).
// The output is written back tightly packed (width * 4 bytes per row).
extern "C" JNIEXPORT void JNICALL
Java_com_example_opencvmobile_MainActivity_toGrayRgba(
        JNIEnv* env, jobject /* thiz */,
        jobject rgbaBuffer, jint width, jint height, jint rowStride) {
    auto* data = static_cast<uint8_t*>(env->GetDirectBufferAddress(rgbaBuffer));
    if (!data) return;

    cv::Mat src(height, width, CV_8UC4, data, static_cast<size_t>(rowStride));
    cv::Mat gray;
    cv::cvtColor(src, gray, cv::COLOR_RGBA2GRAY);
    cv::Mat dst(height, width, CV_8UC4, data);
    cv::cvtColor(gray, dst, cv::COLOR_GRAY2RGBA);
}
