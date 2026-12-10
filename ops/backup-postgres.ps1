param(
    [string]$BackupDirectory = (Join-Path $PSScriptRoot "..\backups")
)

$resolvedDirectory = [System.IO.Path]::GetFullPath($BackupDirectory)
New-Item -ItemType Directory -Path $resolvedDirectory -Force | Out-Null
$backupName = "linkpulse-$((Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ')).dump"
$containerPath = "/tmp/$backupName"
$outputPath = Join-Path $resolvedDirectory $backupName

docker compose exec -T postgres pg_dump -Fc -U shortener -f $containerPath shortener
if ($LASTEXITCODE -ne 0) {
    throw "PostgreSQL backup failed."
}

try {
    docker compose cp "postgres:$containerPath" $outputPath
    if ($LASTEXITCODE -ne 0) {
        throw "Could not copy the database backup out of the PostgreSQL container."
    }
    Write-Output "Backup written to $outputPath"
}
finally {
    docker compose exec -T postgres rm -f $containerPath | Out-Null
}
