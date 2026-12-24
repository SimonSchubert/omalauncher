set(CORE_CPP ${CMAKE_CURRENT_LIST_DIR})
# ProcShim's /proc/stat, see procstat.c.
add_library(procstat SHARED ${CORE_CPP}/procstat.c)
target_compile_options(procstat PRIVATE -O2 -Wall)
# The built-in terminal (terminal/), see pty.c and vt.c: on libghostty-vt, which scripts/fetch-ghostty-vt.sh builds.
# Without it libterminal is noterminal.c, which fails to load, and the app offers foot only. CMake runs again when
# the script adds or replaces ghostty-vt/, which changes this folder.
get_filename_component(GHOSTTY_VT ${CORE_CPP}/../../../../app/src/main/cpp/ghostty-vt ABSOLUTE)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${GHOSTTY_VT}/..)
if(EXISTS ${GHOSTTY_VT}/${ANDROID_ABI}/libghostty-vt.a)
  add_library(ghostty-vt STATIC IMPORTED)
  set_target_properties(ghostty-vt PROPERTIES IMPORTED_LOCATION ${GHOSTTY_VT}/${ANDROID_ABI}/libghostty-vt.a)
  add_library(terminal SHARED ${CORE_CPP}/pty.c ${CORE_CPP}/vt.c)
  target_include_directories(terminal PRIVATE ${GHOSTTY_VT}/include)
  target_compile_definitions(terminal PRIVATE GHOSTTY_STATIC)
  target_compile_options(terminal PRIVATE -O2 -Wall)
  target_link_options(terminal PRIVATE -Wl,--gc-sections -Wl,--no-undefined)
  target_link_libraries(terminal ghostty-vt m)
else()
  add_library(terminal SHARED ${CORE_CPP}/noterminal.c)
endif()
