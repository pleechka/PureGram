#include <jni.h>
#include <stdlib.h>
#include <string.h>

#include "_cgo_export.h"

static jbyteArray take(JNIEnv *env, char *text) {
    const jsize length = (jsize) strlen(text);
    jbyteArray result = (*env)->NewByteArray(env, length);
    if (result != NULL) {
        (*env)->SetByteArrayRegion(env, result, 0, length, (const jbyte *) text);
    }
    free(text);
    return result;
}

static jint with(JNIEnv *env, jbyteArray config, int (*function)(char *)) {
    const jsize length = (*env)->GetArrayLength(env, config);
    char *text = malloc((size_t) length + 1);
    if (text == NULL) {
        return 2;
    }
    (*env)->GetByteArrayRegion(env, config, 0, length, (jbyte *) text);
    text[length] = 0;
    const int result = function(text);
    free(text);
    return result;
}

JNIEXPORT jbyteArray JNICALL Java_org_puregram_proxy_XrayCore_version(JNIEnv *env, jclass type) {
    return take(env, pgxc_version());
}

JNIEXPORT jbyteArray JNICALL Java_org_puregram_proxy_XrayCore_lastError(JNIEnv *env, jclass type) {
    return take(env, pgxc_last_error());
}

JNIEXPORT jint JNICALL Java_org_puregram_proxy_XrayCore_test(JNIEnv *env, jclass type, jbyteArray config) {
    return with(env, config, pgxc_test);
}

JNIEXPORT jint JNICALL Java_org_puregram_proxy_XrayCore_start(JNIEnv *env, jclass type, jbyteArray config) {
    return with(env, config, pgxc_start);
}

JNIEXPORT jint JNICALL Java_org_puregram_proxy_XrayCore_stop(JNIEnv *env, jclass type) {
    return pgxc_stop();
}

JNIEXPORT jboolean JNICALL Java_org_puregram_proxy_XrayCore_isRunning(JNIEnv *env, jclass type) {
    return pgxc_is_running() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_org_puregram_proxy_XrayCore_uplink(JNIEnv *env, jclass type) {
    return pgxc_uplink();
}

JNIEXPORT jlong JNICALL Java_org_puregram_proxy_XrayCore_downlink(JNIEnv *env, jclass type) {
    return pgxc_downlink();
}
