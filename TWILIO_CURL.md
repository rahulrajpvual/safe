# Twilio WhatsApp cURL (Hidden From App UI)

SafePocket now uses permanent Twilio WhatsApp config in code and does not expose Twilio credential fields in phone settings.

Template account details:

- Account name: `your_twilio_account`
- Account SID: `ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX`
- WhatsApp sender: `+14155238886` (Twilio sandbox default)

Endpoint configured:

```bash
curl 'https://api.twilio.com/2010-04-01/Accounts/ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX/Messages.json' -X POST \
-u ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX:[AuthToken]
```

PowerShell helper script:

```powershell
cd D:\SAFEPOCKET\SafePocket
.\tools\twilio-whatsapp-send.ps1 -To "+14155238886" -Body "SafePocket WhatsApp test"
```

Template mode is enabled by default in the script (recommended for Sandbox):

```powershell
cd D:\SAFEPOCKET\SafePocket
.\tools\twilio-whatsapp-send.ps1 -To "+919061360912"
```

Optional free-form body mode:

```powershell
cd D:\SAFEPOCKET\SafePocket
.\tools\twilio-whatsapp-send.ps1 -To "+919061360912" -UseTemplate:$false -Body "SafePocket live alert"
```

Code-level Twilio config location:

- app/src/main/java/com/safepocket/AlertPreferences.kt

Required API key permission:

- `twilio/messaging/messages/create`
