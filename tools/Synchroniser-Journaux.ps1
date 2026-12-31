#requires -Version 7.4
<#
  Copie locale incrémentale des exports lisibles déjà autorisés sur le téléphone.
  La destination doit être un dossier existant du Drive monté sur ce PC.
  Ne déchiffre rien, ne touche pas aux fichiers du téléphone, ne remplace aucun lot.
  La synchronisation distante reste à la charge de Google Drive pour ordinateur.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Serie,
    [Parameter(Mandatory)][string]$Destination,
    [string]$Adb,
    [string]$Source
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$copied = $same = $failed = 0

# Tous les flux ADB restent privés, y compris les messages de connexion et d'erreur.
function Read-MediAdbBytes([string[]]$Arguments, [int]$Limit) {
    $start = [Diagnostics.ProcessStartInfo]::new($binary.FullName)
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in (@('-s', $Serie) + $Arguments)) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    try {
        $errors = $process.StandardError.BaseStream.CopyToAsync([IO.Stream]::Null)
        $data = [byte[]]::new($Limit + 1)
        $read = $process.StandardOutput.BaseStream.ReadAtLeastAsync(
            [System.Memory[byte]]::new($data), $data.Length, $false).AsTask()
        $timeout = if ($Arguments[0] -eq 'get-state') { 15000 } else { 120000 }
        if (!$read.Wait($timeout) -or $read.Result -gt $Limit -or !$process.WaitForExit(5000) -or
            !$errors.Wait(5000) -or $process.ExitCode -ne 0) { throw 'ADB' }
        [Array]::Resize([ref]$data, $read.Result)
        return ,$data
    } finally {
        if (!$process.HasExited) { $process.Kill() }
        $process.Dispose()
    }
}

