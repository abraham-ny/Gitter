cmake_minimum_required(VERSION 3.22.1)
project(gitter_native C)
include(FetchContent)
# libgit2 defaults to C90, which cannot parse the mbedTLS headers.
set(CMAKE_C_STANDARD 99 CACHE STRING "" FORCE)
# Keep GNU extensions on: libssh2 needs u_int, and libgit2 would otherwise cache them off.
set(CMAKE_C_EXTENSIONS ON CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(ENABLE_PROGRAMS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTING OFF CACHE BOOL "" FORCE)
set(MBEDTLS_FATAL_WARNINGS OFF CACHE BOOL "" FORCE)
FetchContent_Declare(mbedtls
    URL https://github.com/Mbed-TLS/mbedtls/releases/download/mbedtls-3.6.8/mbedtls-3.6.8.tar.bz2
    URL_HASH SHA256=bc54b818e87f49c0b3281dd85d24adaede0e63b4e822e3fbd49c005a38b9595b)
FetchContent_MakeAvailable(mbedtls)
set(MBEDTLS_INCLUDE_DIR ${mbedtls_SOURCE_DIR}/include CACHE PATH "" FORCE)
set(MBEDTLS_LIBRARY mbedtls CACHE STRING "" FORCE)
set(MBEDX509_LIBRARY mbedx509 CACHE STRING "" FORCE)
set(MBEDCRYPTO_LIBRARY mbedcrypto CACHE STRING "" FORCE)
set(CRYPTO_BACKEND mbedTLS CACHE STRING "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_STATIC_LIBS ON CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(ENABLE_ZLIB_COMPRESSION OFF CACHE BOOL "" FORCE)
# libssh2 exports its target, which CMake refuses if it depends on unexported ones.
# So give it mbedTLS as file paths; the final link below pulls in the real targets.
foreach(pair "MBEDTLS_LIBRARY;mbedtls" "MBEDX509_LIBRARY;mbedx509" "MBEDCRYPTO_LIBRARY;mbedcrypto")
    list(GET pair 0 variable)
    list(GET pair 1 library)
    set(${variable} ${mbedtls_BINARY_DIR}/library/lib${library}.a CACHE STRING "" FORCE)
endforeach()
FetchContent_Declare(libssh2
    URL https://github.com/libssh2/libssh2/releases/download/libssh2-1.11.1/libssh2-1.11.1.tar.gz
    URL_HASH SHA256=d9ec76cbe34db98eec3539fe2c899d26b0c837cb3eb466a56b0f109cabf658f7)
FetchContent_MakeAvailable(libssh2)
# libgit2 takes the target names instead.
set(MBEDTLS_LIBRARY mbedtls CACHE STRING "" FORCE)
set(MBEDX509_LIBRARY mbedx509 CACHE STRING "" FORCE)
set(MBEDCRYPTO_LIBRARY mbedcrypto CACHE STRING "" FORCE)
# Point libgit2 at the libssh2 built above, never at one found on the build machine.
set(CMAKE_DISABLE_FIND_PACKAGE_PkgConfig ON)
set(LIBSSH2_INCLUDE_DIR ${libssh2_SOURCE_DIR}/include CACHE PATH "" FORCE)
set(LIBSSH2_LIBRARY libssh2_static CACHE STRING "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(BUILD_CLI OFF CACHE BOOL "" FORCE)
set(USE_SSH libssh2 CACHE STRING "" FORCE)
set(USE_HTTPS mbedTLS CACHE STRING "" FORCE)
set(USE_BUNDLED_ZLIB ON CACHE BOOL "" FORCE)
set(REGEX_BACKEND builtin CACHE STRING "" FORCE)
FetchContent_Declare(libgit2
    URL https://github.com/libgit2/libgit2/archive/refs/tags/v1.9.8.tar.gz
    URL_HASH SHA256=392a850a06ae1810364c0bbdf0c7c25c969a0b9191455a44c256b8c65d4fa4ff)
FetchContent_MakeAvailable(libgit2)
add_library(gitter_native SHARED gitter.c)
target_include_directories(gitter_native PRIVATE ${libgit2_SOURCE_DIR}/include)
# libgit2 passes mbedTLS on as -l flags, so the linker also needs the directory.
target_link_directories(gitter_native PRIVATE ${mbedtls_BINARY_DIR}/library ${libssh2_BINARY_DIR}/src)
target_link_libraries(gitter_native PRIVATE libgit2package libssh2_static mbedtls mbedx509 mbedcrypto)
target_link_options(gitter_native PRIVATE "-Wl,-z,max-page-size=16384")
set_target_properties(gitter_native PROPERTIES C_STANDARD 11)
