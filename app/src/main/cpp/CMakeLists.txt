cmake_minimum_required(VERSION 3.22.1)
project("pyxelor_native")

include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_TESTS OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    miniz
    GIT_REPOSITORY https://github.com/richgel999/miniz.git
    GIT_TAG 3.0.2
)
FetchContent_MakeAvailable(miniz)

add_library(pyxelor_native SHARED
    native_bridge.cpp
    zip_engine.cpp
)

target_compile_options(pyxelor_native PRIVATE
    -O3
    -flto
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
)

target_link_options(pyxelor_native PRIVATE
    -flto
    -Wl,--gc-sections
    -Wl,--strip-all
)

find_library(log-lib log)
target_link_libraries(pyxelor_native miniz ${log-lib})
