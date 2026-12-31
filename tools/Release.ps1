#requires -Version 7.0
# Déclencher une publication depuis le poste de signature. Aucun secret dans Git.
[CmdletBinding()]
param(
    [string]$KeyStore = $env:MEDIDICTE_KEYSTORE,
    [string]$PasswordFile = $env:MEDIDICTE_PASSWORD_FILE,
    [string]$Lineage = $env:MEDIDICTE_LINEAGE,
    [string]$DriveRoot = $env:MEDIDICTE_DRIVE_ROOT,
    [switch]$CheckOnly,
    [string]$TestedApk
)
$ErrorActionPreference = 'Stop'
$repository = 'SouSouleBarbu/MediDicte'
$api = "https://api.github.com/repos/$repository"
$signer = 'f1bed7044208319e29d2d2e306b100dc45c4681723a6175bb409fd36ad0d714b'

function Invoke-MediDicteGit {
    $result = & git @args
    if ($LASTEXITCODE) { throw "Échec de git $($args[0])" }
    $result
}

function Get-ApkContents([string]$File) {
    # Le commit enregistré par Gradle peut changer entre les essais et la publication.
    $archive = [System.IO.Compression.ZipFile]::OpenRead($File)
    try {
        foreach ($entry in $archive.Entries) {
            if ($entry.FullName -ceq 'META-INF/version-control-info.textproto') { continue }
            $stream = $entry.Open()
            try { "$($entry.FullName) $((Get-FileHash -InputStream $stream).Hash)" }
            finally { $stream.Dispose() }
        }
    } finally { $archive.Dispose() }
}

function Assert-ReleaseApk([string]$File) {
    $cert = & "$tools/apksigner.bat" verify --print-certs $File
    $digests = @($cert -match '^Signer #\d+ certificate SHA-256 digest:')
    if ($LASTEXITCODE -or $digests.Count -ne 1 -or $digests[0] -ne "Signer #1 certificate SHA-256 digest: $signer") {
        throw 'Signature de distribution incorrecte.'
    }
    $history = & "$tools/apksigner.bat" lineage --in $File --print-certs
    $chain = @($history -match 'in lineage certificate SHA-256 digest:')
    if ($LASTEXITCODE -or $chain.Count -ne 2 -or
        $chain[0] -notlike '* 13fe9aa65f6f8aa049b04e7d3c8f87d080956bcd7a91801281cebeb2eed18dad' -or
        $chain[1] -notlike "* $signer") { throw 'Preuve de rotation incorrecte.' }
    $manifest = & "$tools/aapt.exe" dump badging $File
    $expected = "package: name='org.diclair.ime' versionCode='$code' versionName='$version' "
    if ($LASTEXITCODE -or !$manifest[0].StartsWith($expected) -or ($manifest -match '^application-debuggable')) {
        throw 'Paquet Android, version ou variante incorrects.'
    }
}

