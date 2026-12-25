# Restores a backup into a NEW database. It never changes an existing one.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$BackupFile,
    [Parameter(Mandatory = $true)][string]$NewDatabase
)

