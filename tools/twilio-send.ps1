param(
    [Parameter(Mandatory = $true)]
    [string]$AuthToken,

    [Parameter(Mandatory = $true)]
    [string]$From,

    [Parameter(Mandatory = $true)]
    [string]$To,

    [Parameter(Mandatory = $true)]
    [string]$Body
)

$accountSid = "ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
$url = "https://api.twilio.com/2010-04-01/Accounts/$accountSid/Messages.json"

curl.exe $url -X POST `
  -u "$accountSid`:$AuthToken" `
  --data-urlencode "To=$To" `
  --data-urlencode "From=$From" `
  --data-urlencode "Body=$Body"
