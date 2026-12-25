# mysqldump writes "-- Dump completed" as its last line only when it finished.
check_complete() {
  local tail
  tail=$(gzip -dc < "$1" | tail -n 1) || fail "The backup is damaged: $1"
  case "$tail" in '-- Dump completed'*) ;; *) fail "The backup is incomplete: $1" ;; esac
}
