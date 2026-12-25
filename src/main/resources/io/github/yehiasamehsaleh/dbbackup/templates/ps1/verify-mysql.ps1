# mysqldump writes "-- Dump completed" as its last line only when it finished.
function Assert-Complete([string]$File) {
    $stream = New-Object IO.Compression.GZipStream([IO.File]::OpenRead($File), [IO.Compression.CompressionMode]::Decompress)
    $buffer = New-Object byte[] 1048576
    $tail = ''
    try {
        while (($count = $stream.Read($buffer, 0, $buffer.Length)) -gt 0) {
            $take = [Math]::Min($count, 200)
            $tail += [Text.Encoding]::ASCII.GetString($buffer, $count - $take, $take)
            if ($tail.Length -gt 200) { $tail = $tail.Substring($tail.Length - 200) }
        }
    }
    finally { $stream.Dispose() }
    if ($tail -cnotmatch '\n-- Dump completed[^\n]*\s*\z') { throw "The backup is incomplete: $File" }
}
