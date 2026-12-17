# t9d18 in-game checks, run from the Legion inbox (user session).
$s='C:\LadsQA\t9d18'; Remove-Item "$s\chain.done" -EA 0
function Go($t,$v,$f,$e){ & C:\LadsQA\wk1130\job.ps1 -Tag $t -Versions $v -Script $f -Timeout 600 -SetEnv $e; "$t $(Get-Date -Format HH:mm:ss)" | Out-File "$s\chain.txt" -Append -Encoding ascii }
Go 't9d18-264' '26.4' "$s\mods-264.txt" 'LADS_VERIFY_CAPTURE_SKINLAYERS=1'
Go 't9d18-263' '26.3' "$s\mods-263.txt" 'LADS_VERIFY_CAPTURE_SKINLAYERS=1'
Go 't9d18-1201' '1.20.1' "$s\mods-1201.txt" ''
Go 't9d18-189' '1.8.9' "$s\mods-189.txt" 'LADS_VERIFY_189_ONLY=script'
Go 't9d18-189core' '1.8.9' '' ''
'x' | Out-File "$s\chain.done"
