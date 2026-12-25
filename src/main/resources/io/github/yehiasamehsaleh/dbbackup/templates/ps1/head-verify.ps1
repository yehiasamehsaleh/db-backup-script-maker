# Checks that a backup file is complete and unchanged. It does not contact the server.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$BackupFile
)

