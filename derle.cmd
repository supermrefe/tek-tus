@echo off
rem Motoru (C++) ve sunucuyu (C#) derler. Yalniz gelistirme icin.
setlocal
set VS=C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools
cd /d "%~dp0"
rem TT_BIN verilirse oraya derler (calisan surum kilitliyken deneme icin).
if "%TT_BIN%"=="" set TT_BIN=bin
if not exist %TT_BIN% mkdir %TT_BIN%
if "%1"=="sunucu" goto sunucu
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
cl /nologo /utf-8 /O2 /W3 /EHsc /std:c++20 /MT /DUNICODE /D_UNICODE /guard:cf /Fo%TT_BIN%\ /Fe%TT_BIN%\TekTusMotor.exe motor\motor.cpp ^
  d3d11.lib dxgi.lib mfplat.lib mf.lib mfuuid.lib ole32.lib oleaut32.lib user32.lib advapi32.lib winmm.lib strmiids.lib ws2_32.lib bcrypt.lib setupapi.lib avrt.lib qwave.lib /link /DYNAMICBASE /NXCOMPAT || exit /b 1
if "%1"=="motor" exit /b 0
:sunucu
set REF=C:\Program Files (x86)\Reference Assemblies\Microsoft\Framework\.NETFramework\v4.8
"%VS%\MSBuild\Current\Bin\Roslyn\csc.exe" /nologo /langversion:latest /optimize+ /target:winexe /platform:x64 /out:%TT_BIN%\TekTus.exe ^
  /win32icon:sunucu\tektus.ico /win32manifest:sunucu\app.manifest /nostdlib /noconfig ^
  /r:"%REF%\mscorlib.dll" /r:"%REF%\System.dll" /r:"%REF%\System.Core.dll" /r:"%REF%\System.Drawing.dll" /r:"%REF%\System.Windows.Forms.dll" ^
  /r:"%REF%\Microsoft.CSharp.dll" /r:"%REF%\System.Security.dll" /r:"%REF%\System.Web.Extensions.dll" sunucu\*.cs || exit /b 1
echo Derleme tamam.
