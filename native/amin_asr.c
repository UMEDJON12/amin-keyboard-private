/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 AMIN JON
 */
#include <jni.h>
#include <stdlib.h>
#include <stdint.h>
#include "tinyasr/include/tinyasr.h"
typedef struct {tinyasr_models *m; tinyasr_session *s;} Engine;
static void fail(JNIEnv *e,const char *msg){(*e)->ThrowNew(e,(*e)->FindClass(e,"java/lang/IllegalStateException"),msg);}
JNIEXPORT jlong JNICALL Java_com_amin_keyboard_NativeAsr_open(JNIEnv*e,jclass c,jstring model,jstring vad,jstring lang){
 char err[1024]={0};const char *m=(*e)->GetStringUTFChars(e,model,0),*v=(*e)->GetStringUTFChars(e,vad,0),*l=(*e)->GetStringUTFChars(e,lang,0);
 Engine *p=calloc(1,sizeof(Engine));if(p)p->m=tinyasr_load_file(m,v,err,sizeof(err));
 (*e)->ReleaseStringUTFChars(e,model,m);(*e)->ReleaseStringUTFChars(e,vad,v);
 if(p&&p->m){tinyasr_set_threads(p->m,2);p->s=tinyasr_session_new(p->m,l,NULL,4,0,err,sizeof(err));}
 (*e)->ReleaseStringUTFChars(e,lang,l);
 if(!p||!p->m||!p->s){if(p){if(p->m)tinyasr_free(p->m);free(p);}fail(e,err[0]?err:"Не удалось загрузить модель");return 0;}
 return (jlong)(intptr_t)p;
}
JNIEXPORT jstring JNICALL Java_com_amin_keyboard_NativeAsr_push(JNIEnv*e,jclass c,jlong h,jshortArray a,jint n){
 Engine*p=(Engine*)(intptr_t)h;if(!p||n<0||n>(*e)->GetArrayLength(e,a)){fail(e,"Неверные аудиоданные");return NULL;}
 jshort *s=(*e)->GetShortArrayElements(e,a,0);float *f=malloc(sizeof(float)*n);if(!f){(*e)->ReleaseShortArrayElements(e,a,s,JNI_ABORT);fail(e,"Недостаточно памяти");return NULL;}
 for(int i=0;i<n;i++)f[i]=s[i]/32768.0f;
 (*e)->ReleaseShortArrayElements(e,a,s,JNI_ABORT);const char*r=tinyasr_session_push(p->s,f,n);free(f);
 return (*e)->NewStringUTF(e,r?r:"[]");
}
JNIEXPORT jstring JNICALL Java_com_amin_keyboard_NativeAsr_finish(JNIEnv*e,jclass c,jlong h){Engine*p=(Engine*)(intptr_t)h;const char*r=p?tinyasr_session_finish(p->s):NULL;return (*e)->NewStringUTF(e,r?r:"[]");}
JNIEXPORT void JNICALL Java_com_amin_keyboard_NativeAsr_close(JNIEnv*e,jclass c,jlong h){Engine*p=(Engine*)(intptr_t)h;if(p){tinyasr_session_free(p->s);tinyasr_free(p->m);free(p);}}
