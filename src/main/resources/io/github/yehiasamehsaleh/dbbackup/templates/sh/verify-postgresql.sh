# Converting the whole backup to SQL reads every byte, which also finds a file that was cut short.
check_complete() {
  local tool
  tool=$(find_tool pg_restore)
  "$tool" --file=- "$1" > /dev/null || fail "The backup is damaged or incomplete: $1"
}
