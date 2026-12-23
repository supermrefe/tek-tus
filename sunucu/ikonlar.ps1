# Uygulama ikonlarını üretir (yalnız geliştirme): sunucu\tektus.ico
Add-Type -AssemblyName System.Drawing
$kok = Split-Path $PSScriptRoot
function New-Ikon([int]$n, [double]$oran, [bool]$dolu) {
  $b = New-Object Drawing.Bitmap $n, $n; $g = [Drawing.Graphics]::FromImage($b); $g.SmoothingMode = 'AntiAlias'
  $zemin = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(17, 24, 33)); $acik = New-Object Drawing.SolidBrush ([Drawing.Color]::White); $yesil = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(61, 220, 132))
  if ($dolu) { $g.FillRectangle($zemin, 0, 0, $n, $n) } else { $r = $n * 0.44; $p = New-Object Drawing.Drawing2D.GraphicsPath; $p.AddArc(0, 0, $r, $r, 180, 90); $p.AddArc($n - $r, 0, $r, $r, 270, 90); $p.AddArc($n - $r, $n - $r, $r, $r, 0, 90); $p.AddArc(0, $n - $r, $r, $r, 90, 90); $p.CloseFigure(); $g.FillPath($zemin, $p) }
  $w = $n * $oran; $h = $w * 0.64; $x = ($n - $w) / 2; $y = ($n - $h * 1.22) / 2
  $kal = New-Object Drawing.Pen ([Drawing.Color]::White), ($n * 0.05); $kal.LineJoin = 'Round'; $g.DrawRectangle($kal, [single]$x, [single]$y, [single]$w, [single]$h)
  $g.FillRectangle($acik, [single]($n / 2 - $w * 0.2), [single]($y + $h + $n * 0.07), [single]($w * 0.4), [single]($n * 0.045))
  $d = $h * 0.46; $g.FillEllipse($yesil, [single](($n - $d) / 2), [single]($y + ($h - $d) / 2), [single]$d, [single]$d); $g.Dispose(); $b
}
$m = New-Object IO.MemoryStream; (New-Ikon 256 0.6 $false).Save($m, [Drawing.Imaging.ImageFormat]::Png); $p = $m.ToArray()
$f = [IO.File]::Create("$kok\sunucu\tektus.ico"); $w = New-Object IO.BinaryWriter $f
$w.Write([uint16]0); $w.Write([uint16]1); $w.Write([uint16]1); $w.Write([byte]0); $w.Write([byte]0); $w.Write([byte]0); $w.Write([byte]0); $w.Write([uint16]1); $w.Write([uint16]32); $w.Write([uint32]$p.Length); $w.Write([uint32]22); $w.Write($p); $w.Close()
