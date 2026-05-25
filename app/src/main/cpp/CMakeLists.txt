cmake_minimum_required(VERSION 3.22)
project(llama_jni)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Step Native-1: minimal stub build — no llama.cpp yet.
# Step Native-2 will add: add_subdirectory(${LLAMA_CPP_DIR} ...) and link llama/llama-common.
add_library(
    llama_jni
    SHARED
    llama_native_jni.cpp
)

find_library(log-lib log)

target_link_libraries(
    llama_jni
    ${log-lib}
)
