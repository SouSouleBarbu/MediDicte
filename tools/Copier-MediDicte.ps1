#requires -Version 7.4
# Copie explicite d’archives chiffrées. Aucune clé et aucun déchiffrement sur ce trajet.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('\A[A-Za-z0-9][A-Za-z0-9_.-]{0,79}\z')][string]$Serie,
    [Parameter(Mandatory)][string]$Destination,
    [string]$Adb
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if (!$Adb) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $Adb = Join-Path $sdk 'platform-tools\adb.exe'
}
$binary = Get-Item -LiteralPath $Adb
$folder = Get-Item -LiteralPath $Destination
if ($binary.Name -ine 'adb.exe' -or $binary.PSIsContainer -or $binary.FullName -notmatch '^[A-Za-z]:\\' -or
    $binary.PSProvider.Name -ne 'FileSystem' -or $env:ADB_SERVER_SOCKET -or $env:ANDROID_ADB_SERVER_ADDRESS) {
    throw 'Indique le chemin de adb.exe du SDK Android avec son serveur local.'
}
if (!$folder.PSIsContainer -or $folder.PSProvider.Name -ne 'FileSystem' -or $folder.FullName -notmatch '^[A-Za-z]:\\') {
    throw 'Choisis un dossier de destination existant sur ton ordinateur.'
}

# Arguments séparés et lecture binaire bornée. Aucun message ADB n’est inscrit dans les journaux.
function Invoke-JournalAdb {
    param([string[]]$Arguments, [int]$MaxBytes)
    $start = [Diagnostics.ProcessStartInfo]::new($binary.FullName)
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in (@('-s', $Serie) + $Arguments)) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    try {
        $errors = $process.StandardError.BaseStream.CopyToAsync([IO.Stream]::Null)
        $data = [byte[]]::new($MaxBytes + 1)
        $memory = [System.Memory[byte]]::new($data)
        $read = $process.StandardOutput.BaseStream.ReadAtLeastAsync($memory, $data.Length, $false).AsTask()
        if (!$read.Wait(120000) -or $read.Result -gt $MaxBytes -or !$process.WaitForExit(5000) -or
            !$errors.Wait(5000) -or $process.ExitCode -ne 0) {
            throw "Échec de copie. Vérifie le câble, l’autorisation ADB et le dossier Documents/MediDicte."
        }
        [Array]::Resize([ref]$data, $read.Result)
        return ,$data
    } finally {
        if (!$process.HasExited) { $process.Kill() }
        $process.Dispose()
    }
}

# Cette commande fixe ne reçoit aucun nom fourni par le PC.
$probe = @'
test ! -L /sdcard/Documents/MediDicte && cd /sdcard/Documents/MediDicte || exit 3
for f in MediDicte-*.mdlog; do
    test -f "$f" && test ! -L "$f" || continue
    test "$(head -c 6 "$f")" = MDLOG1 || continue
    size=$(wc -c < "$f") || exit 4
    digest=$(sha256sum "$f") || exit 5
    printf '%s %s\n' "$size" "$digest"
done
exit 0
'@
$inventory = Invoke-JournalAdb -Arguments @('shell', $probe.Replace("`r",'')) -MaxBytes 4194304
$lines = [Text.Encoding]::ASCII.GetString($inventory).Split([char]10)
$pattern = '\A\s*([0-9]{1,9})\s+([0-9a-f]{64})\s+(MediDicte-[0-9a-f]{12}-[0-9]{8}-[0-9a-f]{12}\.mdlog)\s*\z'
$copied = $skipped = $failed = 0
foreach ($line in $lines) {
    if (!$line.Trim()) { continue }
    if ($line -cnotmatch $pattern) { $failed++; continue }
    $size = [int]$Matches[1]
    $hash = $Matches[2]
    $name = $Matches[3]
    if ($size -le 34 -or $size -gt 134217728) { $failed++; continue }
    $destinationPath = [IO.Path]::Combine($folder.FullName,$name)
    $tmp = [IO.Path]::Combine($folder.FullName,[IO.Path]::GetRandomFileName())
    $created = $false
    try {
        if (Test-Path -LiteralPath $destinationPath) {
            $present = Get-Item -LiteralPath $destinationPath
            if ($present.PSIsContainer -or $present.LinkType -or $present.Length -ne $size -or
                (Get-FileHash -LiteralPath $destinationPath -Algorithm SHA256).Hash -ine $hash) {
                throw 'Un homonyme différent existe.'
            }
            $skipped++
            continue
        }
        # Le nom a été limité à un format ASCII strict avant de former le chemin.
        $blob = Invoke-JournalAdb -Arguments @('exec-out','cat',"/sdcard/Documents/MediDicte/$name") -MaxBytes $size
        if ($blob.Length -ne $size -or [Text.Encoding]::ASCII.GetString($blob,0,6) -cne 'MDLOG1' -or
            [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($blob)) -ine $hash) {
            throw 'Fichier incomplet ou modifié en cours de copie.'
        }
        $stream = [IO.File]::Open($tmp, 'CreateNew', 'Write', 'None')
        $created = $true
        try { $stream.Write($blob,0,$blob.Length); $stream.Flush($true) }
        finally { $stream.Dispose() }
        if ((Get-FileHash -LiteralPath $tmp -Algorithm SHA256).Hash -ine $hash) { throw 'Vérification impossible.' }
        [IO.File]::Move($tmp,$destinationPath,$false)
        $created = $false
        $copied++
    } catch {
        $failed++
        Write-Warning "Copie refusée pour $name. Vérifie le dossier et les éventuels doublons."
    } finally {
        if ($created) { Remove-Item -LiteralPath $tmp -Force }
    }
}
Write-Output "$copied lot(s) copié(s), $skipped déjà conforme(s), $failed échec(s)."
if ($failed) { throw 'Certains lots sont indisponibles ou différents. Aucun fichier existant remplacé.' }
