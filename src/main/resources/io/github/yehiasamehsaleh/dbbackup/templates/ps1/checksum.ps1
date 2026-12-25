function Assert-Checksum([string]$File) {
    $folder = [IO.Path]::GetDirectoryName($File)
    $name = [IO.Path]::GetFileName($File)
    if (-not $name.EndsWith(".$Extension")) { throw "Expected a file that ends in .$Extension" }
    $list = [IO.Path]::Combine($folder, $name.Substring(0, $name.Length - $Extension.Length) + 'sha256')
    if (-not [IO.File]::Exists($list)) { throw "Cannot find the checksum file $list" }
    $seen = $false
    foreach ($line in [IO.File]::ReadAllLines($list)) {
        if ($line -cnotmatch '^([0-9a-f]{64})  ([^\\/:]+)\z') { throw "The checksum file is damaged: $list" }
        $expected = $Matches[1]
        $listed = $Matches[2]
        if ((Get-Sha256 ([IO.Path]::Combine($folder, $listed))) -cne $expected) { throw "The file has changed since the backup: $listed" }
        if ($listed -ceq $name) { $seen = $true }
    }
    if (-not $seen) { throw "The checksum file does not list $name" }
}
