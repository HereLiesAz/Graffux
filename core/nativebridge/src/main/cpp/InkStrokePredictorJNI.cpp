#include <jni.h>

#include <cmath>
#include <memory>

#include "include/JniGuard.h"

#include "ink_stroke_modeler/internal/prediction/kalman_predictor.h"
#include "ink_stroke_modeler/params.h"
#include "ink_stroke_modeler/types.h"

// Google Ink Stroke Modeler's Kalman predictor, used directly.
//
// This used to drive the whole StrokeModeler and read its Predict() output. That output is built
// for drawing a smoothed stroke, not for predicting the pen: it starts at the position modeler's
// spring-mass state, which deliberately trails the pen, and joins it to the Kalman estimate with a
// cubic "connector" before the real prediction begins. The next few frames fell on that connector,
// so Ink measured ~74 px behind the pen even one frame ahead (issue #425).
//
// KalmanPredictor alone is Ink's actual predictor: per-axis Kalman filters over the raw input that
// estimate position, velocity, acceleration and jerk at the latest sample (GetEstimatedState).
// nativeEstimate hands that state to Kotlin, which evaluates Ink's own cubic
// (p + v t + a t^2/2 + j t^3/6, kalman_predictor.cc EvaluateCubic) at any frame time.

namespace {

using ink::stroke_model::KalmanPredictor;
using ink::stroke_model::KalmanPredictorParams;
using ink::stroke_model::SamplingParams;
using ink::stroke_model::Time;
using ink::stroke_model::Vec2;

// Keep the model in roughly the unit range Google's own Kalman tests tune for: 100 screen pixels
// become one model-space unit. Typical drawing motion of ~1000 px/s therefore arrives as ~10 u/s.
constexpr float kPixelsPerModelUnit = 100.0f;

KalmanPredictorParams MakeKalmanParams(float accelerationWeight, float jerkWeight,
                                       double measurementNoise) {
    KalmanPredictorParams kalman;
    kalman.process_noise = 0.00026458;
    // Higher = trust each sample less: smoother, but slower to follow a change of direction.
    kalman.measurement_noise = measurementNoise;
    kalman.min_stable_iteration = 4;
    kalman.max_time_samples = 20;
    kalman.min_catchup_velocity = 0.01f;
    // Ink's own damping toward linear motion, applied inside GetEstimatedState(). The Kotlin side
    // picks these per tuning profile (GoogleInkGesturePredictor.Profile) so they can be ranked.
    kalman.acceleration_weight = accelerationWeight;
    kalman.jerk_weight = jerkWeight;
    return kalman;
}

struct Engine {
    Engine(float accelerationWeight, float jerkWeight, double measurementNoise)
        : predictor(MakeKalmanParams(accelerationWeight, jerkWeight, measurementNoise), SamplingParams{}) {}
    KalmanPredictor predictor;
    double lastTimeSeconds = 0.0;
    float lastPressure = 1.0f;
    bool hasSample = false;
};

Engine* FromHandle(jlong handle) {
    return reinterpret_cast<Engine*>(handle);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_hereliesaz_graffitixr_nativebridge_InkStrokePredictor_nativeCreate(
        JNIEnv*, jobject, jfloat accelerationWeight, jfloat jerkWeight, jdouble measurementNoise) {
    JNI_TRY
    auto engine = std::make_unique<Engine>(accelerationWeight, jerkWeight, measurementNoise);
    return reinterpret_cast<jlong>(engine.release());
    JNI_CATCH(jlong())
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_hereliesaz_graffitixr_nativebridge_InkStrokePredictor_nativeReset(
        JNIEnv*, jobject, jlong handle) {
    JNI_TRY
    auto* engine = FromHandle(handle);
    if (!engine) return JNI_FALSE;
    engine->predictor.Reset();
    engine->lastTimeSeconds = 0.0;
    engine->lastPressure = 1.0f;
    engine->hasSample = false;
    return JNI_TRUE;
    JNI_CATCH(jboolean())
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_hereliesaz_graffitixr_nativebridge_InkStrokePredictor_nativeRecord(
        JNIEnv*, jobject, jlong handle, jfloat x, jfloat y, jlong uptimeMillis, jfloat pressure) {
    JNI_TRY
    auto* engine = FromHandle(handle);
    if (!engine) return JNI_FALSE;
    // Ink's Kalman predictor has no input checks: one NaN/Inf coordinate poisons its per-axis
    // filters until Reset(), and its velocity/acceleration/jerk are divided by the mean sample
    // spacing (kalman_predictor.cc GetEstimatedState), so a window of equal or backwards timestamps
    // makes them Inf/NaN. Such a sample is dropped (reported as not recorded), not fed in.
    const double seconds = static_cast<double>(uptimeMillis) / 1000.0;
    if (!std::isfinite(x) || !std::isfinite(y)) return JNI_FALSE;
    if (engine->hasSample && seconds <= engine->lastTimeSeconds) return JNI_FALSE;
    engine->hasSample = true;
    engine->predictor.Update(Vec2{x / kPixelsPerModelUnit, y / kPixelsPerModelUnit}, Time(seconds));
    engine->lastTimeSeconds = seconds;
    engine->lastPressure = std::isfinite(pressure) ? pressure : 1.0f;
    return JNI_TRUE;
    JNI_CATCH(jboolean())
}

// [x, y, vx, vy, ax, ay, jx, jy, timeMs, pressure] in pixels and seconds (velocity px/s, etc.),
// estimated at the latest recorded sample; null until the Kalman filters are stable. Doubles so
// uptime milliseconds survive exactly past ~4.6 h (a float would round them).
extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_hereliesaz_graffitixr_nativebridge_InkStrokePredictor_nativeEstimate(
        JNIEnv* env, jobject, jlong handle) {
    JNI_TRY
    auto* engine = FromHandle(handle);
    if (!engine) return nullptr;
    const auto state = engine->predictor.GetEstimatedState();
    if (!state) return nullptr;

    constexpr jsize kCount = 10;
    const jdouble values[kCount] = {
        state->position.x * kPixelsPerModelUnit,
        state->position.y * kPixelsPerModelUnit,
        state->velocity.x * kPixelsPerModelUnit,
        state->velocity.y * kPixelsPerModelUnit,
        state->acceleration.x * kPixelsPerModelUnit,
        state->acceleration.y * kPixelsPerModelUnit,
        state->jerk.x * kPixelsPerModelUnit,
        state->jerk.y * kPixelsPerModelUnit,
        engine->lastTimeSeconds * 1000.0,
        engine->lastPressure,
    };
    // A degenerate window (e.g. a vanishing mean spacing) can still overflow to Inf/NaN.
    for (jdouble v : values) {
        if (!std::isfinite(v)) return nullptr;
    }
    jdoubleArray output = env->NewDoubleArray(kCount);
    if (!output) return nullptr;
    env->SetDoubleArrayRegion(output, 0, kCount, values);
    return output;
    JNI_CATCH(jdoubleArray())
}

extern "C" JNIEXPORT void JNICALL
Java_com_hereliesaz_graffitixr_nativebridge_InkStrokePredictor_nativeDestroy(
        JNIEnv*, jobject, jlong handle) {
    JNI_TRY
    delete FromHandle(handle);
    JNI_CATCH()
}
