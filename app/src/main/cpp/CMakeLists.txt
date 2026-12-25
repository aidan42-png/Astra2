cmake_minimum_required(VERSION 3.22.1)
project(astra_native)
include(FetchContent)

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI OFF CACHE BOOL "" FORCE)
set(LLAMA_USE_PREBUILT_UI OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_OPENCL ON CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)

# The workflow installs Khronos headers and the Android OpenCL ICD loader into the NDK sysroot.
set(OpenCL_INCLUDE_DIR "${CMAKE_SYSROOT}/usr/include" CACHE PATH "" FORCE)
set(OpenCL_LIBRARY "${CMAKE_SYSROOT}/usr/lib/aarch64-linux-android/libOpenCL.so" CACHE FILEPATH "" FORCE)

FetchContent_Declare(llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 20ec61bb6296e42c27a8fb0e95baf6e7792897f0
)
FetchContent_MakeAvailable(llama)
find_package(OpenCL REQUIRED)

# Keep the existing JNI library available for compatibility, but local Qwen
# inference now uses the same isolated llama-server process architecture as Morrow.
add_library(astra_jni SHARED astra_jni.cpp)
target_link_libraries(astra_jni PRIVATE llama log android OpenCL::OpenCL)

# Morrow packages llama_server(int, char**) behind a tiny executable shared object.
# Android extracts this into nativeLibraryDir; AstraQwenServer launches it directly.
add_executable(astra-qwen astra_server.cpp)
target_link_libraries(astra-qwen PRIVATE llama-server-impl)
set_target_properties(astra-qwen PROPERTIES
    OUTPUT_NAME "astra-qwen"
    SUFFIX ".so"
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/astra-server-out"
)
set(ASTRA_JNI_LIBS "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/arm64-v8a")
set(ASTRA_QWEN_PACKAGED "${ASTRA_JNI_LIBS}/libastra-qwen.so")
add_custom_command(TARGET astra-qwen POST_BUILD
    COMMAND ${CMAKE_COMMAND} -E make_directory "${ASTRA_JNI_LIBS}"
    COMMAND ${CMAKE_COMMAND} -E copy "$<TARGET_FILE:astra-qwen>" "${ASTRA_QWEN_PACKAGED}"
    COMMAND chmod 755 "${ASTRA_QWEN_PACKAGED}"
    # AGP packages astra_jni's direct dependencies automatically, but it does not
    # package these transitive dependencies of the executable server target.
    COMMAND ${CMAKE_COMMAND} -E copy "$<TARGET_FILE:llama-server-impl>" "${ASTRA_JNI_LIBS}/$<TARGET_FILE_NAME:llama-server-impl>"
    COMMAND ${CMAKE_COMMAND} -E copy "$<TARGET_FILE:llama-common>" "${ASTRA_JNI_LIBS}/$<TARGET_FILE_NAME:llama-common>"
    COMMAND ${CMAKE_COMMAND} -E copy "$<TARGET_FILE:mtmd>" "${ASTRA_JNI_LIBS}/$<TARGET_FILE_NAME:mtmd>"
    VERBATIM
)
add_dependencies(astra_jni astra-qwen)
