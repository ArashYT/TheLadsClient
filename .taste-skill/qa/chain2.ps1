$s='C:\LadsQA\t9d18'; Remove-Item "$s\chain.done","$s\chain.txt" -EA 0
function Go($t,$v,$f,$e,$w=$true){
  if($w){ Start-Process conhost.exe -WindowStyle Hidden -ArgumentList '--headless','powershell.exe','-NoProfile','-ExecutionPolicy','Bypass','-File',"$s\fin.ps1",$v }
  & C:\LadsQA\wk1130\job.ps1 -Tag $t -Versions $v -Script $f -Timeout 600 -SetEnv $e; "$t $(Get-Date -Format HH:mm:ss)" | Out-File "$s\chain.txt" -Append -Encoding ascii }
$win='LADS_SHOWCASE_WINDOW=1600x900@100,60'
Go 'fin-264' '26.4' "$s\fin-264.txt" $win
Go 'fin-263' '26.3' "$s\fin-263.txt" $win
Go 'fin-1201' '1.20.1' "$s\fin-1201.txt" $win
Go 'fin-189' '1.8.9' "$s\fin-189.txt" 'LADS_VERIFY_189_ONLY=script'
Go 'fin-189core' '1.8.9' '' '' $false
'x' | Out-File "$s\chain.done"
