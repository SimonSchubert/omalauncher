#include <jni.h>
#include <stdio.h>

JNIEXPORT jobjectArray JNICALL Java_dev_omalauncher_pp_widgets_render_MeshNative_bsp(JNIEnv *, jclass, jfloatArray, jintArray, jfloatArray,
                                                                                  jfloatArray, jfloat, jint);
JNIEXPORT jobjectArray JNICALL Java_dev_omalauncher_pp_widgets_render_MeshNative_scanObj(JNIEnv *, jclass, jstring);

static JNIEnv *real;
static struct JNINativeInterface_ table;
static const struct JNINativeInterface_ *failing = &table;
static int failAt, allocations;
static char misuse[256];

static void check(const char *name) {
    if (!misuse[0] && (*real)->ExceptionCheck(real)) snprintf(misuse, sizeof misuse, "%s called with an exception pending", name);
}

static int fails(const char *name) {
    check(name);
    if (++allocations != failAt) return 0;
    char message[64];
    snprintf(message, sizeof message, "allocation %d (%s)", allocations, name);
    (*real)->ThrowNew(real, (*real)->FindClass(real, "java/lang/OutOfMemoryError"), message);
    return 1;
}

static jclass findClass(JNIEnv *env, const char *name) {
    check("FindClass");
    return (*real)->FindClass(real, name);
}

static jsize getArrayLength(JNIEnv *env, jarray a) {
    check("GetArrayLength");
    return (*real)->GetArrayLength(real, a);
}

static void getFloatArrayRegion(JNIEnv *env, jfloatArray a, jsize start, jsize n, jfloat *out) {
    check("GetFloatArrayRegion");
    (*real)->GetFloatArrayRegion(real, a, start, n, out);
}

static void getIntArrayRegion(JNIEnv *env, jintArray a, jsize start, jsize n, jint *out) {
    check("GetIntArrayRegion");
    (*real)->GetIntArrayRegion(real, a, start, n, out);
}

static jsize getStringLength(JNIEnv *env, jstring s) {
    check("GetStringLength");
    return (*real)->GetStringLength(real, s);
}

static void getStringRegion(JNIEnv *env, jstring s, jsize start, jsize n, jchar *out) {
    check("GetStringRegion");
    (*real)->GetStringRegion(real, s, start, n, out);
}

static jbooleanArray newBooleanArray(JNIEnv *env, jsize n) {
    return fails("NewBooleanArray") ? NULL : (*real)->NewBooleanArray(real, n);
}

static jfloatArray newFloatArray(JNIEnv *env, jsize n) {
    return fails("NewFloatArray") ? NULL : (*real)->NewFloatArray(real, n);
}

static jintArray newIntArray(JNIEnv *env, jsize n) {
    return fails("NewIntArray") ? NULL : (*real)->NewIntArray(real, n);
}

static jobjectArray newObjectArray(JNIEnv *env, jsize n, jclass type, jobject init) {
    return fails("NewObjectArray") ? NULL : (*real)->NewObjectArray(real, n, type, init);
}

static jstring newString(JNIEnv *env, const jchar *s, jsize n) {
    return fails("NewString") ? NULL : (*real)->NewString(real, s, n);
}

static void setBooleanArrayRegion(JNIEnv *env, jbooleanArray a, jsize start, jsize n, const jboolean *in) {
    check("SetBooleanArrayRegion");
    (*real)->SetBooleanArrayRegion(real, a, start, n, in);
}

static void setFloatArrayRegion(JNIEnv *env, jfloatArray a, jsize start, jsize n, const jfloat *in) {
    check("SetFloatArrayRegion");
    (*real)->SetFloatArrayRegion(real, a, start, n, in);
}

static void setIntArrayRegion(JNIEnv *env, jintArray a, jsize start, jsize n, const jint *in) {
    check("SetIntArrayRegion");
    (*real)->SetIntArrayRegion(real, a, start, n, in);
}

static void setObjectArrayElement(JNIEnv *env, jobjectArray a, jsize i, jobject v) {
    check("SetObjectArrayElement");
    (*real)->SetObjectArrayElement(real, a, i, v);
}

static void deleteLocalRef(JNIEnv *env, jobject o) {
    (*real)->DeleteLocalRef(real, o);
}

static JNIEnv *start(JNIEnv *env, jint at) {
    real = env;
    table = **env;
    table.FindClass = findClass;
    table.GetArrayLength = getArrayLength;
    table.GetFloatArrayRegion = getFloatArrayRegion;
    table.GetIntArrayRegion = getIntArrayRegion;
    table.GetStringLength = getStringLength;
    table.GetStringRegion = getStringRegion;
    table.NewBooleanArray = newBooleanArray;
    table.NewFloatArray = newFloatArray;
    table.NewIntArray = newIntArray;
    table.NewObjectArray = newObjectArray;
    table.NewString = newString;
    table.SetBooleanArrayRegion = setBooleanArrayRegion;
    table.SetFloatArrayRegion = setFloatArrayRegion;
    table.SetIntArrayRegion = setIntArrayRegion;
    table.SetObjectArrayElement = setObjectArrayElement;
    table.DeleteLocalRef = deleteLocalRef;
    failAt = at;
    allocations = 0;
    misuse[0] = 0;
    return (JNIEnv *)&failing;
}

JNIEXPORT jobjectArray JNICALL Java_dev_omalauncher_pp_widgets_render_FailingJni_bsp(JNIEnv *env, jclass cls, jint at, jfloatArray points,
                                                                                  jintArray tris, jfloatArray uvs, jfloatArray fn,
                                                                                  jfloat radius, jint limit) {
    return Java_dev_omalauncher_pp_widgets_render_MeshNative_bsp(start(env, at), cls, points, tris, uvs, fn, radius, limit);
}

JNIEXPORT jobjectArray JNICALL Java_dev_omalauncher_pp_widgets_render_FailingJni_scanObj(JNIEnv *env, jclass cls, jint at, jstring text) {
    return Java_dev_omalauncher_pp_widgets_render_MeshNative_scanObj(start(env, at), cls, text);
}

JNIEXPORT jint JNICALL Java_dev_omalauncher_pp_widgets_render_FailingJni_allocations(JNIEnv *env, jclass cls) {
    return allocations;
}

JNIEXPORT jstring JNICALL Java_dev_omalauncher_pp_widgets_render_FailingJni_misuse(JNIEnv *env, jclass cls) {
    return misuse[0] ? (*env)->NewStringUTF(env, misuse) : NULL;
}
