param([string]$dir,[string]$out,[string]$names,[int]$w=800)
Add-Type -AssemblyName System.Drawing
$n=$names -split ','; $imgs=@($n | ?{ Test-Path "$dir\$_" } | %{ [Drawing.Image]::FromFile("$dir\$_") })
$h=[int]($w*$imgs[0].Height/$imgs[0].Width); $rows=[Math]::Ceiling($imgs.Count/2)
$b=New-Object Drawing.Bitmap ($w*2),($h*$rows); $g=[Drawing.Graphics]::FromImage($b); $g.InterpolationMode='HighQualityBicubic'
for($i=0;$i -lt $imgs.Count;$i++){ $g.DrawImage($imgs[$i],($i%2)*$w,[Math]::Floor($i/2)*$h,$w,$h) }
$b.Save($out,[Drawing.Imaging.ImageFormat]::Png); "$($imgs[0].Width)x$($imgs[0].Height) n=$($imgs.Count)"
