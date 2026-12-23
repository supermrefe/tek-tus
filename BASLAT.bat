@echo off
rem Tek Tus'u baslatir (calisiyorsa penceresini one getirir). Hazir bir yeni surum varsa once onu kurar.
cd /d "%~dp0"
if exist "bin-yeni\HAZIR" (call arac\guncelle.bat || exit /b 1)
if not exist "bin\TekTus.exe" call derle.cmd || (echo Derleme basarisiz. & exit /b 1)
rem explorer uzerinden acilir ki bu pencere kapaninca Tek Tus kapanmasin.
explorer.exe "%~dp0bin\TekTus.exe"
echo Tek Tus acildi. Saatin yanindaki simgede calisir.
exit /b 0
