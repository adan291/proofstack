# Run after mvn verify, using the JDK 25 jpackage tool.
[CmdletBinding()]
param([string]$Destination)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root 'proofstack-cli/target/proofstack.jar'
if (!(Test-Path -LiteralPath $jar)) { throw 'Ejecuta mvn verify antes de empaquetar.' }
if (!$Destination) { $Destination = Join-Path $root 'target/windows' }
$Destination = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Destination)
$image = Join-Path $Destination 'Proofstack'
if (Test-Path -LiteralPath $image) { throw 'Ya existe la imagen. Elige otra carpeta con -Destination.' }
$stage = Join-Path $root ('target/jpackage-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
Copy-Item -LiteralPath $jar -Destination $stage
$modules = 'java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,java.xml,jdk.crypto.ec,jdk.httpserver,jdk.unsupported,jdk.zipfs,jdk.localedata'
& jpackage --type app-image --dest $Destination --name Proofstack --input $stage --main-jar proofstack.jar --main-class dev.proofstack.cli.ProofstackCli --add-modules $modules --win-console
if ($LASTEXITCODE) { throw 'Ha fallado jpackage.' }
$exe = Join-Path $image 'Proofstack.exe'
Copy-Item -LiteralPath (Join-Path $root 'profiles/example/profile.yaml') -Destination (Join-Path $image 'example.yaml')
Copy-Item -LiteralPath (Join-Path $root 'variants') -Destination $image -Recurse
Copy-Item -LiteralPath (Join-Path $root 'docs/guia-versiones.md') -Destination (Join-Path $image 'LEEME.txt')
Copy-Item -LiteralPath (Join-Path $root 'LICENSE') -Destination $image
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Abrir Studio.cmd') -Destination $image
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Demo.cmd') -Destination $image
$oldPath = $env:PATH
$oldJava = $env:JAVA_HOME
try {
    $env:JAVA_HOME = ''
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
    & $exe --version
    if ($LASTEXITCODE) { throw 'El ejecutable no arranca.' }
    & $exe build (Join-Path $image 'example.yaml') --with-cv --project-pages --theme minimal --cv-variant (Join-Path $image 'variants/brief.properties') --out (Join-Path $stage 'smoke')
    if ($LASTEXITCODE) { throw 'Falló la prueba de generación sin Java externo.' }
} finally {
    $env:PATH = $oldPath
    $env:JAVA_HOME = $oldJava
}
$zip = Join-Path $Destination 'Proofstack-Windows.zip'
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($image, $zip, [IO.Compression.CompressionLevel]::Fastest, $true)
Get-FileHash -LiteralPath $zip
