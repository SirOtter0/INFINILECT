## Windows x64

The Java notices are under [runtime/legal](runtime/legal/java.base/LICENSE).
Keep the entire runtime, including the module references to java.base.
Windows 10 or 11 x64 supplies the [Universal C Runtime](https://learn.microsoft.com/en-us/cpp/windows/universal-crt-deployment).
The ZIP excludes the Microsoft UCRT and Visual C++ DLLs found in the full
Temurin image. See WINDOWS.txt. Obtain the [Visual C++ v14 Redistributable x64](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist)
directly from Microsoft under its installer terms. Use the current version (14.42 toolset or newer).
The DirectWrite service belongs to Windows. The separate `app/icudtl.dat`
file contains the [ICU data](third-party/icu-LICENSE.txt) delivered with
Skiko. Keep it alongside the DLL and its SHA-256 file.

Skiko's skiko-windows-x64.dll uses DirectWrite and includes the Direct3D
backend. The SPIRV-Cross core, GLSL and HLSL code (Copyright 2015-2021
Arm Limited and Copyright 2016-2021 Robert Konrad) is used under
[Apache-2.0](third-party/Apache-2.0.txt). See the
[Khronos header notices](third-party/khronos-SPIRV.txt) and
[SPIRV-Cross source](https://github.com/KhronosGroup/SPIRV-Cross/tree/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3).
The [D3D12 Memory Allocator](https://github.com/GPUOpen-LibrariesAndSDKs/D3D12MemoryAllocator/tree/169895d529dfce00390a20e69c2f516066fe7a3b)
is distributed under [MIT](third-party/d3d12ma-LICENSE.txt).
