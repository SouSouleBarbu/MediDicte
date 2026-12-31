#requires -Version 7.0
param([string]$Apk)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot
if(!$Apk){$Apk=Join-Path $root '../MediDicte-0.4.0.apk'}
$dest=Join-Path $root 'app/src/main/assets/MediDicte-UltiMed-v2.1.zip'
$hash='eb67f6f5b132cb10ed9c351a272cacf5d44040fab233f53070b2db3e05ebc0ad'
if(Test-Path -LiteralPath $dest){
 if((Get-FileHash -LiteralPath $dest).Hash -ne $hash){throw 'Il existe déjà une autre version du modèle.'}
 Write-Output 'Le modèle est déjà vérifié.'
 return
}
$archive=[IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Apk).Path)
try{
 $e=$archive.GetEntry('assets/MediDicte-UltiMed-v2.1.zip')
 if(!$e -or $e.Length -ne 667873368){throw 'Modèle absent ou incomplet'}
 $stream=$e.Open()
 try{if((Get-FileHash -InputStream $stream).Hash -ne $hash){throw 'Empreinte invalide'}}finally{$stream.Dispose()}
 [IO.Compression.ZipFileExtensions]::ExtractToFile($e,$dest,$false)
}finally{$archive.Dispose()}
Write-Output 'UltiMed v2.1 vérifié et restauré depuis la version signée.'