if ($TestedApk) { $TestedApk = (Resolve-Path -LiteralPath $TestedApk).Path }
Push-Location (Join-Path $PSScriptRoot '..')
try {
    if ((Invoke-MediDicteGit remote get-url --push origin) -cne "https://github.com/$repository.git") {
        throw 'Le dépôt de destination doit être le dépôt officiel en HTTPS.'
    }
    $head = Invoke-MediDicteGit rev-parse HEAD
    if (!$CheckOnly -and ((Invoke-MediDicteGit branch --show-current) -ne 'main' -or (Invoke-MediDicteGit status --porcelain))) {
        throw 'Valider les changements sur main avant de publier.'
    }
    if (!$env:ANDROID_HOME) { throw 'Configurer ANDROID_HOME.' }
    $tools = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
    & ./gradlew.bat --console=plain :app:testReleaseUnitTest :app:assembleRelease
    if ($LASTEXITCODE) { throw 'Échec de la compilation ou des tests.' }
    $dir = 'app/build/outputs/apk/release'
    $meta = Get-Content "$dir/output-metadata.json" -Raw | ConvertFrom-Json
    $version = $meta.elements[0].versionName
    $code = $meta.elements[0].versionCode
    if ($meta.elements.Count -ne 1 -or $version -notmatch '^\d+\.\d+\.\d+$' -or $code -lt 1) {
        throw 'Version Android invalide ou plusieurs APK.'
    }
    $tag = "v$version"
    $name = "MediDicte-$version.apk"
    $unsigned = (Resolve-Path "$dir/app-release-unsigned.apk").Path
    if ($TestedApk) {
        Assert-ReleaseApk $TestedApk
        if (Compare-Object -CaseSensitive (Get-ApkContents $unsigned) (Get-ApkContents $TestedApk)) {
            throw "Le contenu de l’APK testé diffère de la compilation actuelle."
        }
        $apk = $TestedApk
    } else {
        if (!$KeyStore -or !$PasswordFile -or !$Lineage) { throw 'Configurer la signature locale.' }
        $apk = Join-Path (Resolve-Path 'app/build/outputs') $name
        $options = @('sign', '--ks', $KeyStore, '--ks-type', 'PKCS12', '--ks-pass', "file:$PasswordFile",
            '--v1-signing-enabled', 'false', '--v2-signing-enabled', 'false',
            '--v3-signing-enabled', 'true', '--v4-signing-enabled', 'false',
            '--rotation-min-sdk-version', '28', '--lineage', $Lineage,
            '--out', $apk, $unsigned)
        & "$tools/apksigner.bat" @options
        if ($LASTEXITCODE) { throw 'Signature refusée.' }
        Assert-ReleaseApk $apk
    }
    $digest = 'sha256:' + (Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
    Write-Host "$tag ($code)  $name  $digest"
    if ($CheckOnly) { return }
    if ((Invoke-MediDicteGit rev-parse HEAD) -ne $head -or (Invoke-MediDicteGit status --porcelain)) {
        throw 'Le dépôt a changé pendant les tests.'
    }

    if (!$DriveRoot) { $DriveRoot = & git config --local --get medidicte.driveRoot }
    if ($DriveRoot -and !(Test-Path -LiteralPath $DriveRoot -PathType Container)) {
        throw 'Connecter Google Drive pour ordinateur avant de publier.'
    }

    $account = $repository.Split('/')[0]
    $request = "protocol=https`nhost=github.com`nusername=$account`n`n"
    $credential = ($request | git credential fill) | ConvertFrom-StringData
    if ($LASTEXITCODE -or !$credential.password) { throw 'Connexion GitHub indisponible.' }
    $headers = @{ Authorization = 'Bearer ' + $credential.password; Accept = 'application/vnd.github+json' }
    if ((Invoke-RestMethod 'https://api.github.com/user' -Headers $headers).login -ne $account) {
        throw 'Compte GitHub incorrect.'
    }
    if (Invoke-MediDicteGit ls-remote origin "refs/tags/$tag") {
        throw "Le tag $tag existe déjà. En cas d’échec, relancer la publication dans GitHub Actions."
    }
    $versions = Invoke-RestMethod "$api/releases?per_page=100" -Headers $headers
    $draft = @($versions | Where-Object tag_name -eq $tag)
    if ($draft.Count -gt 1 -or ($draft.Count -and (!$draft[0].draft -or $draft[0].target_commitish -ne $head))) {
        throw 'Une autre publication utilise cette version.'
    }
    Invoke-MediDicteGit push origin "$($head):refs/heads/main"
    if (!$draft.Count) {
        $body = "Installer **$name** par-dessus la version précédente. Le modèle déjà importé reste disponible."
        if (Test-Path "docs/releases/$tag.md") {
            $body = (Get-Content "docs/releases/$tag.md" -Raw -Encoding utf8).Trim()
        }
        $body += "`n`n[Guide](https://github.com/$repository/blob/$tag/README.md) · [Modèle UltiMed v2.1](https://github.com/$repository/releases/download/v0.2.0/MediDicte-UltiMed-v2.1.zip) · [Licences](https://github.com/$repository/blob/$tag/app/src/main/assets/NOTICE.txt)"
        $data = @{
            tag_name = $tag; target_commitish = $head; name = "MédiDicte $version"
            body = $body; draft = $true; prerelease = $true
        } | ConvertTo-Json
        $release = Invoke-RestMethod "$api/releases" -Method Post -Headers $headers -Body $data -ContentType 'application/json; charset=utf-8'
    } else { $release = $draft[0] }
    $asset = $release.assets | Where-Object name -eq $name
    if (!$asset) {
        $url = "https://uploads.github.com/repos/$repository/releases/$($release.id)/assets?name=$name"
        $asset = Invoke-RestMethod $url -Headers $headers -Method Post -InFile $apk -ContentType 'application/vnd.android.package-archive'
    }
    if ($asset.state -ne 'uploaded' -or $asset.digest -ne $digest) { throw 'Échec de la vérification du fichier sur GitHub.' }

    # Le tag déclenche GitHub Actions uniquement après vérification de l’envoi.
    Invoke-MediDicteGit push origin "$($head):refs/tags/$tag"
    Write-Host "Publication automatique lancée pour $tag. https://github.com/$repository/actions/workflows/release.yml"
    if ($DriveRoot) {
        & "$PSScriptRoot/SyncDrive.ps1" -DriveRoot $DriveRoot -Apk $apk -Tag $tag -Headers $headers -WaitSeconds 300
    }
} finally { Pop-Location }
