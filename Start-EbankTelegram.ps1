#requires -Version 7.4
# Start the local demo pair after packaging both modules. No credentials on the command line.
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { (Get-Command java.exe).Source }
$creditDir = Join-Path $PSScriptRoot 'credit-service'
$botDir = Join-Path $PSScriptRoot 'telegram-bot'
$creditJar = Get-Item (Join-Path $creditDir 'target/credit-service-0.0.1-SNAPSHOT.jar')
$botJar = Get-Item (Join-Path $botDir 'target/telegram-bot-0.0.1-SNAPSHOT.jar')
if (Get-NetTCPConnection -State Listen -LocalPort 8059 -ErrorAction SilentlyContinue) {
    throw 'Port 8059 is busy. Stop the existing credit service and bot before starting this pair.'
}

$file = Join-Path $env:LOCALAPPDATA 'ebank-telegram-token.txt'
$encrypted = Get-Content -LiteralPath $file | ConvertTo-SecureString
$token = [System.Net.NetworkCredential]::new('', $encrypted).Password.Trim()
if ($token -notmatch '^[0-9]+:[A-Za-z0-9_-]+$') { throw 'Unexpected Telegram token format.' }
try {
    $request = @{ Method = 'Post'; MaximumRedirection = 0; TimeoutSec = 12 }
    $bot = Invoke-RestMethod @request -Uri "https://api.telegram.org/bot$token/getMe"
    $hook = Invoke-RestMethod @request -Uri "https://api.telegram.org/bot$token/getWebhookInfo"
} catch {
    throw 'Telegram verification failed. Check your token and network connection.'
}
if (!$bot.ok -or !$bot.result.is_bot -or !$hook.ok -or $hook.result.url) {
    throw 'The Telegram bot is unavailable for polling. Check the bot and its webhook settings.'
}
$username = $bot.result.username
$secret = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$service = $null
$worker = $null
try {
    $service = Start-Process -FilePath $java -WindowStyle Hidden -PassThru `
        -WorkingDirectory $creditDir -ArgumentList '-jar', "target/$($creditJar.Name)" `
        -RedirectStandardOutput "$creditDir/target/credit.log" -RedirectStandardError "$creditDir/target/credit-error.log" `
        -Environment @{ TELEGRAM_BOT_USERNAME = $username; TELEGRAM_MCP_SECRET = $secret; TELEGRAM_BOT_TOKEN = $null }
    Write-Host "Starting credit service for @$username (PID $($service.Id))..."
    $deadline = (Get-Date).AddSeconds(90)
    do {
        if ($service.HasExited -or (Get-Date) -gt $deadline) { throw 'Credit startup failed. See credit-service/target/credit.log.' }
        Start-Sleep -Seconds 1
        try {
            $status = Invoke-WebRequest -Uri 'http://localhost:8059/credits/mine' -TimeoutSec 3 -SkipHttpErrorCheck
        } catch { $status = $null }
    } until ($status.StatusCode -eq 401)

    $worker = Start-Process -FilePath $java -WindowStyle Hidden -PassThru `
        -WorkingDirectory $botDir -ArgumentList '-jar', "target/$($botJar.Name)" `
        -RedirectStandardOutput "$botDir/target/bot.log" -RedirectStandardError "$botDir/target/bot-error.log" `
        -Environment @{ TELEGRAM_BOT_TOKEN = $token; TELEGRAM_MCP_SECRET = $secret
                        TELEGRAM_API_BASE = 'https://api.telegram.org'; CREDIT_MCP_URL = 'http://localhost:8059' }
    $token = $secret = $null
    Write-Host "Started Telegram worker (PID $($worker.Id)). Check telegram-bot/target/bot.log for connectivity."
    Write-Host 'Keep this session open. Press Ctrl+C to stop the pair.'
    while (!$service.HasExited -and !$worker.HasExited) { Start-Sleep -Seconds 2 }
    throw 'A service exited. Check the module logs in target.'
} finally {
    $token = $secret = $null
    foreach ($process in $worker, $service) {
        if ($process -and !$process.HasExited) { Stop-Process -InputObject $process }
    }
}
