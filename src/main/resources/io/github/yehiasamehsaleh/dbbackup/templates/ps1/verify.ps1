$file = (Resolve-Path -LiteralPath $BackupFile).ProviderPath
Assert-Checksum $file
Assert-Complete $file
Write-Output "Backup is complete and unchanged: $file"
