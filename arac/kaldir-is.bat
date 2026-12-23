@echo off
title Tek Tus - kaldir
echo Silinecekler: acilista baslama, guvenlik duvari izni, eslesmis telefonlar, sertifika ve gunluk.
echo Kalacaklar: Tailscale, sanal kol surucusu (ViGEmBus), uygulamanin imza anahtari (yeni surum eskisinin ustune kurulabilsin) ve bu proje klasoru.
choice /c EH /n /m "Kaldirilsin mi? (E/H) "
if errorlevel 2 exit /b 0
start "" /wait "%~dp0..\bin\TekTus.exe" /durdur
if errorlevel 1 (echo Tek Tus durdurulamadi; hicbir sey silinmedi. & pause & exit /b 1)
start "" /wait "%~dp0..\bin\TekTus.exe" /kaldir
powershell -NoProfile -Command "if (Get-NetFirewallRule -Name 'TekTus-*' -EA SilentlyContinue) { Start-Process powershell -Verb RunAs -Wait -ArgumentList '-NoProfile','-Command','Remove-NetFirewallRule -Name TekTus-*' }; if (Get-NetFirewallRule -Name 'TekTus-*' -EA SilentlyContinue) { Write-Host 'UYARI: guvenlik duvari izni silinemedi (Windows onayi verilmedi).' }"
for %%f in ("%~dp0..\veri\*") do if /i not "%%~nf"=="apk-imza" del /q "%%f"
echo.
echo Bitti. Telefondaki uygulamayi basili tutup kaldirabilirsin.
pause
