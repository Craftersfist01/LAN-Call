$ErrorActionPreference = 'Stop'
$root = (Resolve-Path $PSScriptRoot).Path
$lib = Join-Path $root 'lib'
$version = '25.0.1'
$base = 'https://repo1.maven.org/maven2/org/openjfx'
New-Item -ItemType Directory -Path $lib -Force | Out-Null

foreach ($artifact in @('javafx-base','javafx-graphics','javafx-controls','javafx-web','javafx-media')) {
    $target = Join-Path $lib "$artifact-$version-win.jar"
    if (-not (Test-Path $target)) {
        Invoke-WebRequest -Uri "$base/$artifact/$version/$artifact-$version-win.jar" -OutFile $target
    }
}

$classes = Join-Path $root 'build\classes'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$javaFiles = Get-ChildItem (Join-Path $root 'src\main\java') -Recurse -Filter '*.java' | ForEach-Object FullName
javac --module-path $lib --add-modules javafx.controls,javafx.web,jdk.jsobject,java.prefs -d $classes $javaFiles
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Copy-Item (Join-Path $root 'src\main\resources\lan_call_minimal_desktop_ui.html') $classes -Force
Copy-Item (Join-Path $root 'src\main\resources\style.css') $classes -Force
$jar = Join-Path $root 'build\LAN-Call.jar'
jar --create --file $jar --main-class lancall.LanCallApp -C $classes .

$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Path $dist -Force | Out-Null
$modulePath = (Resolve-Path $jar).Path + ';' + (Resolve-Path $lib).Path
jpackage --type app-image --name LAN-Call --dest $dist --module-path $modulePath --add-modules javafx.controls,javafx.web,javafx.media,java.desktop,jdk.jsobject,java.prefs --module lancall/lancall.LanCallApp --app-version 1.0 --vendor LAN-Call
Write-Host "Created $dist\LAN-Call\LAN-Call.exe"
