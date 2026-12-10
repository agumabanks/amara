#include <jni.h>
#include "argb_yuv420.h"
extern "C" JNIEXPORT jboolean JNICALL
Java_co_sanaa_agent_core_NativeBridge_convertArgb420(JNIEnv* env,jobject,jintArray pixels,jint w,jint h,
    jobject y,jint yl,jint yr,jint yp,jobject u,jint ul,jint ur,jint up,jobject v,jint vl,jint vr,jint vp) {
    if(!pixels || !y || !u || !v || yl<0 || ul<0 || vl<0)return JNI_FALSE;
    const auto yc=env->GetDirectBufferCapacity(y),uc=env->GetDirectBufferCapacity(u),vc=env->GetDirectBufferCapacity(v);
    if(yc<yl || uc<ul || vc<vl)return JNI_FALSE;
    amara::YuvPlane yy{static_cast<uint8_t*>(env->GetDirectBufferAddress(y)),size_t(yl),yr,yp};
    amara::YuvPlane uu{static_cast<uint8_t*>(env->GetDirectBufferAddress(u)),size_t(ul),ur,up};
    amara::YuvPlane vv{static_cast<uint8_t*>(env->GetDirectBufferAddress(v)),size_t(vl),vr,vp};
    const auto count=env->GetArrayLength(pixels);
    if(!amara::validArgb420(size_t(count),w,h,yy,uu,vv))return JNI_FALSE;
    auto* source=static_cast<jint*>(env->GetPrimitiveArrayCritical(pixels,nullptr));
    if(!source)return JNI_FALSE;
    static_assert(sizeof(jint)==sizeof(int32_t),"ARGB pixels must be 32 bits");
    const bool converted=amara::convertArgb420(reinterpret_cast<int32_t*>(source),size_t(count),w,h,yy,uu,vv);
    env->ReleasePrimitiveArrayCritical(pixels,source,JNI_ABORT);
    return converted?JNI_TRUE:JNI_FALSE;
}
