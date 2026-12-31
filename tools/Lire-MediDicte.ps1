#requires -Version 7.4
# Lecture locale sous Windows. Aucune clé dans les arguments, dans le journal ou sur disque.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Source,
    [Parameter(Mandatory)][string]$Sortie,
    [ValidatePattern('^[0-9a-f]{12}$')][string]$Appareil
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if (!$IsWindows) { throw 'Utilise PowerShell 7.4+ sur Windows avec une sortie locale NTFS.' }

# Les ACL sont appliquées dès la création, avant de déposer le moindre octet déchiffré.
$destination = Get-Item -LiteralPath $Sortie
if (!$destination.PSIsContainer -or $destination.PSProvider.Name -ne 'FileSystem' -or
    $destination.FullName -notmatch '^[A-Za-z]:\\') { throw 'Choisis un dossier local existant.' }
$drive = [IO.DriveInfo]::new($destination.Root.FullName)
if ($drive.DriveType -ne 'Fixed' -or $drive.DriveFormat -ne 'NTFS') {
    throw 'La sortie doit être sur un disque local NTFS.'
}
for ($parent = $destination; $parent; $parent = $parent.Parent) {
    if ($parent.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        throw 'Choisis une sortie locale sans lien ni jonction.'
    }
}
$item = Get-Item -LiteralPath $Source
if ($item.PSProvider.Name -ne 'FileSystem' -or $item.FullName -notmatch '^[A-Za-z]:\\' -or
    $item.Attributes -band ([IO.FileAttributes]::ReparsePoint -bor [IO.FileAttributes]::Offline) -or
    [IO.DriveInfo]::new([IO.Path]::GetPathRoot($item.FullName)).DriveType -eq 'Network') {
    throw 'Indique une source locale disponible hors connexion.'
}
$pattern = '\AMediDicte-([0-9a-f]{12})-[0-9]{8}-[0-9a-f]{12}\.mdlog\z'
$manual = $false
if ($item.PSIsContainer) {
    $root = $item.FullName
    $files = @(Get-ChildItem -LiteralPath $root -File -Filter '*.mdlog' | Where-Object Name -CMatch $pattern)
} else {
    $root = $item.DirectoryName
    if ($item.Extension -ine '.mdlog') { throw 'Choisis un fichier .mdlog.' }
    $manual = $item.Name -cnotmatch $pattern
    if ($manual -and $Appareil) { throw 'Pour un fichier renommé, omets le filtre Appareil.' }
    $files = @($item)
}
$root = [IO.Path]::TrimEndingDirectorySeparator($root)
if ($destination.FullName -eq $root -or $destination.FullName.StartsWith($root + '\', 'OrdinalIgnoreCase')) {
    throw 'La sortie privée doit être hors du dossier de sauvegarde.'
}
$groups = @($files | Where-Object { !$Appareil -or $_.Name.Split('-')[1] -eq $Appareil } |
    Group-Object -Property { if ($manual) { 'cet export manuel' } else { $_.Name.Split('-')[1] } })
if (!$groups.Count) { throw 'Aucune archive MédiDicte pour cette sélection.' }

if (!('MediDicte.LectureV1' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.IO;
using System.Security;
using System.Security.Cryptography;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
namespace MediDicte {
    public static class LectureV1 {
        static readonly byte[] Header = Encoding.ASCII.GetBytes("MDLOG1");
        public static AesGcm Open(SecureString secret) {
            if (secret == null || secret.Length != 44) throw new FormatException();
            char[] text = new char[secret.Length];
            byte[] key = null;
            IntPtr ptr = Marshal.SecureStringToGlobalAllocUnicode(secret);
            try {
                Marshal.Copy(ptr, text, 0, text.Length);
                key = Convert.FromBase64CharArray(text, 0, text.Length);
                if (key.Length != 32 || text[43] != '=') throw new FormatException();
                return new AesGcm(key, 16);
            } finally {
                Marshal.ZeroFreeGlobalAllocUnicode(ptr);
                Array.Clear(text, 0, text.Length);
                if (key != null) CryptographicOperations.ZeroMemory(key);
            }
        }
        public static byte[] Read(AesGcm aes, string path) {
            using var input = File.OpenRead(path);
            if (input.Length <= 34 || input.Length > 134217728) throw new InvalidDataException();
            byte[] blob = new byte[(int)input.Length];
            input.ReadExactly(blob);
            if (!blob.AsSpan(0,6).SequenceEqual(Header)) throw new InvalidDataException();
            byte[] plain = new byte[blob.Length-34];
            try {
                aes.Decrypt(blob.AsSpan(6,12), blob.AsSpan(18,plain.Length),
                            blob.AsSpan(blob.Length-16,16), plain, Header);
                // Un seul objet JSON par ligne. Ne jamais journaliser de texte déchiffré.
                new UTF8Encoding(false,true).GetCharCount(plain);
                int start = 0;
                while (start < plain.Length) {
                    int end = Array.IndexOf(plain,(byte)10,start);
                    if (end < 0) end = plain.Length;
                    using var line = JsonDocument.Parse(plain.AsMemory(start,end-start));
                    if (line.RootElement.ValueKind != JsonValueKind.Object) throw new InvalidDataException();
                    start = end+1;
                }
                return plain;
            } catch {
                CryptographicOperations.ZeroMemory(plain);
                throw new InvalidDataException();
            }
        }
    }
}
'@
}
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$acl = [Security.AccessControl.FileSecurity]::new()
$acl.SetAccessRuleProtection($true, $false)
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'Allow'))
$written = $existing = $failed = 0
foreach ($group in $groups) {
    $aes = $null
    try {
        foreach ($file in $group.Group) {
            if ($file.Attributes -band ([IO.FileAttributes]::ReparsePoint -bor [IO.FileAttributes]::Offline)) { $failed++; continue }
            $final = [IO.Path]::Combine($destination.FullName, $file.BaseName + '.jsonl')
            if (Test-Path -LiteralPath $final) { $existing++; continue }
            if (!$aes) {
                $secret = Read-Host "Clé d’export pour $($group.Name)" -AsSecureString
                try { $aes = [MediDicte.LectureV1]::Open($secret) }
                catch { throw 'Clé invalide. Recopie les 44 caractères, y compris le signe égal.' }
                finally { if ($secret) { $secret.Dispose() } }
            }
            $plain = $null
            $temporary = [IO.FileInfo]::new([IO.Path]::Combine($destination.FullName, [IO.Path]::GetRandomFileName()))
            $created = $false
            try {
                $plain = [MediDicte.LectureV1]::Read($aes, $file.FullName)
                $stream = [IO.FileSystemAclExtensions]::Create($temporary, 'CreateNew', 'Write', 'None', 8192, 'None', $acl)
                $created = $true
                try { $stream.Write($plain,0,$plain.Length); $stream.Flush($true) }
                finally { $stream.Dispose() }
                [IO.File]::Move($temporary.FullName, $final, $false)
                $created = $false
                $written++
            } catch {
                $failed++
                Write-Warning "Lot non lu pour $($group.Name). Vérifie la clé, l’intégrité du fichier et le dossier privé."
            } finally {
                if ($null -ne $plain) { [Array]::Clear($plain,0,$plain.Length) }
                if ($created) { Remove-Item -LiteralPath $temporary.FullName -Force }
            }
        }
    } finally { if ($aes) { $aes.Dispose() } }
}
Write-Output "$written fichier(s) déchiffré(s), $existing déjà présent(s) ignoré(s), $failed échec(s)."
if ($failed) { throw 'Vérifie les lots signalés avant toute utilisation.' }
