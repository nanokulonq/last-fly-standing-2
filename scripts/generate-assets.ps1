# Procedural vector sprites, rasterized at 3x for crisp WebGL rendering.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$assetDirectory = Join-Path (Split-Path $PSScriptRoot -Parent) 'frontend/public/assets'
New-Item -ItemType Directory -Force -Path $assetDirectory | Out-Null
function New-FlySprite([bool]$Boss, [string]$Name) {
    $bitmap = [System.Drawing.Bitmap]::new(240, 300)
    $g = [System.Drawing.Graphics]::FromImage($bitmap)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.ScaleTransform(3, 3)
    $ink = [System.Drawing.Pen]::new([System.Drawing.ColorTranslator]::FromHtml('#111910'), 2.5)
    $wing = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml($(if ($Boss) { '#dba18f' } else { '#deebce' })))
    $body = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml($(if ($Boss) { '#a9533d' } else { '#5b7049' })))
    $head = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml($(if ($Boss) { '#d37752' } else { '#7f9b5f' })))
    $eye = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml($(if ($Boss) { '#ffc86f' } else { '#e0efb1' })))
    $g.FillEllipse($wing, 5, 25, 28, 48); $g.DrawEllipse($ink, 5, 25, 28, 48)
    $g.FillEllipse($wing, 47, 25, 28, 48); $g.DrawEllipse($ink, 47, 25, 28, 48)
    foreach ($side in @(-1, 1)) { foreach ($i in 0..2) { $g.DrawLine($ink, [single](40 + $side * 10), [single](60 + $i * 8), [single](40 + $side * 25), [single](61 + $i * 11)) } }
    $g.FillEllipse($body, 26, 47, 28, 43); $g.DrawEllipse($ink, 26, 47, 28, 43)
    $g.DrawArc($ink, 27, 62, 26, 12, 0, 180); $g.DrawArc($ink, 29, 73, 22, 9, 0, 180)
    $g.FillEllipse($head, 21, 32, 38, 30); $g.DrawEllipse($ink, 21, 32, 38, 30)
    foreach ($x in @(21, 43)) { $g.FillEllipse($eye, $x, 30, 16, 21); $g.DrawEllipse($ink, $x, 30, 16, 21); $g.FillEllipse([System.Drawing.Brushes]::Black, ($x + 6), 34, 4, 10) }
    if ($Boss) {
        $points = [System.Drawing.PointF[]]@([System.Drawing.PointF]::new(25,29), [System.Drawing.PointF]::new(20,12), [System.Drawing.PointF]::new(32,19), [System.Drawing.PointF]::new(40,5), [System.Drawing.PointF]::new(48,19), [System.Drawing.PointF]::new(60,12), [System.Drawing.PointF]::new(55,29))
        $g.FillPolygon([System.Drawing.Brushes]::Goldenrod, $points); $g.DrawPolygon($ink, $points)
    } else { $g.DrawLine($ink, 30, 31, 27, 21); $g.DrawLine($ink, 50, 31, 53, 21) }
    $bitmap.Save((Join-Path $assetDirectory $Name), [System.Drawing.Imaging.ImageFormat]::Png)
    $ink.Dispose(); $wing.Dispose(); $body.Dispose(); $head.Dispose(); $eye.Dispose(); $g.Dispose(); $bitmap.Dispose()
}
New-FlySprite $false 'player.png'
New-FlySprite $true 'boss.png'
$bitmap = [System.Drawing.Bitmap]::new(32, 32)
$g = [System.Drawing.Graphics]::FromImage($bitmap)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.FillEllipse([System.Drawing.Brushes]::White, 3, 3, 26, 26)
$bitmap.Save((Join-Path $assetDirectory 'projectile.png'), [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bitmap.Dispose()
Write-Host 'Generated player.png, boss.png, projectile.png.'
