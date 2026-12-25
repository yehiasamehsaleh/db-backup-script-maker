[ $# -eq 1 ] || fail "Usage: bash $0 BACKUP_FILE"
check_checksum "$1"
check_complete "$1"
printf 'Backup is complete and unchanged: %s\n' "$1"
