@echo off
rem Calisan Tek Tus cagirir: yeni surumu kurar ve sessizce yeniden baslatir.
call "%~dp0guncelle.bat"
start "" "%~dp0..\bin\TekTus.exe" /sessiz
exit /b 0
