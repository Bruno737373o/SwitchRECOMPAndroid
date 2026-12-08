cmake_minimum_required(VERSION 3.22.1)
project(switchrecomp LANGUAGES C CXX)

set(RT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../runtime")

include_directories(
    "${RT_DIR}"
    "${RT_DIR}/bcn"
    "${RT_DIR}/spvc"
    "${RT_DIR}/oh264/include"
    "${RT_DIR}/opus/include"
)

set(SWR_SOURCES
    "${RT_DIR}/plat.c"
    "${RT_DIR}/mem.c"
    "${RT_DIR}/kernel.c"
    "${RT_DIR}/ipc.c"
    "${RT_DIR}/svc_core.c"
    "${RT_DIR}/audio.c"
    "${RT_DIR}/svc_hid.c"
    "${RT_DIR}/svc_fs.c"
    "${RT_DIR}/svc_vi.c"
    "${RT_DIR}/nvdrv.c"
    "${RT_DIR}/gpu.c"
    "${RT_DIR}/gpu_engines.c"
    "${RT_DIR}/gpu_3d.c"
    "${RT_DIR}/loader.c"
    "${RT_DIR}/main.c"
    "${RT_DIR}/host1x.c"
    "${RT_DIR}/snxvk_glue.c"
    "${RT_DIR}/lsfg_stub.c"
    "${RT_DIR}/gpu_gl.c"
    "${RT_DIR}/gl_load.c"
    "${RT_DIR}/shader.c"
    "${RT_DIR}/shader_proc.c"
    "${RT_DIR}/astc.c"
    "${RT_DIR}/glq.c"
    "${RT_DIR}/glq_gen.c"
    "${RT_DIR}/backend_android.c"
    "${RT_DIR}/bcn/bcn.cpp"
    "${RT_DIR}/bcn/bcdec.cpp"
)

add_library(switchrecomp SHARED ${SWR_SOURCES})

find_library(LOG_LIB log)
find_library(ANDROID_LIB android)
find_library(AAUDIO_LIB aaudio)
find_library(EGL_LIB EGL)
find_library(GLES3_LIB GLESv3)

target_link_libraries(switchrecomp
    ${LOG_LIB}
    ${ANDROID_LIB}
    ${AAUDIO_LIB}
    ${EGL_LIB}
    ${GLES3_LIB}
    m
    dl
    z
)
