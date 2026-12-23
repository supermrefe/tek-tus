# APK imza parolasını üretir/okur: DPAPI ile yalnız bu Windows hesabında açılır.
Add-Type -AssemblyName System.Security; $y = Join-Path $PSScriptRoot '..\veri\apk-imza.parola'
if (-not (Test-Path $y)) { $b = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [IO.File]::WriteAllBytes($y, [Security.Cryptography.ProtectedData]::Protect($b, $null, 'CurrentUser')) }
[Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($y), $null, 'CurrentUser')) -replace '[+/=]', 'x'
