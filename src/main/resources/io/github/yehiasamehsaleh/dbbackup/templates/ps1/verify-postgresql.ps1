# Converting the whole backup to SQL reads every byte, which also finds a file that was cut short.
function Assert-Complete([string]$File) {
    Invoke-Tool 'pg_restore' @('--file=NUL', $File)
}
