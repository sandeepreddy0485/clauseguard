param(
    [string]$JarPath = "C:\Users\yaram\Desktop\ClauseGuard\clauseguard\target\clauseguard-0.1.0-SNAPSHOT.jar",
    [string]$EvalDir = "C:\Users\yaram\Desktop\ClauseGuard\clauseguard\eval",
    [string]$OutJson = "C:\Users\yaram\Desktop\ClauseGuard\clauseguard\eval\results.json"
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($env:GEMINI_API_KEY)) {
    throw "GEMINI_API_KEY is not set in the current process environment."
}

$logFile = "C:\Users\yaram\.gemini\antigravity\brain\352344b7-6100-4b6f-8210-9381e0628e62\scratch\eval_app.log"
$errFile = "C:\Users\yaram\.gemini\antigravity\brain\352344b7-6100-4b6f-8210-9381e0628e62\scratch\eval_app.err.log"
if (Test-Path $logFile) { Remove-Item $logFile -Force }
if (Test-Path $errFile) { Remove-Item $errFile -Force }

$javaExe = (Get-Command java).Source
$proc = Start-Process -FilePath $javaExe -ArgumentList "-jar", $JarPath -RedirectStandardOutput $logFile -RedirectStandardError $errFile -PassThru -WindowStyle Hidden

$uploadedIds = @()
try {
    $ready = $false
    for ($i = 0; $i -lt 60; $i++) {
        if ($proc.HasExited) { throw "App exited early with code $($proc.ExitCode)." }
        try {
            Invoke-WebRequest -Uri "http://localhost:8080/documents" -Method Get -UseBasicParsing -TimeoutSec 2 | Out-Null
            $ready = $true
            break
        } catch {
            Start-Sleep -Seconds 1
        }
    }
    if (-not $ready) { throw "Server did not become ready in 60s." }
    Write-Host "Server ready on port 8080 (PID $($proc.Id))."

    $csvPath = Join-Path $EvalDir "sample-statement.csv"
    $agreementPath = Join-Path $EvalDir "sample-agreement.txt"
    $testSet = Get-Content (Join-Path $EvalDir "test_set.json") -Raw | ConvertFrom-Json

    $bankUpload = (& curl.exe -s -S -X POST "http://localhost:8080/documents/bank-statement" -F "file=@$csvPath;type=text/csv") | ConvertFrom-Json
    $bankId = $bankUpload.documentId
    $uploadedIds += $bankId
    Write-Host "Uploaded sample-statement.csv: $bankId (rowsStored=$($bankUpload.rowsStored))"

    $agreeUpload = (& curl.exe -s -S -X POST "http://localhost:8080/documents/rental-agreement" -F "file=@$agreementPath;type=text/plain") | ConvertFrom-Json
    $agreeId = $agreeUpload.documentId
    $uploadedIds += $agreeId
    Write-Host "Uploaded sample-agreement.txt: $agreeId (rowsStored=$($agreeUpload.rowsStored))"

    # Verify new GET /documents and GET /documents/{id} endpoints too
    $docsList = Invoke-RestMethod -Uri "http://localhost:8080/documents" -Method Get -UseBasicParsing
    Write-Host "GET /documents count=$($docsList.Count)"
    $bankDetail = Invoke-RestMethod -Uri "http://localhost:8080/documents/$bankId" -Method Get -UseBasicParsing
    Write-Host "GET /documents/{bankId} transactions=$($bankDetail.transactions.Count)"
    $agreeDetail = Invoke-RestMethod -Uri "http://localhost:8080/documents/$agreeId" -Method Get -UseBasicParsing
    Write-Host "GET /documents/{agreeId} clauses=$($agreeDetail.clauses.Count)"

    $results = @()
    foreach ($item in $testSet) {
        $docId = if ($item.documentType -eq "bank_statement") { $bankId } else { $agreeId }
        Write-Host "--- $($item.id) [$($item.documentType)]: $($item.question) ---"
        $payload = @{ question = $item.question } | ConvertTo-Json -Compress
        $sw = [System.Diagnostics.Stopwatch]::StartNew()
        $status = 0
        $parsed = $null
        $rawBody = ""
        try {
            $resp = Invoke-WebRequest -Uri "http://localhost:8080/documents/$docId/ask" `
                -Method Post -ContentType "application/json" -Body $payload -UseBasicParsing -TimeoutSec 60
            $status = [int]$resp.StatusCode
            $rawBody = $resp.Content
            $parsed = $rawBody | ConvertFrom-Json
        } catch {
            if ($_.Exception.Response) {
                $status = [int]$_.Exception.Response.StatusCode
                $sr = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
                $rawBody = $sr.ReadToEnd()
                $sr.Close()
            } else {
                $rawBody = $_.Exception.Message
            }
        }
        $sw.Stop()
        Write-Host "HTTP $status ($($sw.ElapsedMilliseconds) ms): $rawBody"
        $results += [PSCustomObject]@{
            id = $item.id
            documentType = $item.documentType
            category = $item.category
            question = $item.question
            expectedRoute = $item.expectedRoute
            expectedAnswer = $item.expectedAnswer
            httpStatus = $status
            elapsedMs = $sw.ElapsedMilliseconds
            actualRoute = if ($parsed) { $parsed.type } else { $null }
            actualAnswer = if ($parsed) { $parsed.answer } else { $rawBody }
            sql = if ($parsed) { $parsed.sql } else { $null }
            result = if ($parsed) { $parsed.result } else { @() }
            sources = if ($parsed) { $parsed.sources } else { @() }
        }
    }

    $results | ConvertTo-Json -Depth 6 | Set-Content -Path $OutJson -Encoding UTF8
    Write-Host "Saved eval results to $OutJson"
}
finally {
    foreach ($id in $uploadedIds) {
        if ($id) {
            Write-Host "Cleaning up temp document $id..."
            & docker exec clauseguard-postgres-1 psql -U clauseguard -d clauseguard -c "DELETE FROM documents WHERE id = '$id';" | Out-Null
        }
    }
    if ($proc -and -not $proc.HasExited) {
        Write-Host "Stopping app PID $($proc.Id)..."
        Stop-Process -Id $proc.Id -Force
    }
}
