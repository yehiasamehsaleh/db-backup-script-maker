[ $# -eq 2 ] || fail "Usage: bash $0 BACKUP_FILE NEW_DATABASE"
[[ $2 =~ ^[A-Za-z0-9_][A-Za-z0-9_-]{0,62}$ ]] || fail 'The new database name may contain letters, digits, _ and -.'
require_credentials
check_checksum "$1"
check_complete "$1"
NewDatabase=$2
set -E # lets the message below appear for failures inside functions
trap 'printf "The restore did not finish. If the database %s was created by this run, it is incomplete.\n" "$NewDatabase" >&2' ERR
# Do not add "||" or "if" to this call: Bash would then ignore a failure inside it and carry on.
restore_dump "$1" "$NewDatabase"
printf 'Restored into the new database %s\n' "$NewDatabase"
