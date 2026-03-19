param(
  [string]$ApiKeySid = "SKXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX",

  [string]$ApiKeySecret = "YOUR_TWILIO_API_KEY_SECRET",

    [string]$To = "+14155238886",

    [string]$Body = "SafePocket WhatsApp alert test",

    [bool]$UseTemplate = $true,

    [string]$ContentSid = "HXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
)

  $accountSid = "ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
$url = "https://api.twilio.com/2010-04-01/Accounts/$accountSid/Messages.json"
$from = "whatsapp:+14155238886"
$toAddress = if ($To.StartsWith("whatsapp:")) { $To } else { "whatsapp:$To" }

if ($UseTemplate) {
  $now = Get-Date
  $vars = '{"1":"' + $now.ToString('dd MMMM yyyy') + '","2":"' + $now.ToString('h:mmtt').ToLower() + '"}'
  $pair = "$ApiKeySid`:$ApiKeySecret"
  $bytes = [System.Text.Encoding]::ASCII.GetBytes($pair)
  $basic = [System.Convert]::ToBase64String($bytes)
  $headers = @{ Authorization = "Basic $basic" }
  $payload = @{
    From = $from
    To = $toAddress
    ContentSid = $ContentSid
    ContentVariables = $vars
  }

  Invoke-RestMethod -Method Post -Uri $url -Headers $headers -Body $payload | ConvertTo-Json -Depth 10
}
else {
  curl.exe $url -X POST `
    -u "$ApiKeySid`:$ApiKeySecret" `
    --data-urlencode "From=$from" `
    --data-urlencode "To=$toAddress" `
    --data-urlencode "Body=$Body"
}
