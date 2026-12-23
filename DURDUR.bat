@echo off
rem Tek Tus'u durdurur; bagli telefon varsa baglantisi kesilir.
start "" /wait "%~dp0bin\TekTus.exe" /durdur
if errorlevel 1 (echo Durdurulamadi. Saatin yanindaki simgeden Durdur'u sec. & exit /b 1)
echo Tek Tus durdu.
