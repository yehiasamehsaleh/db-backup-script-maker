check_checksum() {
  local folder name list line expected listed actual seen=no
  case "$1" in */*) folder=${1%/*} ;; *) folder=. ;; esac
  name=${1##*/}
  [ -f "$1" ] || fail "Cannot find $1"
  case "$name" in *".$Extension") ;; *) fail "Expected a file that ends in .$Extension" ;; esac
  list="$folder/${name%".$Extension"}.sha256"
  [ -f "$list" ] || fail "Cannot find the checksum file $list"
  while IFS= read -r line; do
    [[ $line =~ ^([0-9a-f]{64})\ \ ([^/]+)$ ]] || fail "The checksum file is damaged: $list"
    expected=${BASH_REMATCH[1]}
    listed=${BASH_REMATCH[2]}
    [ -f "$folder/$listed" ] || fail "Cannot find $folder/$listed"
    actual=$(sha256_of "$folder/$listed")
    [ "$actual" = "$expected" ] || fail "The file has changed since the backup: $listed"
    if [ "$listed" = "$name" ]; then seen=yes; fi
  done < "$list"
  [ "$seen" = yes ] || fail "The checksum file does not list $name"
}
