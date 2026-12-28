param([switch]$Installer)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path $PSScriptRoot).Path
$lib = Join-Path $root 'lib'
$version = '25.0.1'
$javafxBase = 'https://repo1.maven.org/maven2/org/openjfx'
$concentusUrl = 'https://repo.maven.apache.org/maven2/io/github/jaredmdobson/concentus/1.0.2/concentus-1.0.2.jar'
$dependencies = @(
    @{ Name='javafx-base-25.0.1-win.jar'; Uri="$javafxBase/javafx-base/$version/javafx-base-$version-win.jar"; Sha256='1BC6CDA07527DE0E2BFCE935A759F4680129E3E17793CE3188F2C2CDCF867AAC' },
    @{ Name='javafx-graphics-25.0.1-win.jar'; Uri="$javafxBase/javafx-graphics/$version/javafx-graphics-$version-win.jar"; Sha256='B419D05DD0C12A060115641D4539D7DDD17DDE59471128FAA95F9E173D47E2F3' },
    @{ Name='javafx-controls-25.0.1-win.jar'; Uri="$javafxBase/javafx-controls/$version/javafx-controls-$version-win.jar"; Sha256='341070B7E38CC1DAB54B32D5A6E856091539AB5D42231CCC244287A64DC81EE5' },
    @{ Name='javafx-web-25.0.1-win.jar'; Uri="$javafxBase/javafx-web/$version/javafx-web-$version-win.jar"; Sha256='F8048AC39567C4EDE28C6C6D8B28CF1F205D5612FE1F4DDD1B127102064D8A8F' },
    @{ Name='javafx-media-25.0.1-win.jar'; Uri="$javafxBase/javafx-media/$version/javafx-media-$version-win.jar"; Sha256='E1EDD7A7B6A95D03525244BD94F6344ED0677BDB5EC04A00A8446E1ED93A7B6C' },
    @{ Name='concentus-1.0.2.jar'; Uri=$concentusUrl; Sha256='3584DA8A1AC7E0814A03CE3C1B1E70250BF7B07668BC39EEA1048796D6471CE3' }
)
New-Item -ItemType Directory -Path $lib -Force | Out-Null
foreach ($dependency in $dependencies) {
    $target = Join-Path $lib $dependency.Name
    if (-not (Test-Path $target)) { Invoke-WebRequest -Uri $dependency.Uri -OutFile $target }
    $actual = (Get-FileHash $target -Algorithm SHA256).Hash
    if ($actual -ne $dependency.Sha256) { throw "SHA-256 mismatch for $($dependency.Name): $actual" }
}
$build = Join-Path $root 'build'
if (Test-Path $build) { Remove-Item $build -Recurse -Force }
$classes = Join-Path $build 'classes'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$javaFiles = Get-ChildItem (Join-Path $root 'src\main\java') -Recurse -Filter '*.java' | ForEach-Object FullName
javac --module-path $lib --add-modules javafx.controls,javafx.web,jdk.jsobject,java.prefs,java.logging -d $classes $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }
Copy-Item (Join-Path $root 'src\main\resources\*') $classes -Recurse -Force
$jar = Join-Path $root 'build\LAN-Call.jar'
jar --create --file $jar --main-class lancall.LanCallApp -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar failed with exit code $LASTEXITCODE" }
$input = Join-Path $root 'build\package-input'
New-Item -ItemType Directory -Path $input -Force | Out-Null
Copy-Item $jar $input -Force
Copy-Item (Join-Path $lib 'concentus-1.0.2.jar') $input -Force
$licenseInput = Join-Path $input 'licenses'
New-Item -ItemType Directory -Path $licenseInput -Force | Out-Null
Get-ChildItem (Join-Path $root 'LICENSES') -File | Copy-Item -Destination $licenseInput -Force
$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Path $dist -Force | Out-Null
$appImage = Join-Path $dist 'LAN-Call'
if (Test-Path $appImage) { Remove-Item $appImage -Recurse -Force }
$icon = Join-Path $root 'src\main\resources\lancall-icon.ico'
jpackage --type app-image --icon $icon --name LAN-Call --dest $dist --input $input --main-jar LAN-Call.jar --main-class lancall.LanCallApp --module-path $lib --add-modules javafx.controls,javafx.web,javafx.media,java.desktop,jdk.jsobject,java.prefs,java.logging --app-version 1.0 --vendor LAN-Call
if ($LASTEXITCODE -ne 0) { throw "jpackage failed with exit code $LASTEXITCODE" }
if (-not (Test-Path (Join-Path $appImage 'LAN-Call.exe'))) { throw 'LAN-Call.exe was not created' }
Write-Host "Created $appImage\LAN-Call.exe"


if ($Installer) {
    $installerDir = Join-Path $dist 'installer'
    if (Test-Path $installerDir) { Remove-Item $installerDir -Recurse -Force }
    New-Item -ItemType Directory -Path $installerDir -Force | Out-Null
    jpackage --type msi --name LAN-Call --app-image $appImage --dest $installerDir --app-version 1.0 --vendor LAN-Call --win-per-user-install --win-menu --win-shortcut --win-menu-group LAN-Call --win-upgrade-uuid 2305c36a-81cd-4ce8-92c7-f86a9c24daab
    if ($LASTEXITCODE -ne 0) { throw "jpackage installer failed with exit code $LASTEXITCODE" }
    if (-not (Get-ChildItem $installerDir -Filter '*.msi' -File)) { throw 'MSI was not created' }
}
