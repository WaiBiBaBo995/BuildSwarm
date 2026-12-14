param([string[]]$Tasks = @('build'))
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localJdk = Get-ChildItem -LiteralPath (Join-Path $projectRoot '.tools') -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Select-Object -First 1
if ($localJdk) {
    $env:JAVA_HOME = $localJdk.FullName
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
}
Push-Location -LiteralPath $projectRoot
try { & (Join-Path $projectRoot 'gradlew.bat') @Tasks '--console=plain'; if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" } }
finally { Pop-Location }
