$env:PGPASSFILE = $CredentialsFile
if ($CaFile) {
    $env:PGSSLMODE = 'verify-full'
    $env:PGSSLROOTCERT = $CaFile
}

function Get-ServerArguments {
    return @("--host=$DbHost", "--port=$DbPort", "--username=$DbUser", '--no-password')
}
