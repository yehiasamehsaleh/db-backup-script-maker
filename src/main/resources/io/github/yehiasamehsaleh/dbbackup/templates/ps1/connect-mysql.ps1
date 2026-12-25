function Get-ServerArguments {
    $list = @("--defaults-extra-file=$CredentialsFile", '--protocol=TCP', "--host=$DbHost", "--port=$DbPort", "--user=$DbUser")
    if ($CaFile) { $list += '--ssl-mode=VERIFY_IDENTITY', "--ssl-ca=$CaFile" }
    return $list
}
