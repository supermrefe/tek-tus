@echo off
rem bin-yeni icindeki hazir surumu bin'e alir; eskisi bin-eski'de durur. BASLAT.bat cagirir.
cd /d "%~dp0.."
if exist "bin\TekTus.exe" start "" /wait "bin\TekTus.exe" /durdur
if errorlevel 1 (echo Tek Tus durdurulamadi; saatin yanindaki simgeden Durdur'u secip yeniden dene. & exit /b 1)
if not exist bin mkdir bin
if not exist bin-eski mkdir bin-eski
for %%f in (TekTus.exe TekTusMotor.exe) do if exist "bin\%%f" copy /y "bin\%%f" "bin-eski\%%f" >nul
for %%f in (TekTus.exe TekTusMotor.exe) do copy /y "bin-yeni\%%f" "bin\%%f" >nul || (echo Yeni surum kopyalanamadi: %%f & exit /b 1)
del "bin-yeni\HAZIR"
echo Yeni surum kuruldu.
exit /b 0
