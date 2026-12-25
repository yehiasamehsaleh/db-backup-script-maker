# Roles belong to the whole server, so pg_dump leaves them out. They are saved without passwords.
$ExtraExtensions = @('roles.sql')

function Write-Dump([string]$Base) {
    Invoke-Tool 'pg_dump' ((Get-ServerArguments) + @('--format=custom', "--file=$Base.$Extension.partial", "--dbname=$Database"))
    Invoke-Tool 'pg_dumpall' ((Get-ServerArguments) + @('--roles-only', '--no-role-passwords', "--file=$Base.roles.sql.partial"))
}
