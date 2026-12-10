param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile,
    [switch]$Force
)

if (-not $Force) {
    $confirmation = Read-Host "This replaces data in the shortener database. Type RESTORE to continue"
    if ($confirmation -cne "RESTORE") {
        throw "Restore cancelled."
    }
}

$resolvedBackup = (Resolve-Path -LiteralPath $BackupFile).Path
$containerPath = "/tmp/linkpulse-restore-$([guid]::NewGuid().ToString('N')).dump"

docker compose cp $resolvedBackup "postgres:$containerPath"
if ($LASTEXITCODE -ne 0) {
    throw "Could not copy the backup into the PostgreSQL container."
}

try {
    docker compose exec -T postgres pg_restore --clean --if-exists --no-owner -U shortener -d shortener $containerPath
    if ($LASTEXITCODE -ne 0) {
        throw "PostgreSQL restore failed."
    }
    Write-Output "Restore completed from $resolvedBackup"
}
finally {
    docker compose exec -T postgres rm -f $containerPath | Out-Null
}
