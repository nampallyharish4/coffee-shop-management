$ErrorActionPreference = 'Stop'

$requiredVariables = @(
    'MYSQL_SOURCE_URL',
    'MYSQL_SOURCE_USERNAME',
    'MYSQL_SOURCE_PASSWORD',
    'SPRING_DATASOURCE_URL',
    'SPRING_DATASOURCE_USERNAME',
    'SPRING_DATASOURCE_PASSWORD'
)

foreach ($name in $requiredVariables) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
        throw "Set $name in this PowerShell session before running the migration."
    }
}

$previousSeedSetting = $env:APP_DATA_SEED_ENABLED
$previousMigrationSetting = $env:APP_MIGRATION_MYSQL_TO_SUPABASE_ENABLED
$previousWebSetting = $env:SPRING_MAIN_WEB_APPLICATION_TYPE

try {
    $env:APP_DATA_SEED_ENABLED = 'false'
    $env:APP_MIGRATION_MYSQL_TO_SUPABASE_ENABLED = 'true'
    $env:SPRING_MAIN_WEB_APPLICATION_TYPE = 'none'

    Push-Location (Join-Path $PSScriptRoot '..\backend')
    try {
        & mvn spring-boot:run
        if ($LASTEXITCODE -ne 0) {
            throw "Migration process failed with exit code $LASTEXITCODE."
        }
    }
    finally {
        Pop-Location
    }
}
finally {
    $env:APP_DATA_SEED_ENABLED = $previousSeedSetting
    $env:APP_MIGRATION_MYSQL_TO_SUPABASE_ENABLED = $previousMigrationSetting
    $env:SPRING_MAIN_WEB_APPLICATION_TYPE = $previousWebSetting
}
