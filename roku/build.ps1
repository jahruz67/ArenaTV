#Requires -Version 7.0
[CmdletBinding()]
param(
    [string]$OutputPath = (Join-Path $PSScriptRoot '../build/roku/ppvst-roku.zip'),
    [string]$BridgeUrl
)
$ErrorActionPreference = 'Stop'
# One packager for every OS keeps shared settings, fonts, and generated UI assets consistent.
$python = Get-Command python3 -ErrorAction SilentlyContinue
if (-not $python) { $python = Get-Command python -ErrorAction SilentlyContinue }
if (-not $python) { throw 'Python 3 is required. Install Python 3, then run this command again.' }
$arguments = @((Join-Path $PSScriptRoot 'build.py'), '--output', $OutputPath)
if ($PSBoundParameters.ContainsKey('BridgeUrl')) { $arguments += @('--bridge-url', $BridgeUrl) }
& $python.Source @arguments
if ($LASTEXITCODE -ne 0) { throw "Roku packaging failed (exit $LASTEXITCODE)." }
