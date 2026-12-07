#pragma once
#include <android/log.h>
#include <jni.h>
#include <exception>

// C++ exceptions (std::bad_alloc, cv::Exception, std::length_error, ...) must never unwind across the
// JNI boundary: that is std::terminate for the whole process. Every JNI entry point wraps its body in
//
//     JNI_TRY
//         ...body...
//     JNI_CATCH(JNI_FALSE)        // or JNI_CATCH(), JNI_CATCH(nullptr), JNI_CATCH(0)
//
// which logs and returns the "failed" value (false / 0 / null / nothing).
#define JNI_TRY try {
#define JNI_CATCH(retval)                                                                      \
    } catch (const std::exception& e_) {                                                       \
        __android_log_print(ANDROID_LOG_ERROR, "JniGuard", "%s: native exception: %s",         \
                            __func__, e_.what());                                              \
        return retval;                                                                         \
    } catch (...) {                                                                            \
        __android_log_print(ANDROID_LOG_ERROR, "JniGuard", "%s: unknown native exception",     \
                            __func__);                                                         \
        return retval;                                                                         \
    }

// Pinned/copied primitive-array elements with RAII release. JNI_TRY/JNI_CATCH turns a C++ exception
// into a "failed" return, but a bare Get...ArrayElements / Release... pair would skip the release on
// that path and leak the pin (or the copy). JniPinned releases in its destructor. The default mode is
// JNI_ABORT (read-only: discard any changes); call commit() before returning to copy changes back.
namespace jni_detail {
inline jfloat* acquire(JNIEnv* e, jfloatArray a) { return e->GetFloatArrayElements(a, nullptr); }
inline jint* acquire(JNIEnv* e, jintArray a) { return e->GetIntArrayElements(a, nullptr); }
inline jbyte* acquire(JNIEnv* e, jbyteArray a) { return e->GetByteArrayElements(a, nullptr); }
inline void release(JNIEnv* e, jfloatArray a, jfloat* p, jint m) { e->ReleaseFloatArrayElements(a, p, m); }
inline void release(JNIEnv* e, jintArray a, jint* p, jint m) { e->ReleaseIntArrayElements(a, p, m); }
inline void release(JNIEnv* e, jbyteArray a, jbyte* p, jint m) { e->ReleaseByteArrayElements(a, p, m); }
}  // namespace jni_detail

template <typename Array, typename Elem>
class JniPinned {
public:
    JniPinned(JNIEnv* env, Array arr) : mEnv(env), mArr(arr), mPtr(arr ? jni_detail::acquire(env, arr) : nullptr) {}
    ~JniPinned() { if (mPtr) jni_detail::release(mEnv, mArr, mPtr, mMode); }
    JniPinned(const JniPinned&) = delete;
    JniPinned& operator=(const JniPinned&) = delete;
    Elem* get() const { return mPtr; }
    explicit operator bool() const { return mPtr != nullptr; }
    /** Copy changes back to the Java array on release (default is JNI_ABORT: discard). */
    void commit() { mMode = 0; }
private:
    JNIEnv* mEnv;
    Array mArr;
    Elem* mPtr;
    jint mMode = JNI_ABORT;
};
