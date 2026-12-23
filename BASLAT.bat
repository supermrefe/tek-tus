@echo off
rem Tek Tus'u baslatir (calisiyorsa penceresini one getirir). Hazir bir yeni surum varsa once onu kurar.
setlocal
cd /d "%~dp0"
set "TT_BIN=bin"
if exist "bin-yeni\HAZIR" call arac\guncelle.bat || ping -n 7 127.0.0.1 >nul
if not exist "bin\TekTus.exe" call derle.cmd || (echo Derleme basarisiz. Visual Studio Build Tools 2022 gerekli; README'ye bak. & pause & exit /b 1)
rem explorer uzerinden acilir ki bu pencere kapaninca Tek Tus kapanmasin.
explorer.exe "%~dp0bin\TekTus.exe"
echo Tek Tus acildi. Saatin yanindaki simgede calisir.
exit /b 0
