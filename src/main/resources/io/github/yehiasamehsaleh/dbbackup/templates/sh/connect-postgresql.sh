export PGPASSFILE="$CredentialsFile"
if [ -n "$CaFile" ]; then
  export PGSSLMODE=verify-full
  export PGSSLROOTCERT="$CaFile"
fi
ServerArguments=("--host=$DbHost" "--port=$DbPort" "--username=$DbUser" --no-password)
