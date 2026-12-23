# Tek Tuş'un güvenlik duvarı izni: yalnız Tek Tuş'un iki programı, yalnız kendi kapıları, yalnız aynı ev ağı ve Tailscale adresleri. Yönetici ister.
$ErrorActionPreference = 'Stop'
$kim = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $kim.IsInRole('Administrators')) { Write-Host 'Yönetici yetkisi gerekli.'; exit 5 }
$tekTus = Join-Path $PSScriptRoot 'bin\TekTus.exe'; $motor = Join-Path $PSScriptRoot 'bin\TekTusMotor.exe'
# Yalnız bu iki programa ait eski kurallar silinir; liste boşsa silme komutu hiç çalışmaz.
foreach ($p in $tekTus, $motor) { $eski = @(Get-NetFirewallApplicationFilter -Program $p -ErrorAction SilentlyContinue); foreach ($e in $eski) { if ($e.Program -eq $p -and $e.InstanceID) { Remove-NetFirewallRule -Name $e.InstanceID } } }
$uzak = 'LocalSubnet', '100.64.0.0/10'
New-NetFirewallRule -Name 'TekTus-Baglanti' -DisplayName 'Tek Tuş (bağlantı)' -Direction Inbound -Action Allow -Program $tekTus -Protocol TCP -LocalPort 47801 -RemoteAddress $uzak -Profile Any | Out-Null
New-NetFirewallRule -Name 'TekTus-Akis' -DisplayName 'Tek Tuş (görüntü, ses, kol)' -Direction Inbound -Action Allow -Program $motor -Protocol UDP -LocalPort 47802 -RemoteAddress $uzak -Profile Any | Out-Null
Get-NetFirewallRule -Name 'TekTus-*' | Format-Table DisplayName, Enabled, Action
exit 0
