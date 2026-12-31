#requires -Version 7.0
# Le répertoire est la racine synchronisée par Google Drive pour ordinateur.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$DriveRoot,
    [Parameter(Mandatory)][string]$Apk,
    [Parameter(Mandatory)][ValidatePattern('^v\d+\.\d+\.\d+$')][string]$Tag,
    [hashtable]$Headers = @{},
    [int]$WaitSeconds = 0
)
$ErrorActionPreference = 'Stop'
$root = Get-Item -LiteralPath $DriveRoot
if (!$root.PSIsContainer -or $root.PSProvider.Name -ne 'FileSystem') {
    throw 'Dossier Google Drive indisponible.'
}
$source = Get-Item -LiteralPath $Apk
$version = [version]$Tag.Substring(1)
$name = "MediDicte-$version.apk"
$api = 'https://api.github.com/repos/SouSouleBarbu/MediDicte/releases?per_page=100'
$deadline = [DateTime]::UtcNow.AddSeconds($WaitSeconds)
while ($true) {
    $releases = Invoke-RestMethod $api -Headers $Headers -TimeoutSec 30
    $public = @($releases | Where-Object { !$_.draft -and $_.published_at -and $_.tag_name -match '^v\d+\.\d+\.\d+$' })
    $live = @($public | Where-Object tag_name -ceq $Tag)
    if ($live.Count -eq 1) { break }
    if ([DateTime]::UtcNow -ge $deadline) { throw "Publication de $Tag non confirmée. Drive inchangé." }
    Start-Sleep -Seconds 5
}
if ($public | Where-Object { [version]$_.tag_name.Substring(1) -gt $version }) {
    throw 'Une version plus récente est déjà publique.'
}
$asset = @($live[0].assets | Where-Object { $_.name -ceq $name -and $_.state -eq 'uploaded' })
$sha = 'sha256:' + (Get-FileHash -LiteralPath $source.FullName -Algorithm SHA256).Hash
if ($asset.Count -ne 1 -or $asset[0].digest -ne $sha -or $asset[0].size -ne $source.Length) {
    throw 'APK différent de la publication GitHub. Drive inchangé.'
}

# Ne jamais écraser un homonyme. Une nouvelle exécution peut reprendre après la copie.
$destination = Join-Path $root.FullName $name
if (!(Test-Path -LiteralPath $destination)) {
    [System.IO.File]::Copy($source.FullName, $destination, $false)
}
$file = Get-Item -LiteralPath $destination
if ($file.PSIsContainer -or $file.LinkType -or $file.Length -ne $source.Length -or
    ('sha256:' + (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash) -ne $sha) {
    throw 'Copie Drive non conforme. Les anciennes versions sont conservées.'
}
Write-Host "Copie Drive vérifiée pour $name"

# Supprimer uniquement les APK officiels antérieurs, à la racine, identifiés par version et empreinte.
foreach ($old in (Get-ChildItem -LiteralPath $root.FullName -File -Filter '*.apk')) {
    if ($old.LinkType -or $old.DirectoryName -ne $root.FullName -or
        $old.Name -notmatch '^(?:M[eé]diDicte|Diclair)-v?(\d+\.\d+\.\d+)\.apk$') { continue }
    $previous = $Matches[1]
    if ([version]$previous -ge $version) { continue }
    $prior = @($public | Where-Object tag_name -ceq "v$previous")
    if ($prior.Count -ne 1) { continue }
    $known = @($prior[0].assets | Where-Object {
        $_.name -in "MediDicte-$previous.apk","Diclair-$previous.apk" -and $_.state -eq 'uploaded'
    })
    if ($known.Count -ne 1 -or $known[0].size -ne $old.Length -or
        $known[0].digest -ne ('sha256:' + (Get-FileHash -LiteralPath $old.FullName -Algorithm SHA256).Hash)) {
        Write-Warning "Fichier non reconnu, conservé sur Drive ($($old.Name))."
        continue
    }
    Remove-Item -LiteralPath $old.FullName -ErrorAction Stop
    Write-Host "Ancienne version retirée de Drive ($($old.Name))."
}
