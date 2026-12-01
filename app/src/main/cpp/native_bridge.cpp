#include <jni.h>
#include <string>
#include "zip_engine.h"

extern "C" JNIEXPORT jstring JNICALL
Java_com_pyxelor_app_core_nativebridge_GitNativeBridge_getEngineVersion(
        JNIEnv* env,
        jobject /* this */) {
    return env->NewStringUTF("Pyxelor Native Engine v1.1 (arm64-v8a + miniz)");
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_pyxelor_app_core_nativebridge_GitNativeBridge_extractAndInspectZipBytes(
        JNIEnv* env,
        jobject /* this */,
        jstring zipPath,
        jstring destDir,
        jboolean stripSingleRoot) {
    if (zipPath == nullptr || destDir == nullptr) {
        const std::string err = "{\"ok\":false,\"error\":\"Invalid null path passed to native engine.\"}";
        jbyteArray out = env->NewByteArray(static_cast<jsize>(err.size()));
        if (out != nullptr) {
            env->SetByteArrayRegion(out, 0, static_cast<jsize>(err.size()), reinterpret_cast<const jbyte*>(err.data()));
        }
        return out;
    }

    const char* zip_c = env->GetStringUTFChars(zipPath, nullptr);
    const char* dest_c = env->GetStringUTFChars(destDir, nullptr);

    std::string zip_str = zip_c ? zip_c : "";
    std::string dest_str = dest_c ? dest_c : "";

    if (zip_c) env->ReleaseStringUTFChars(zipPath, zip_c);
    if (dest_c) env->ReleaseStringUTFChars(destDir, dest_c);

    std::string result = pyxelor::extract_and_inspect_zip(
        zip_str,
        dest_str,
        stripSingleRoot == JNI_TRUE
    );

    jbyteArray out = env->NewByteArray(static_cast<jsize>(result.size()));
    if (out != nullptr && !result.empty()) {
        env->SetByteArrayRegion(
            out,
            0,
            static_cast<jsize>(result.size()),
            reinterpret_cast<const jbyte*>(result.data())
        );
    }
    return out;
}
