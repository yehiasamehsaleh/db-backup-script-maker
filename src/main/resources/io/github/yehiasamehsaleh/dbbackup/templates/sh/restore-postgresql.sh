restore_dump() {
  local tool
  tool=$(find_tool createdb)
  "$tool" "${ServerArguments[@]}" --template=template0 --encoding=UTF8 "$2"
  tool=$(find_tool pg_restore)
  "$tool" "${ServerArguments[@]}" --exit-on-error --single-transaction "--dbname=$2" "$1"
}
