cmake_minimum_required(VERSION 3.22)
project(llama_jni)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Path to llama.cpp: 4 levels up from app/src/main/cpp/
set(LLAMA_CPP_DIR ${CMAKE_SOURCE_DIR}/../../../../third_party/llama.cpp)

# Pull in llama.cpp (EXCLUDE_FROM_ALL: only builds what llama_jni needs)
add_subdirectory(${LLAMA_CPP_DIR} ${CMAKE_BINARY_DIR}/llama_cpp_build EXCLUDE_FROM_ALL)

add_library(
    llama_jni
    SHARED
    llama_native_jni.cpp
)

target_include_directories(llama_jni PRIVATE
    ${LLAMA_CPP_DIR}/include
    ${LLAMA_CPP_DIR}/ggml/include
)

find_library(log-lib log)

target_link_libraries(
    llama_jni
    llama
    ${log-lib}
)
