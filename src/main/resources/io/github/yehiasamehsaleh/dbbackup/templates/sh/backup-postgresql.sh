# Roles belong to the whole server, so pg_dump leaves them out. They are saved without passwords.
ExtraExtensions='roles.sql'

write_dump() {
  local tool
  tool=$(find_tool pg_dump)
  "$tool" "${ServerArguments[@]}" --format=custom "--file=$1.$Extension.partial" "--dbname=$Database"
  tool=$(find_tool pg_dumpall)
  "$tool" "${ServerArguments[@]}" --roles-only --no-role-passwords "--file=$1.roles.sql.partial"
}
