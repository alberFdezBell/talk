cmake_minimum_required(VERSION 3.22.1)
project(talk_jni C)

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/libs/${ANDROID_ABI}/libtinyasr.a"
)

add_library(talk_jni SHARED talk_jni.c)

target_include_directories(talk_jni PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/include"
)

target_link_libraries(talk_jni
    tinyasr
    log
    m
    dl
)
