cmake_minimum_required(VERSION 3.22)
project(wlbridge C)
add_link_options($<$<NOT:$<CONFIG:Debug>>:-Wl,--strip-all>)
add_library(wlbridge SHARED wlbridge.c)
# Pixel copies and compositing run per frame; debug builds would otherwise use -O0.
target_compile_options(wlbridge PRIVATE -O3 -Wall)
target_link_libraries(wlbridge android log)
add_library(scene3d SHARED scene3d.c mesh3d.c)
target_compile_options(scene3d PRIVATE -O3 -Wall -ffp-contract=off)
target_link_libraries(scene3d m)
# Frost's blur and icon masks, see pixels.c. Its numbers are the Kotlin's too.
add_library(pixels SHARED pixels.c)
target_compile_options(pixels PRIVATE -O3 -Wall -ffp-contract=off)
# android.airpods' L2CAP socket, see aap.c.
add_library(aap SHARED aap.c)
target_compile_options(aap PRIVATE -Wall)
target_link_libraries(aap log)
# procstat and terminal, which the agent app builds too.
include(${CMAKE_CURRENT_SOURCE_DIR}/../../../../core/src/main/cpp/shared.cmake)
