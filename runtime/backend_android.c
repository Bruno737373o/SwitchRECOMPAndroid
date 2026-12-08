/* SwitchRecomp - Copyright 2026 MZ Labs
   Licensed under the GNU Affero General Public License v3.0, see LICENSE.txt and NOTICE.txt.
   Forks and derived works have to keep the credit to SwitchRecomp by MZ Labs and the startup screen. */
/* Android backend: EGL / OpenGL ES 3.2, ANativeWindow software fallback, JNI lifecycle & input bridge */
#include "rt.h"
#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <EGL/egl.h>
#include <pthread.h>
#include <string.h>
#include <stdlib.h>

#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, "SwitchRecomp", __VA_ARGS__)
#define ALOGW(...) __android_log_print(ANDROID_LOG_WARN, "SwitchRecomp", __VA_ARGS__)
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, "SwitchRecomp", __VA_ARGS__)

extern char g_android_code_so[1200];
extern char g_android_datadir[1200];
extern int swr_main(int argc, char** argv);

static pthread_mutex_t g_win_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_win_cond = PTHREAD_COND_INITIALIZER;
static ANativeWindow* g_anw;
static int g_ww = 1280, g_wh = 720;
static int g_surface_dirty = 0;

static EGLDisplay g_dpy = EGL_NO_DISPLAY;
static EGLConfig g_cfg = NULL;
static EGLContext g_ctx = EGL_NO_CONTEXT;
static EGLSurface g_surf = EGL_NO_SURFACE;
static int g_gl_ok = 0;
static int g_use_gl = 1;
static u64 g_last_frame_ns = 0;

/* Input state updated from Java/Kotlin UI & hardware controllers */
static pthread_mutex_t g_pad_lock = PTHREAD_MUTEX_INITIALIZER;
static u64 g_jni_buttons = 0;
static i32 g_jni_lx = 0, g_jni_ly = 0, g_jni_rx = 0, g_jni_ry = 0;

/* Game thread state */
static pthread_t g_game_thread;
static int g_game_running = 0;

typedef struct {
  char exe_path[1200];
  char code_so[1200];
  char data_dir[1200];
  int docked;
  int fps_limit;
} AndroidStartArgs;

void backend_ini(const char* k, const char* v){
  if(!strcmp(k, "renderer")){
    if(!strcmp(v, "software") || !strcmp(v, "nogl")) g_use_gl = 0;
    else {
      extern void snxvk_ini(const char*);
      snxvk_ini(v);
    }
  }
}

int video_has_gl(void){ return g_use_gl; }

