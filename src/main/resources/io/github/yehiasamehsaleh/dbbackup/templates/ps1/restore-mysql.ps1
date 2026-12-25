function Restore-Dump([string]$File, [string]$Name) {
    Invoke-Tool 'mysql' ((Get-ServerArguments) + @("--execute=CREATE DATABASE ``$Name``"))

    # PowerShell can damage bytes sent through its own pipeline, so they are copied directly.
    $start = New-Object Diagnostics.ProcessStartInfo
    $start.FileName = Get-Tool 'mysql'
    $start.Arguments = (((Get-ServerArguments) + @('--binary-mode', '--default-character-set=utf8mb4', $Name)) | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $start.UseShellExecute = $false
    $start.RedirectStandardInput = $true
    $source = New-Object IO.Compression.GZipStream([IO.File]::OpenRead($File), [IO.Compression.CompressionMode]::Decompress)
    $process = [Diagnostics.Process]::Start($start)
    $copyError = $null
    try {
        $source.CopyTo($process.StandardInput.BaseStream)
        $process.StandardInput.Close()
    }
    catch { $copyError = $_ }
    finally { $source.Dispose() }
    if ($copyError) { try { $process.StandardInput.Close() } catch { Write-Verbose 'mysql had already closed its input.' } }
    $process.WaitForExit()
    if ($process.ExitCode -ne 0) { throw "mysql failed with exit code $($process.ExitCode)." }
    if ($copyError) { throw $copyError }
}
