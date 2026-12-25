$ExtraExtensions = @()

function Write-Dump([string]$Base) {
    $plain = "$Base.sql.partial"
    try {
        Invoke-Tool 'mysqldump' ((Get-ServerArguments) + @(
            '--single-transaction', '--quick', '--routines', '--events', '--triggers', '--hex-blob',
            '--no-tablespaces', '--set-gtid-purged=OFF', '--default-character-set=utf8mb4',
            "--result-file=$plain", $Database))
        $source = [IO.File]::OpenRead($plain)
        $target = New-Object IO.Compression.GZipStream([IO.File]::Create("$Base.$Extension.partial"), [IO.Compression.CompressionMode]::Compress)
        try { $source.CopyTo($target) } finally { $target.Dispose(); $source.Dispose() }
    }
    finally { [IO.File]::Delete($plain) }
}
