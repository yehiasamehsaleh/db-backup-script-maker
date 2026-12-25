Assert-CredentialsFile
[void][IO.Directory]::CreateDirectory($BackupFolder)
$invariant = [Globalization.CultureInfo]::InvariantCulture
$base = [IO.Path]::Combine($BackupFolder, $Database + '_' + [DateTime]::Now.ToString('yyyyMMdd_HHmmss', $invariant))
$final = "$base.$Extension"
if ([IO.File]::Exists($final)) { throw "The backup already exists: $final" }

# Everything is written under a .partial name. The final name appears last, so it always means "finished".
$extensions = @($ExtraExtensions) + $Extension
try {
    Write-Dump $base
    Assert-Complete "$final.partial"
    $lines = foreach ($item in $extensions) { (Get-Sha256 "$base.$item.partial") + '  ' + [IO.Path]::GetFileName("$base.$item") }
    [IO.File]::WriteAllText("$base.sha256", ($lines -join "`n") + "`n")
    foreach ($item in $extensions) { [IO.File]::Move("$base.$item.partial", "$base.$item") }
}
finally {
    foreach ($item in $extensions) { [IO.File]::Delete("$base.$item.partial") }
    if (-not [IO.File]::Exists($final)) {
        [IO.File]::Delete("$base.sha256")
        foreach ($item in $ExtraExtensions) { [IO.File]::Delete("$base.$item") }
    }
}
Write-Output "Backup finished: $final"

# Old backups are removed only after a new one succeeded, and only when the whole name matches.
if ([int]$KeepDays -gt 0) {
    $cutoff = [DateTime]::Now.AddDays(-[int]$KeepDays).ToString('yyyyMMdd', $invariant)
    $pattern = '^' + [regex]::Escape($Database) + '_([0-9]{8})_[0-9]{6}\.((sql\.gz|dump|roles\.sql|sha256)(\.partial)?|sql\.partial)\z'
    foreach ($path in [IO.Directory]::GetFiles($BackupFolder)) {
        if ([IO.Path]::GetFileName($path) -cmatch $pattern -and [string]::CompareOrdinal($Matches[1], $cutoff) -lt 0) {
            [IO.File]::Delete($path)
            Write-Output "Deleted old backup file: $path"
        }
    }
}
