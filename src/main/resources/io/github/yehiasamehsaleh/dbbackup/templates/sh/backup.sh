require_credentials
mkdir -p "$BackupFolder"
base="$BackupFolder/${Database}_$(date +%Y%m%d_%H%M%S)"
final="$base.$Extension"
[ ! -e "$final" ] || fail "The backup already exists: $final"

# Everything is written under a .partial name. The final name appears last, so it always means "finished".
clean_up() {
  local item
  for item in $ExtraExtensions "$Extension"; do rm -f "$base.$item.partial"; done
  if [ ! -e "$final" ]; then
    rm -f "$base.sha256"
    for item in $ExtraExtensions; do rm -f "$base.$item"; done
  fi
}
trap clean_up EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

write_dump "$base"
check_complete "$final.partial"
for item in $ExtraExtensions "$Extension"; do
  hash=$(sha256_of "$base.$item.partial")
  printf '%s  %s\n' "$hash" "${base##*/}.$item"
done > "$base.sha256"
for item in $ExtraExtensions "$Extension"; do mv "$base.$item.partial" "$base.$item"; done
printf 'Backup finished: %s\n' "$final"

# Old backups are removed only after a new one succeeded, and only when the whole name matches.
if [ "$KeepDays" -gt 0 ]; then
  cutoff=$(date -d "$KeepDays days ago" +%Y%m%d 2>/dev/null || date -v-"$KeepDays"d +%Y%m%d)
  pattern="^${Database}_([0-9]{8})_[0-9]{6}\.((sql\.gz|dump|roles\.sql|sha256)(\.partial)?|sql\.partial)\$"
  for path in "$BackupFolder/${Database}_"*; do
    if [ -f "$path" ] && [[ ${path##*/} =~ $pattern ]] && [ "${BASH_REMATCH[1]}" -lt "$cutoff" ]; then
      rm -f "$path"
      printf 'Deleted old backup file: %s\n' "$path"
    fi
  done
fi
