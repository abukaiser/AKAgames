# Desktop build of Filament's Android JNI bridge, for rendering checks off the phone.
set(A ${CMAKE_SOURCE_DIR}/android)
set(F ${A}/filament-android/src/main/cpp)
set(G ${A}/gltfio-android/src/main/cpp)
set(JNI_INC $ENV{JAVA_HOME}/include $ENV{JAVA_HOME}/include/linux)

add_library(filament-jni SHARED
    ${F}/BufferObject.cpp ${F}/Camera.cpp ${F}/Colors.cpp ${F}/ColorGrading.cpp ${F}/Engine.cpp
    ${F}/EntityManager.cpp ${F}/Fence.cpp ${F}/IndexBuffer.cpp ${F}/IndirectLight.cpp
    ${F}/LightManager.cpp ${F}/Material.cpp ${F}/MaterialInstance.cpp ${F}/MathUtils.cpp
    ${F}/MorphTargetBuffer.cpp ${F}/RenderableManager.cpp ${F}/Renderer.cpp ${F}/RenderTarget.cpp
    ${F}/Scene.cpp ${F}/SkyBox.cpp ${F}/SkinningBuffer.cpp ${F}/Stream.cpp ${F}/SurfaceOrientation.cpp
    ${F}/SwapChain.cpp ${F}/Texture.cpp ${F}/TextureSampler.cpp ${F}/ToneMapper.cpp
    ${F}/TransformManager.cpp ${F}/VertexBuffer.cpp ${F}/View.cpp ${F}/Filament.cpp
    ${A}/common/CallbackUtils.cpp ${A}/common/NioUtils.cpp ${A}/common/JniUtils.cpp
    ${CMAKE_SOURCE_DIR}/filament/backend/src/VirtualMachineEnv.cpp)
target_include_directories(filament-jni PRIVATE ${A} ${JNI_INC}
    ${CMAKE_SOURCE_DIR}/filament/backend/include ${CMAKE_SOURCE_DIR}/filament/backend/src
    ${CMAKE_SOURCE_DIR}/filament/src)
target_compile_definitions(filament-jni PRIVATE FILAMENT_SUPPORTS_VULKAN=1)
target_link_libraries(filament-jni PRIVATE filament backend utils filaflat filabridge ibl-lite
    filament-generatePrefilterMipmap PUBLIC geometry)

add_library(gltfio-jni SHARED
    ${G}/Animator.cpp ${G}/AssetLoader.cpp ${G}/FilamentAsset.cpp ${G}/FilamentInstance.cpp
    ${G}/MaterialKey.cpp ${G}/UbershaderProvider.cpp ${G}/ResourceLoader.cpp ${A}/common/NioUtils.cpp)
target_compile_definitions(gltfio-jni PRIVATE GLTFIO_DRACO_SUPPORTED=1)
target_include_directories(gltfio-jni PRIVATE ${A} ${JNI_INC}
    ${CMAKE_SOURCE_DIR}/third_party/draco/src ${CMAKE_SOURCE_DIR}/third_party/draco/tnt ${CMAKE_BINARY_DIR}/jniinc)
target_link_libraries(gltfio-jni PRIVATE gltfio_core ktxreader stb basis_transcoder uberarchive
    dracodec utils uberzlib filament-jni filament)
