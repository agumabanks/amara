cmake_minimum_required(VERSION 3.22.1)
project(sanaa_agent)

add_library(sanaa_agent SHARED message_parser.cpp action_scheduler.cpp argb_yuv420.cpp video_pixels.cpp)
# The per-frame pixel loop must be optimized in internal debug builds too.
set_source_files_properties(argb_yuv420.cpp PROPERTIES COMPILE_OPTIONS "-O2")
find_library(log-lib log)
target_link_libraries(sanaa_agent ${log-lib})
