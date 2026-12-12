#include <jni.h>
#include "fx/dsp.h"

namespace {
struct Muffle {
    explicit Muffle(int sampleRate, int channelCount) : rate(sampleRate), channels(channelCount) {}
    int rate;
    int channels;
    int untilRetune = 0;
    float amount = 0.f;
    fx::Biquad filters[2][2];
};
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_mochyy_mochymusic_eq_audio_AtmosphereNative_create(JNIEnv*, jobject, jint rate, jint channels) {
    if (rate <= 0 || channels < 1 || channels > 2) return 0;
    return reinterpret_cast<jlong>(new Muffle(rate, channels));
}

extern "C" JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_eq_audio_AtmosphereNative_destroy(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Muffle*>(handle);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mochyy_mochymusic_eq_audio_AtmosphereNative_process(
    JNIEnv* env, jobject, jlong handle, jshortArray pcm, jint frames, jfloat target
) {
    auto& filter = *reinterpret_cast<Muffle*>(handle);
    auto* samples = static_cast<jshort*>(env->GetPrimitiveArrayCritical(pcm, nullptr));
    if (!samples) return filter.amount > 0.f || target > 0.f;
    const float step = 1.f / (0.055f * filter.rate);
    int index = 0;
    for (int frame = 0; frame < frames; ++frame) {
        filter.amount += std::clamp(target - filter.amount, -step, step);
        if (filter.amount == 0.f) {
            filter.untilRetune = 0;
            for (auto& channel : filter.filters) for (auto& section : channel) section.reset();
            break;
        }
        if (filter.untilRetune-- <= 0) {
            const float hz = 20000.f * std::pow(360.f / 20000.f, filter.amount);
            for (auto& channel : filter.filters) {
                channel[0].set(fx::FilterShape::LowPass, filter.rate, hz, 0.5411961f);
                channel[1].set(fx::FilterShape::LowPass, filter.rate, hz, 1.306563f);
            }
            filter.untilRetune = 15;
        }
        const float wet = std::min(1.f, filter.amount * 12.f);
        for (int channel = 0; channel < filter.channels; ++channel, ++index) {
            const float dry = samples[index];
            auto* sections = filter.filters[channel];
            const float cut = sections[1].process(sections[0].process(dry));
            samples[index] = static_cast<jshort>(std::clamp(dry + (cut - dry) * wet, -32768.f, 32767.f));
        }
    }
    env->ReleasePrimitiveArrayCritical(pcm, samples, 0);
    return filter.amount > 0.f;
}