static void egl_destroy_surface_locked(void){
  if(g_dpy != EGL_NO_DISPLAY){
    eglMakeCurrent(g_dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if(g_surf != EGL_NO_SURFACE){
      eglDestroySurface(g_dpy, g_surf);
      g_surf = EGL_NO_SURFACE;
    }
  }
}

static int egl_create_surface_locked(void){
  if(!g_anw || g_dpy == EGL_NO_DISPLAY || !g_cfg) return 0;
  if(g_surf != EGL_NO_SURFACE) egl_destroy_surface_locked();
  g_surf = eglCreateWindowSurface(g_dpy, g_cfg, g_anw, NULL);
  if(g_surf == EGL_NO_SURFACE){
    ALOGE("eglCreateWindowSurface failed: 0x%x", eglGetError());
    return 0;
  }
  if(!eglMakeCurrent(g_dpy, g_surf, g_surf, g_ctx)){
    ALOGE("eglMakeCurrent failed: 0x%x", eglGetError());
    return 0;
  }
  eglSwapInterval(g_dpy, 1);
  return 1;
}

void video_init(const char* title){
  (void)title;
  g_last_frame_ns = plat_ns();
  pthread_mutex_lock(&g_win_lock);
  while(!g_anw && !g_quit){
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    ts.tv_nsec += 50000000L;
    if(ts.tv_nsec >= 1000000000L){ ts.tv_sec++; ts.tv_nsec -= 1000000000L; }
    pthread_cond_timedwait(&g_win_cond, &g_win_lock, &ts);
  }
  if(g_anw){
    g_ww = ANativeWindow_getWidth(g_anw);
    g_wh = ANativeWindow_getHeight(g_anw);
    if(g_ww <= 0) g_ww = 1280;
    if(g_wh <= 0) g_wh = 720;
  }
  pthread_mutex_unlock(&g_win_lock);
}

int backend_gl_create(void){
  if(!g_use_gl) return 0;
  pthread_mutex_lock(&g_win_lock);
  if(!g_anw){
    pthread_mutex_unlock(&g_win_lock);
    return 0;
  }
  g_dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
  if(g_dpy == EGL_NO_DISPLAY || !eglInitialize(g_dpy, NULL, NULL)){
    ALOGE("eglInitialize failed");
    pthread_mutex_unlock(&g_win_lock);
    return 0;
  }
  const EGLint attribs[] = {
    EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
    EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
    EGL_RED_SIZE, 8,
    EGL_GREEN_SIZE, 8,
    EGL_BLUE_SIZE, 8,
    EGL_ALPHA_SIZE, 8,
    EGL_DEPTH_SIZE, 24,
    EGL_STENCIL_SIZE, 8,
    EGL_NONE
  };
  EGLint ncfg = 0;
  if(!eglChooseConfig(g_dpy, attribs, &g_cfg, 1, &ncfg) || ncfg == 0){
    const EGLint fallback_attribs[] = {
      EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
      EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
      EGL_RED_SIZE, 8,
      EGL_GREEN_SIZE, 8,
      EGL_BLUE_SIZE, 8,
      EGL_NONE
    };
    if(!eglChooseConfig(g_dpy, fallback_attribs, &g_cfg, 1, &ncfg) || ncfg == 0){
      ALOGE("eglChooseConfig failed");
      pthread_mutex_unlock(&g_win_lock);
      return 0;
    }
  }
  const EGLint ctx_attribs[] = { EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE };
  g_ctx = eglCreateContext(g_dpy, g_cfg, EGL_NO_CONTEXT, ctx_attribs);
  if(g_ctx == EGL_NO_CONTEXT){
    ALOGE("eglCreateContext (ES3) failed: 0x%x", eglGetError());
    pthread_mutex_unlock(&g_win_lock);
    return 0;
  }
  int ok = egl_create_surface_locked();
  g_gl_ok = ok;
  pthread_mutex_unlock(&g_win_lock);
  if(ok) ALOGI("Android EGL/GLES3 context ready (%dx%d)", g_ww, g_wh);
  return ok;
}

void* backend_gl_proc(const char* n){
  return (void*)eglGetProcAddress(n);
}

void backend_gl_swap(void){
  pthread_mutex_lock(&g_win_lock);
  if(g_surface_dirty){
    g_surface_dirty = 0;
    if(g_anw) egl_create_surface_locked();
    else egl_destroy_surface_locked();
  }
  if(g_dpy != EGL_NO_DISPLAY && g_surf != EGL_NO_SURFACE){
    eglSwapBuffers(g_dpy, g_surf);
  }
  pthread_mutex_unlock(&g_win_lock);
}

int backend_gl_worker_current(void){
  pthread_mutex_lock(&g_win_lock);
  int ok = (g_dpy != EGL_NO_DISPLAY && g_surf != EGL_NO_SURFACE && g_ctx != EGL_NO_CONTEXT);
  if(ok) ok = eglMakeCurrent(g_dpy, g_surf, g_surf, g_ctx) == EGL_TRUE;
  pthread_mutex_unlock(&g_win_lock);
  return ok;
}

void backend_window_size(int* w, int* h){
  *w = g_ww;
  *h = g_wh;
}

void video_present_rgba(const u32* px, int w, int h, int stride){
  if(g_gl_ok){
    extern void gpu_gl_present_cpu(const u32*, int, int, int);
    gpu_gl_present_cpu(px, w, h, stride);
    return;
  }
  /* Software ANativeWindow fallback */
  pthread_mutex_lock(&g_win_lock);
  if(!g_anw || !px || w <= 0 || h <= 0){
    pthread_mutex_unlock(&g_win_lock);
    return;
  }
  ANativeWindow_setBuffersGeometry(g_anw, w, h, WINDOW_FORMAT_RGBA_8888);
  ANativeWindow_Buffer buf;
  if(ANativeWindow_lock(g_anw, &buf, NULL) == 0){
    u32* dst = (u32*)buf.bits;
    int copy_w = w < buf.width ? w : buf.width;
    int copy_h = h < buf.height ? h : buf.height;
    for(int y = 0; y < copy_h; y++){
      memcpy(dst + y * buf.stride, px + y * stride, (size_t)copy_w * 4);
    }
    ANativeWindow_unlockAndPost(g_anw);
  }
  pthread_mutex_unlock(&g_win_lock);
}

void video_poll(void){
  pthread_mutex_lock(&g_pad_lock);
  g_pad.buttons = g_jni_buttons;
  g_pad.lx = g_jni_lx;
  g_pad.ly = g_jni_ly;
  g_pad.rx = g_jni_rx;
  g_pad.ry = g_jni_ry;
  pthread_mutex_unlock(&g_pad_lock);
}

void frontend_frame(void){
  u64 now = plat_ns();
  u64 target = g_last_frame_ns + 16666667ull;
  if(now < target) plat_sleep_ns((i64)(target - now));
  g_last_frame_ns = plat_ns();
}

int backend_glq_ok(void){ return 1; }

static void* game_thread_entry(void* arg){
  AndroidStartArgs* a = (AndroidStartArgs*)arg;
  snprintf(g_android_code_so, sizeof g_android_code_so, "%s", a->code_so);
  snprintf(g_android_datadir, sizeof g_android_datadir, "%s", a->data_dir);

  char docked_arg[32], fps_arg[32];
  snprintf(docked_arg, sizeof docked_arg, "--docked=%d", a->docked);
  snprintf(fps_arg, sizeof fps_arg, "--fps_limit=%d", a->fps_limit);

  char* argv[] = { a->exe_path, docked_arg, fps_arg, NULL };
  ALOGI("Starting swr_main: exe=%s code=%s data=%s", a->exe_path, a->code_so, a->data_dir);
  swr_main(3, argv);
  ALOGI("swr_main exited");
  free(a);
  g_game_running = 0;
  return NULL;
}

/* ------------------------------------------------------------------ JNI Bridge */

JNIEXPORT void JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeSetSurface(JNIEnv* env, jclass cls, jobject surface){
  (void)cls;
  pthread_mutex_lock(&g_win_lock);
  if(g_anw){
    ANativeWindow_release(g_anw);
    g_anw = NULL;
  }
  if(surface){
    g_anw = ANativeWindow_fromSurface(env, surface);
    if(g_anw){
      g_ww = ANativeWindow_getWidth(g_anw);
      g_wh = ANativeWindow_getHeight(g_anw);
      g_surface_dirty = 1;
    }
  }
  pthread_cond_broadcast(&g_win_cond);
  pthread_mutex_unlock(&g_win_lock);
}

JNIEXPORT void JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeSurfaceChanged(JNIEnv* env, jclass cls, jint width, jint height){
  (void)env; (void)cls;
  pthread_mutex_lock(&g_win_lock);
  if(width > 0) g_ww = width;
  if(height > 0) g_wh = height;
  pthread_mutex_unlock(&g_win_lock);
}

JNIEXPORT void JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeDestroySurface(JNIEnv* env, jclass cls){
  (void)env; (void)cls;
  pthread_mutex_lock(&g_win_lock);
  egl_destroy_surface_locked();
  if(g_anw){
    ANativeWindow_release(g_anw);
    g_anw = NULL;
  }
  g_surface_dirty = 1;
  pthread_mutex_unlock(&g_win_lock);
}

JNIEXPORT jboolean JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeStartGame(
    JNIEnv* env, jclass cls,
    jstring jExePath, jstring jCodeSoPath, jstring jDataDir,
    jint docked, jint fpsLimit){
  (void)cls;
  if(g_game_running) return JNI_FALSE;

  AndroidStartArgs* a = calloc(1, sizeof *a);
  if(!a) return JNI_FALSE;

  const char* s1 = (*env)->GetStringUTFChars(env, jExePath, NULL);
  const char* s2 = (*env)->GetStringUTFChars(env, jCodeSoPath, NULL);
  const char* s3 = (*env)->GetStringUTFChars(env, jDataDir, NULL);
  snprintf(a->exe_path, sizeof a->exe_path, "%s", s1 ? s1 : "");
  snprintf(a->code_so, sizeof a->code_so, "%s", s2 ? s2 : "");
  snprintf(a->data_dir, sizeof a->data_dir, "%s", s3 ? s3 : "");
  if(s1) (*env)->ReleaseStringUTFChars(env, jExePath, s1);
  if(s2) (*env)->ReleaseStringUTFChars(env, jCodeSoPath, s2);
  if(s3) (*env)->ReleaseStringUTFChars(env, jDataDir, s3);

  a->docked = (int)docked;
  a->fps_limit = (int)fpsLimit;
  g_quit = 0;
  g_game_running = 1;

  pthread_attr_t attr;
  pthread_attr_init(&attr);
  pthread_attr_setstacksize(&attr, 8 * 1024 * 1024);
  if(pthread_create(&g_game_thread, &attr, game_thread_entry, a) != 0){
    pthread_attr_destroy(&attr);
    free(a);
    g_game_running = 0;
    return JNI_FALSE;
  }
  pthread_detach(g_game_thread);
  pthread_attr_destroy(&attr);
  return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeStopGame(JNIEnv* env, jclass cls){
  (void)env; (void)cls;
  g_quit = 1;
  pthread_mutex_lock(&g_win_lock);
  pthread_cond_broadcast(&g_win_cond);
  pthread_mutex_unlock(&g_win_lock);
}

JNIEXPORT void JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeSetPadState(
    JNIEnv* env, jclass cls,
    jlong buttons, jint lx, jint ly, jint rx, jint ry){
  (void)env; (void)cls;
  pthread_mutex_lock(&g_pad_lock);
  g_jni_buttons = (u64)buttons;
  g_jni_lx = (i32)lx;
  g_jni_ly = (i32)ly;
  g_jni_rx = (i32)rx;
  g_jni_ry = (i32)ry;
  pthread_mutex_unlock(&g_pad_lock);
}

JNIEXPORT jboolean JNICALL
Java_com_mzlabs_switchrecomp_NativeBridge_nativeIsRunning(JNIEnv* env, jclass cls){
  (void)env; (void)cls;
  return g_game_running ? JNI_TRUE : JNI_FALSE;
}
