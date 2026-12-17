$s = Get-Content -Raw style.txt
$p = $s + @'
Row 1: heart with a pulse line cut out; chicken drumstick; glass experience bottle; three hearts side by side.
Row 2: chestplate armor; shield with a check mark cut out; round potion flask; two potion flasks.
Row 3: standing person full body; square pixel head with two eyes; open chest box; tombstone.
Row 4: horse head; map pin; compass with needle; horizontal ruler strip with tick marks.
'@
& "C:\Users\Administrator\Documents\Local AI\agy-image.ps1" -Prompt $p -Out "$PWD\test1.png" -Timeout 300
