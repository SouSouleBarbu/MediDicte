param([string]$Ndk=$env:ANDROID_NDK_HOME)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot
$cpp=Join-Path $root 'app/src/main/cpp'
$lib=Join-Path $root 'app/src/main/jniLibs/arm64-v8a'
$obj=Join-Path $root 'build/glide'
New-Item -ItemType Directory -Force $obj,$lib | Out-Null
if(!$Ndk){$Ndk=Join-Path $root '../android-ndk-r27d'}
$cc=Join-Path $Ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin/clang++.exe'
$flags=@('--target=aarch64-linux-android29','-std=c++20','-O3','-fPIC','-flto','-fvisibility=hidden',"-I$cpp/include")
& $cc @flags '-march=armv8.2-a+fp16' -c "$cpp/src/swipe_fp16.cpp" -o "$obj/fp.o"
if($LASTEXITCODE){throw 'fp16'}
$src=Get-ChildItem "$cpp/src/swipe_*.cpp" | Where-Object Name -ne 'swipe_fp16.cpp' | ForEach-Object FullName
& $cc @flags -shared -static-libstdc++ '-Wl,-z,max-page-size=16384' '-Wl,--exclude-libs,ALL' '-Wl,-soname,libmediglide.so' '-Wl,--no-undefined' -s "$cpp/MediGlide.cpp" @src "$obj/fp.o" -o "$lib/libmediglide.so"
if($LASTEXITCODE){throw 'compilation du moteur'}
Get-Item "$lib/libmediglide.so" | Select-Object Name,Length
