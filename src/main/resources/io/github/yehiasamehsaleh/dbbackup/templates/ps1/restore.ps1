if ($NewDatabase -cnotmatch '^[A-Za-z0-9_][A-Za-z0-9_-]{0,62}\z') { throw 'The new database name may contain letters, digits, _ and -.' }
Assert-CredentialsFile
$file = (Resolve-Path -LiteralPath $BackupFile).ProviderPath
Assert-Checksum $file
Assert-Complete $file
try { Restore-Dump $file $NewDatabase }
catch {
    Write-Warning "The restore did not finish. If the database $NewDatabase was created by this run, it is incomplete."
    throw
}
Write-Output "Restored into the new database $NewDatabase"