function Assert-MediPath([string]$Path, [bool]$Directory) {
    if ($Path -notmatch '\A[A-Za-z]:[\\/]') { throw 'Chemin non local' }
    $item = Get-Item -LiteralPath $Path -Force
    if ($item.PSProvider.Name -ne 'FileSystem' -or $item.PSIsContainer -ne $Directory) { throw 'Type de fichier' }
    $node = $item
    while ($null -ne $node) {
        if ($node.LinkType -or ($node.Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'Lien' }
        $node = if ($node -is [IO.DirectoryInfo]) { $node.Parent } else { $node.Directory }
    }
    return $item
}

function Assert-MediJson([byte[]]$Bytes, [string]$Origin, [string]$Sequence) {
    # Refus des fichiers d'un autre type, mal formés, tronqués ou de source incohérente.
    $text = [Text.UTF8Encoding]::new($false,$true).GetString($Bytes)
    $last = [long]0
    $reader = [IO.StringReader]::new($text)
    try {
        while ($null -ne ($line = $reader.ReadLine())) {
            $document = [Text.Json.JsonDocument]::Parse([string]$line)
            try {
                $row = $document.RootElement
                if ($row.GetProperty('v').GetInt32() -ne 1) { throw 'Version' }
                if ($Sequence) {
                    if ($last -or $row.GetProperty('lastSeq').GetInt64() -ne [long]$Sequence -or
                        $row.GetProperty('events').GetInt64() -lt 1) { throw 'Bilan' }
                    $last = [long]$Sequence
                } else {
                    $seq = $row.GetProperty('seq').GetInt64()
                    if ($seq -le $last -or $row.GetProperty('source').GetString() -cne $Origin -or
                        !$row.GetProperty('type').GetString() -or !$row.GetProperty('id').GetString()) { throw 'Lot' }
                    $last = $seq
                }
            } finally { $document.Dispose() }
        }
        if ($last -le 0) { throw 'Vide' }
    } finally { $reader.Dispose() }
}

function Copy-MediExport([string]$Name, [long]$Size, [string]$Hash, [string]$Origin, [string]$Sequence) {
    if ($Size -le 0 -or $Size -gt 16777216) { throw 'Taille' }
    $folder = Assert-MediPath $Destination $true
    $final = [IO.Path]::Combine($folder.FullName,$Name)
    if (Test-Path -LiteralPath $final) {
        $present = Assert-MediPath $final $false
        if ($present.Length -ne $Size -or (Get-FileHash -LiteralPath $final -Algorithm SHA256).Hash -ine $Hash) {
            throw 'Conflit'
        }
        return $false
    }
    # Le nom est entièrement limité à des caractères ASCII sûrs par le filtre côté PC.
    # Nouvelle vérification des liens au moment de lire le fichier sur le téléphone.
    $read = $prefix + "f=$Name" + [char]10 + 'test -f "$f" && test ! -L "$f" && test "$(stat -c %h "$f")" = 1 && cat "$f"'
    $blob = Read-MediAdbBytes @('exec-out', $read) $Size
    try {
        if ($blob.Length -ne $Size -or [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($blob)) -ine $Hash) {
            throw 'Intégrité'
        }
        Assert-MediJson $blob $Origin $Sequence
        $tmp = [IO.Path]::Combine($folder.FullName,('.'+[IO.Path]::GetRandomFileName()+'.tmp'))
        $created = $false
        try {
            $null = Assert-MediPath $folder.FullName $true
            $file = [IO.File]::Open($tmp, 'CreateNew', 'Write', 'None')
            $created = $true
            try { $file.Write($blob,0,$blob.Length); $file.Flush($true) }
            finally { $file.Dispose() }
            $null = Assert-MediPath $tmp $false
            if ((Get-FileHash -LiteralPath $tmp -Algorithm SHA256).Hash -ine $Hash) { throw 'Écriture' }
            [IO.File]::Move($tmp,$final,$false)
            $created = $false
            return $true
        } finally {
            if ($created) {
                $null = Assert-MediPath $tmp $false
                Remove-Item -LiteralPath $tmp -Force
            }
        }
    } finally { [Array]::Clear($blob) }
}

try {
    if ($Serie -cnotmatch '\A[A-Za-z0-9][A-Za-z0-9_.-]{0,79}\z' -or
        ($Source -and $Source -cnotmatch '\A[0-9a-f]{12}\z')) { throw 'Paramètre' }
    if (!$Adb) {
        $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
        $Adb = Join-Path $sdk 'platform-tools\adb.exe'
    }
    $binary = Assert-MediPath $Adb $false
    if ($binary.Name -ine 'adb.exe' -or $env:ADB_SERVER_SOCKET -or $env:ANDROID_ADB_SERVER_ADDRESS) { throw 'SDK local requis' }
    try { $state = [Text.Encoding]::ASCII.GetString((Read-MediAdbBytes @('get-state') 128)).Trim() }
    catch { return }
    if ($state -cne 'device') { return }
    $null = Assert-MediPath $Destination $true
    $prefix = 'test ! -L /sdcard/Documents && test ! -L /sdcard/Documents/MediDicte && cd /sdcard/Documents/MediDicte || exit 3' + [char]10
    $probe = @'
for f in MediDicte-*.jsonl MediDicte-Bilan-*.json; do
    case "$f" in *[!A-Za-z0-9.-]*) continue ;; esac
    printf '%s\n' "$f" | grep -Eq '^MediDicte-([0-9a-f]{12}-[0-9]{8}-[0-9a-f]{12}\.jsonl|Bilan-[0-9a-f]{12}-[0-9]{8}-[1-9][0-9]{0,18}\.json)$' || continue
    test -f "$f" && test ! -L "$f" && test "$(stat -c %h "$f")" = 1 || continue
    size=$(stat -c %s "$f") || exit 4
    test "$size" -gt 0 && test "$size" -le 16777216 || continue
    digest=$(sha256sum "$f") || exit 5
    printf '%s %s\n' "$size" "$digest"
done
exit 0
'@
    $inventory = Read-MediAdbBytes @('shell',($prefix+$probe.Replace([string][char]13,''))) 4194304
    $pattern = '\A([0-9]{1,9}) +([0-9a-f]{64}) +(?<name>MediDicte-(?:' +
        '(?<src>[0-9a-f]{12})-(?<day>[0-9]{8})-[0-9a-f]{12}\.jsonl|' +
        'Bilan-(?<src>[0-9a-f]{12})-(?<day>[0-9]{8})-(?<seq>[1-9][0-9]{0,18})\.json))\r?\z'
    foreach ($line in [Text.Encoding]::ASCII.GetString($inventory).Split([char]10)) {
        if (!$line) { continue }
        try {
            if ($line -cnotmatch $pattern) { throw 'Inventaire' }
            $entry = $Matches
            if ($Source -and $entry.src -cne $Source) { continue }
            $null = [datetime]::ParseExact($entry.day,'yyyyMMdd',[Globalization.CultureInfo]::InvariantCulture)
            if (Copy-MediExport $entry.name $entry[1] $entry[2] $entry.src $entry['seq']) { $copied++ }
            else { $same++ }
        } catch { $failed++ }
    }
} catch { $failed++ }
Write-Output ('{"copies":'+$copied+',"conformes":'+$same+',"echecs":'+$failed+'}')
if ($failed) { exit 1 }
