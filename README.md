# JM SMS Gateway

Independent Android SIM gateway for PHPNuxBill. It is separate from the SIM-Bridge / Softmax project.

## Android app
- Dashboard, Messages and Settings bottom navigation with icons.
- Messages menu separates Incoming and Outgoing SMS.
- Both message sections use 10-record pages with Previous / Next controls.
- SIM management is inside Settings; select the active subscription used for outgoing SMS.
- Dark and Light themes; saved preference, Dark default.
- PHPNuxBill API URL, device token and device ID configured in Settings.
- Incoming SMS saved locally and uploaded directly to the PHPNuxBill API.
- Recognized bKash Personal, bKash Merchant and Nagad messages are processed through PHPNuxBill Auto-Recharge functions inside the API; no HTTP webhook is called. Unknown messages are kept in history, and Rocket remains history-only until its SMS format is verified.
- Outgoing PHPNuxBill queue fetched and sent through the selected SIM.
- SMS multipart send callbacks update local and server-side status.
- Duplicate-safe local message storage.

## Direct PHPNuxBill API
- Base URL: https://160.236.59.73/api/sms-gateway/v1/
- Handshake: GET /handshake?device_id={device_id}
- Incoming: POST /incoming
- Outbox: GET /outbox?device_id={device_id}&limit=20
- Status: POST /outbox/{id}/status
- Incoming SMS are stored directly in tbl_sms_gateway_inbox. No Auto-Recharge webhook is called by the SMS gateway API.
- PHPNuxBill Admin → Settings → SMS displays the API URL.

## Heartbeat and retry
- The app performs an initial handshake and schedules the next heartbeat using the interval selected in PHPNuxBill Admin → Settings → App (1 minute to 24 hours). The server returns the interval at every handshake, and the app reschedules accordingly. The dashboard shows the last successful handshake time.
- Heartbeat requires a network connection; WorkManager and Android/MIUI battery policies may defer execution beyond exactly 10 minutes.
- Pending outbox items are leased and delivered on the next sync.
- Confirmed failed SMS are eligible for retry after a 10-minute cooldown, up to five total server attempts.
- A message already submitted to the SIM is not automatically resent merely because the app syncs again; this reduces duplicate SMS risk.
- Android SMS send callback is not a handset delivery receipt.

## Security
- HTTPS with pinned VPS certificate fingerprint in GatewaySyncWorker.kt.
- Device-specific Bearer token; server stores only its SHA-256 hash.
- Never share the device token. Changing the VPS TLS certificate requires updating the pin and rebuilding the app.

## Build
Use JDK 17+, Android SDK 35 and Gradle 8.14.8:
./gradlew assembleDebug

## Xiaomi / MIUI
Grant SMS and Phone permissions, enable Autostart, and set Battery saver to No restrictions. Background sync still depends on Android power-management policy.

## PHPNuxBill SMS categorization
The Admin → Logs → Message Log page has All SMS, Admin SMS and Reseller SMS filters. New PHPNuxBill message-log records and Android SIM outbox records store source_type and reseller_id; existing historical records default to Admin until reclassified.
