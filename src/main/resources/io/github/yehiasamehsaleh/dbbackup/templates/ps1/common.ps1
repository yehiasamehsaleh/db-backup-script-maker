$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2.0

function Get-Tool([string]$Name) {
    if ($ToolFolder) {
        $path = [IO.Path]::Combine($ToolFolder, "$Name.exe")
        if (-not [IO.File]::Exists($path)) { throw "Cannot find $path" }
        return $path
    }
    $found = Get-Command "$Name.exe" -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $found) { throw "Cannot find $Name.exe on PATH. Set the tool folder and make the script again." }
    return $found.Path
}

function Invoke-Tool([string]$Name, [string[]]$Arguments) {
    $path = Get-Tool $Name
    & $path @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Name failed with exit code $LASTEXITCODE." }
}

function Get-Sha256([string]$Path) {
    $stream = [IO.File]::OpenRead($Path)
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '').ToLowerInvariant() }
    finally { $sha.Dispose(); $stream.Dispose() }
}

function Assert-CredentialsFile {
    if (-not [IO.File]::Exists($CredentialsFile)) { throw "Cannot find the credentials file $CredentialsFile" }
}
