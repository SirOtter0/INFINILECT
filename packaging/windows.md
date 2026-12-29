## Windows x64

The Java notices are under [runtime/legal](runtime/legal/java.base/LICENSE).
Keep the entire runtime, including the module references to java.base.
Temurin supplies the Windows C/C++ runtime DLLs alongside its own DLLs.
The DirectWrite service belongs to Windows. The separate `app/icudtl.dat`
file contains the [ICU data](third-party/icu-LICENSE.txt) delivered with
Skiko. Keep it alongside the DLL and its SHA-256 file.

Skiko's skiko-windows-x64.dll uses DirectWrite and includes the Direct3D
backend. Its SPIRV-Cross code (Copyright 2015-2021 Arm Limited) is used
under [Apache-2.0](third-party/Apache-2.0.txt). See the
[SPIRV-Cross source](https://github.com/KhronosGroup/SPIRV-Cross/tree/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3).
The [D3D12 Memory Allocator](https://github.com/GPUOpen-LibrariesAndSDKs/D3D12MemoryAllocator/tree/169895d529dfce00390a20e69c2f516066fe7a3b)
is distributed under [MIT](third-party/d3d12ma-LICENSE.txt).
