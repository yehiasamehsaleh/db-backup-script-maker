set -euo pipefail
umask 077 # backups are readable only by the user who made them

fail() {
  printf 'Error: %s\n' "$1" >&2
  exit 1
}

find_tool() {
  if [ -n "$ToolFolder" ]; then
    [ -x "$ToolFolder/$1" ] || fail "Cannot find $ToolFolder/$1"
    printf '%s' "$ToolFolder/$1"
  else
    command -v "$1" || fail "Cannot find $1 on PATH. Set the tool folder and make the script again."
  fi
}

sha256_of() {
  if command -v sha256sum >/dev/null; then sha256sum < "$1"; else shasum -a 256 < "$1"; fi | cut -d ' ' -f 1
}

require_credentials() {
  [ -f "$CredentialsFile" ] || fail "Cannot find the credentials file $CredentialsFile"
}
