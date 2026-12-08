# Load plain KEY=VALUE settings into this PowerShell session's process environment.
[CmdletBinding()]
param(
    [string] $Path = (Join-Path $PSScriptRoot '../.env')
)

$required = @('CAREDESK_DB_USERNAME', 'CAREDESK_DB_PASSWORD', 'CAREDESK_JWT_SECRET')
$allowed = $required + 'COMPREFACE_API_KEY'
$values = @{}
$lineNumber = 0

if (!(Test-Path -LiteralPath $Path -PathType Leaf)) {
    throw 'Create the backend .env from .env.example before loading settings.'
}

foreach ($line in (Get-Content -LiteralPath $Path -Encoding UTF8 -ErrorAction Stop)) {
    $lineNumber++
    if ($line -match '^\s*(#|$)') {
        continue
    }
    if ($line -cmatch '^\s*([A-Z_][A-Z0-9_]*)\s*=(.*)$' -and $Matches[1] -cin $allowed) {
        $name = $Matches[1]
        if ($values.ContainsKey($name)) {
            throw "Duplicate .env setting at line $lineNumber."
        }
        $values[$name] = $Matches[2]
    } else {
        throw "Invalid or unsupported .env setting at line $lineNumber."
    }
}

foreach ($name in $allowed) {
    $current = [Environment]::GetEnvironmentVariable($name, 'Process')
    if (![string]::IsNullOrWhiteSpace($current)) {
        $values[$name] = $current
    }
}

foreach ($name in $required) {
    if ([string]::IsNullOrWhiteSpace($values[$name]) -or $values[$name] -eq 'replace-me') {
        throw "Set $name to a local value before launching CareDesk."
    }
}

foreach ($name in $allowed) {
    if ($values.ContainsKey($name)) {
        [Environment]::SetEnvironmentVariable($name, $values[$name], 'Process')
    }
}
