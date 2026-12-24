cmake_minimum_required(VERSION 3.22)
project(core C)
add_link_options($<$<NOT:$<CONFIG:Debug>>:-Wl,--strip-all>)
include(${CMAKE_CURRENT_SOURCE_DIR}/shared.cmake)
