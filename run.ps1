# Windows equivalent of `make run`. Usage:  powershell -ExecutionPolicy Bypass -File .\run.ps1
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (Test-Path build) { Remove-Item -Recurse -Force build }
if (Test-Path out) { Remove-Item -Recurse -Force out }
New-Item -ItemType Directory build\classes, build\test-classes | Out-Null

$src = Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName }
javac --release 21 -Xlint:all -d build\classes $src
if ($LASTEXITCODE -ne 0) { exit 1 }
jar --create --file build\yubi-pricing.jar --main-class com.yubi.pricing.Main -C build\classes .

$tst = Get-ChildItem -Recurse tests -Filter *.java | ForEach-Object { $_.FullName }
javac --release 21 -Xlint:all -cp build\classes -d build\test-classes $tst
if ($LASTEXITCODE -ne 0) { exit 1 }

java -cp "build\classes;build\test-classes" com.yubi.testkit.TestRunner build\test-classes
if ($LASTEXITCODE -ne 0) { exit 1 }

java -jar build\yubi-pricing.jar demo data\sample_bonds.csv 20000
