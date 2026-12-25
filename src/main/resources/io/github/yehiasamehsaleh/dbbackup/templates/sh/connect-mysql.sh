ServerArguments=("--defaults-extra-file=$CredentialsFile" --protocol=TCP "--host=$DbHost" "--port=$DbPort" "--user=$DbUser")
if [ -n "$CaFile" ]; then ServerArguments+=(--ssl-mode=VERIFY_IDENTITY "--ssl-ca=$CaFile"); fi
