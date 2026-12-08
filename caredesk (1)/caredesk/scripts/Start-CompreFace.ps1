# Starts and checks the existing local CompreFace 1.2.0 Compose containers.
[CmdletBinding()]
param(
    [ValidateRange(15, 600)] [int] $TimeoutSeconds = 120,
    [ValidateRange(1, 65535)] [int] $HttpPort = 8000,
    [switch] $CheckOnly
)

$ErrorActionPreference = 'Stop'
$docker = (Get-Command docker.exe -ErrorAction Stop).Source
$curl = (Get-Command curl.exe -ErrorAction Stop).Source
$db = 'compreface-postgres-db'
$core = 'compreface-core'
$api = 'compreface-api'
$admin = 'compreface-admin'
$ui = 'compreface-ui'
$baseUrl = "http://127.0.0.1:$HttpPort"

function Invoke-DockerQuiet {
    param([Parameter(ValueFromRemainingArguments)] [string[]] $DockerArgs)
    & $docker @DockerArgs 2>$null | Out-Null
    return ($LASTEXITCODE -eq 0)
}

function Wait-Ready([string] $Label, [scriptblock] $Probe) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        if (& $Probe) {
            Write-Host "Ready: $Label"
            return
        }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    throw "Timed out waiting for $Label. Check Docker Desktop and inspect the affected container logs privately."
}

function Start-Existing([string] $Name) {
    $state = & $docker inspect --type container --format '{{.State.Status}}' $Name 2>$null
    if ($LASTEXITCODE -ne 0) { throw "Existing container '$Name' not found. Check the Docker context and Compose project." }
    if ($state -eq 'running') { return $false }
    if ($CheckOnly) { throw "Container '$Name' is $state. Run without -CheckOnly to start it." }
    if ($state -notin @('created', 'exited')) { throw "Container '$Name' is $state. Resolve that state before starting it." }
    if (!(Invoke-DockerQuiet start $Name)) { throw "Could not start '$Name'." }
    Write-Host "Started existing container $Name"
    return $true
}

function Get-HostStatus([string] $Path) {
    $code = & $curl -s -o NUL -w '%{http_code}' --max-time 3 "$baseUrl$Path" 2>$null
    if ($LASTEXITCODE -ne 0) { return '000' }
    return $code
}

function Get-InternalStatus([string] $Url) {
    $code = & $docker exec $core curl -s -o /dev/null -w '%{http_code}' --max-time 3 $Url 2>$null
    if ($LASTEXITCODE -ne 0) { return '000' }
    return $code
}

function Test-ProxyRoutes {
    return ((Get-HostStatus '/') -eq '200' -and
            (Get-HostStatus '/core/healthcheck') -eq '200' -and
            (Get-HostStatus '/admin/') -eq '401' -and
            (Get-HostStatus '/api/v1/recognition/subjects') -eq '400')
}

try {
    if (!(Invoke-DockerQuiet info)) {
        if ($CheckOnly) { throw 'Docker Engine is unreachable.' }
        $desktop = Join-Path $env:ProgramFiles 'Docker/Docker/Docker Desktop.exe'
        if (!(Test-Path -LiteralPath $desktop)) { throw 'Docker Desktop executable was not found. Start Docker Desktop and rerun.' }
        if (!(Get-Process -Name 'Docker Desktop' -ErrorAction SilentlyContinue)) {
            Start-Process -FilePath $desktop -WindowStyle Hidden
        }
    }
    Wait-Ready 'Docker Engine' { Invoke-DockerQuiet info }

    # Preflight all names before starting any of them.
    foreach ($name in @($db, $core, $api, $admin, $ui)) {
        if (!(Invoke-DockerQuiet inspect --type container $name)) {
            throw "Existing container '$name' not found. Verify the selected Docker context and Compose project."
        }
    }

    $dbStarted = Start-Existing $db
    Wait-Ready 'CompreFace PostgreSQL accepting connections' { Invoke-DockerQuiet exec $db pg_isready -h 127.0.0.1 -p 5432 -q }
    $coreStarted = Start-Existing $core
    Wait-Ready 'CompreFace core healthcheck' { (Get-InternalStatus 'http://127.0.0.1:3000/healthcheck') -eq '200' }
    $apiStarted = Start-Existing $api
    Wait-Ready 'recognition API responding (unauthenticated probe)' {
        (Get-InternalStatus 'http://compreface-api:8080/api/v1/recognition/subjects') -eq '400'
    }
    $adminStarted = Start-Existing $admin
    Wait-Ready 'admin application responding (unauthenticated probe)' {
        (Get-InternalStatus 'http://compreface-admin:8080/admin/') -eq '401'
    }
    $adminHealth = Get-InternalStatus 'http://compreface-admin:8080/actuator/health'
    if ($adminHealth -ne '200') {
        Write-Warning "Admin actuator returned HTTP $adminHealth. Route availability does not establish full admin health; confirm sign-in before the demo."
    }

    $uiStarted = Start-Existing $ui
    if (!$CheckOnly -and !$uiStarted -and ($dbStarted -or $coreStarted -or $apiStarted -or $adminStarted -or !(Test-ProxyRoutes))) {
        Write-Host 'Refreshing nginx upstream addresses by restarting only compreface-ui.'
        if (!(Invoke-DockerQuiet restart --time 15 $ui)) { throw "Could not restart '$ui'." }
    }
    Wait-Ready 'Dashboard, admin, recognition API, and core proxy routes' { Test-ProxyRoutes }
    Write-Host "CompreFace routes ready at $baseUrl/ (recognition credentials and camera are checked separately)."
} catch {
    [Console]::Error.WriteLine("CompreFace startup check failed: $($_.Exception.Message)")
    exit 1
}
