@echo off
rem bin-yeni icindeki hazir surumu bin'e alir; eskisi bin-eski'de durur. BASLAT.bat cagirir.
cd /d "%~dp0.." || exit /b 1
setlocal enabledelayedexpansion
ver >nul
if exist "bin\TekTus.exe" start "" /wait "bin\TekTus.exe" /durdur
if errorlevel 1 (echo Tek Tus durdurulamadi; saatin yanindaki simgeden Durdur'u secip yeniden dene. & exit /b 1)
if not exist bin mkdir bin
if not exist bin-eski mkdir bin-eski
for %%f in (TekTusMotor.exe TekTus.exe Bilgisayarim.apk apk.txt) do if exist "bin\%%f" copy /y "bin\%%f" "bin-eski\%%f" >nul
rem Windows, kapanan programin dosyasini kisa sure daha kilitli tutabilir: en cok 15 sn yeniden denenir.
set DENEME=0
:kopya
set KALDI=
for %%f in (TekTusMotor.exe TekTus.exe Bilgisayarim.apk apk.txt) do if exist "bin-yeni\%%f" copy /y "bin-yeni\%%f" "bin\%%f" >nul 2>nul || set KALDI=%%f
if not defined KALDI goto tamam
set /a DENEME+=1
if !DENEME! lss 15 (ping -n 2 127.0.0.1 >nul & goto kopya)
rem Yarim kalmasin: hepsi eski surume doner.
for %%f in (TekTusMotor.exe TekTus.exe Bilgisayarim.apk apk.txt) do if exist "bin-eski\%%f" copy /y "bin-eski\%%f" "bin\%%f" >nul 2>nul
echo Yeni surum kurulamadi (!KALDI! kilitli); eski surum acilacak. Biraz sonra yeniden dene.
exit /b 2
:tamam
del "bin-yeni\HAZIR"
echo Yeni surum kuruldu.
exit /b 0
