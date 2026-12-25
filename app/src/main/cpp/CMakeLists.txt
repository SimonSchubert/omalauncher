cmake_minimum_required(VERSION 3.22)
project(wlbridge C)
add_link_options($<$<NOT:$<CONFIG:Debug>>:-Wl,--strip-all>)
add_library(wlbridge SHARED wlbridge.c netports.c)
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
# ProcShim's /proc/stat, see procstat.c.
add_library(procstat SHARED procstat.c)
target_compile_options(procstat PRIVATE -O2 -Wall)
# The built-in terminal (terminal/), see pty.c and vt.c: on libghostty-vt, which scripts/fetch-ghostty-vt.sh builds.
# Without it libterminal is noterminal.c, which fails to load, and the app offers foot only. CMake runs again when
# the script adds or replaces ghostty-vt/, which changes this folder.
set(GHOSTTY_VT ${CMAKE_CURRENT_SOURCE_DIR}/ghostty-vt)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR})
if(EXISTS ${GHOSTTY_VT}/${ANDROID_ABI}/libghostty-vt.a)
  add_library(ghostty-vt STATIC IMPORTED)
  set_target_properties(ghostty-vt PROPERTIES IMPORTED_LOCATION ${GHOSTTY_VT}/${ANDROID_ABI}/libghostty-vt.a)
  add_library(terminal SHARED pty.c vt.c)
  target_include_directories(terminal PRIVATE ${GHOSTTY_VT}/include)
  target_compile_definitions(terminal PRIVATE GHOSTTY_STATIC)
  target_compile_options(terminal PRIVATE -O2 -Wall)
  target_link_options(terminal PRIVATE -Wl,--gc-sections -Wl,--no-undefined)
  target_link_libraries(terminal ghostty-vt m)
else()
  add_library(terminal SHARED noterminal.c)
endif()
