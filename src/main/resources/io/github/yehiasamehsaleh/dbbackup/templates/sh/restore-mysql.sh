restore_dump() {
  local tool
  tool=$(find_tool mysql)
  "$tool" "${ServerArguments[@]}" "--execute=CREATE DATABASE \`$2\`"
  gzip -dc < "$1" | "$tool" "${ServerArguments[@]}" --binary-mode --default-character-set=utf8mb4 "$2"
}
