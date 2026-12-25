ExtraExtensions=''

write_dump() {
  local tool
  tool=$(find_tool mysqldump)
  "$tool" "${ServerArguments[@]}" --single-transaction --quick --routines --events --triggers --hex-blob \
    --no-tablespaces --set-gtid-purged=OFF --default-character-set=utf8mb4 "$Database" | gzip > "$1.$Extension.partial"
}
