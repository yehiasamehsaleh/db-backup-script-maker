function Restore-Dump([string]$File, [string]$Name) {
    Invoke-Tool 'createdb' ((Get-ServerArguments) + @('--template=template0', '--encoding=UTF8', $Name))
    Invoke-Tool 'pg_restore' ((Get-ServerArguments) + @('--exit-on-error', '--single-transaction', "--dbname=$Name", $File))
}
