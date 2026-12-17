param([int]$From,[int]$To)
Set-Location $PSScriptRoot
$s = Get-Content -Raw style.txt
$all = @(Get-Content list.txt | ? { $_ })
for ($k=$From; $k -le $To; $k++) {
  $out = "$PSScriptRoot\sheet{0:d2}.png" -f $k
  if (Test-Path $out) { continue }
  $part = @($all[(16*$k)..([Math]::Min(16*$k+15,$all.Count-1))] | % { $_.Split('|')[1] })
  while ($part.Count -lt 16) { $part += 'plain filled circle' }
  $rows = 0..3 | % { "Row $($_+1): " + ($part[(4*$_)..(4*$_+3)] -join '; ') + '.' }
  & "C:\Users\Administrator\Documents\Local AI\agy-image.ps1" -Prompt ($s + ($rows -join "`n")) -Out $out -Timeout 400 *>> "gen$From.log"
}
