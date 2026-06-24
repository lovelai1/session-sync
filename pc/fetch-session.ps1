# ---------------------------------------------------------------
# fetch-session.ps1
# Polls the SessionSync HTTP endpoint every few seconds,
# prints when the session_id changes, and saves it to a local file.
#
# Usage:
#   .\fetch-session.ps1 -ServerUrl "http://1.2.3.4:8765" -OutputFile "session_id.json"
#
# You can also just run it directly after editing $ServerUrl below.
# ---------------------------------------------------------------

param(
    [string] $ServerUrl      = "http://YOUR_SERVER_IP:8765",   # <-- change this
    [string] $OutputFile     = "$PSScriptRoot\session_id.json",
    [int]    $IntervalSeconds = 5
)

if ($ServerUrl -like "*YOUR_SERVER_IP*") {
    Write-Host "ERROR: Edit the script and replace YOUR_SERVER_IP with your server's IP." -ForegroundColor Red
    exit 1
}

Write-Host "SessionSync PC client" -ForegroundColor Cyan
Write-Host "Server  : $ServerUrl/session"
Write-Host "Saving  : $OutputFile"
Write-Host "Interval: every ${IntervalSeconds}s"
Write-Host "Press Ctrl+C to stop.`n"

$lastSessionId = ""

while ($true) {
    try {
        # --- fetch ---
        $resp = Invoke-RestMethod -Uri "$ServerUrl/session" `
                                  -Method Get                 `
                                  -TimeoutSec 5               `
                                  -ErrorAction Stop

        $sessionId = $resp.session_id

        if (-not $sessionId) {
            # Server is up but MCXboxBroadcast hasn't written the file yet
            Write-Host "[$(Get-Date -f 'HH:mm:ss')] Waiting for session_id..." -ForegroundColor Yellow
        }
        elseif ($sessionId -ne $lastSessionId) {
            # ---- changed! ----
            $lastSessionId = $sessionId
            $ts = if ($resp.ts) { $resp.ts } else { (Get-Date -f 'o') }

            Write-Host "[$(Get-Date -f 'HH:mm:ss')] Session ID updated:" -ForegroundColor Green
            Write-Host "  $sessionId"

            # Save locally
            $resp | ConvertTo-Json | Set-Content -Path $OutputFile -Encoding UTF8
            Write-Host "  -> saved to $OutputFile"

            # Optional: copy to clipboard (uncomment if you want it)
            # Set-Clipboard -Value $sessionId
        }
    }
    catch {
        Write-Host "[$(Get-Date -f 'HH:mm:ss')] Could not reach server: $_" -ForegroundColor Red
    }

    Start-Sleep -Seconds $IntervalSeconds
}
