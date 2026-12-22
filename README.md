# JM SMS Gateway

Independent Android SIM gateway for PHPNuxBill. It is separate from the SIM-Bridge / Softmax project.

## Android app
- Dashboard, Messages and Settings bottom navigation with icons. Dashboard shows incoming/outgoing totals for today, pending uploads, failed messages, active SIM service state, last sync attempt/success, approximate next heartbeat and last safe error summary.
- Messages menu separates Incoming and Outgoing SMS.
- Both message sections use 10-record pages with Previous / Next controls, phone/status search and a selected-day filter. Incoming rows show whether the server accepted the upload; users can remove only a local inbox copy. Outgoing details show attempt count, multipart result counts, server-status reporting state, safe retry eligibility, retry time and callback/retry history.
- SIM management is inside Settings; select the active subscription used for outgoing SMS. Subscription IDs are shown only in Diagnostics.
- Dark and Light themes; saved preference, DayNight-compatible base theme, Dark default. Settings drafts survive tab switches and activity resume.
- PHPNuxBill API URL, device token and device ID configured in Settings with HTTPS/token/device-ID validation; no server IP is prefilled. Authenticated API requests report the app version and version code so Admin → Settings → SMS Gateway can display the installed client version.
- Only incoming SMS from the configurable sender allowlist are saved locally and uploaded. Defaults: bKash, NAGAD and ROCKET; PHPNuxBill may add server-configured senders through the optional allowed_senders handshake field; server-provided senders are stored separately from the editable local list. Other senders are discarded before local persistence.
- The confirmed bKash Personal originating sender is `bKash`. Its documented Send Money SMS is parsed by PHPNuxBill; when `Ref` exactly matches an approved customer assigned to an active reseller, the amount is atomically debited from the reseller's available wallet and credited to that customer's wallet only. This wallet-only operation never activates or renews a package. Other provider processing (bKash Merchant, Nagad and Rocket) is unchanged by this feature. Unknown/unsupported messages remain in history or unverified status as applicable; no HTTP webhook is called.
- Outgoing PHPNuxBill queue fetched and sent through the selected SIM.
- Dashboard → Manual Recharge accepts a pasted complete bKash Personal, bKash Merchant or Nagad payment SMS, suggests a provider when the pasted text has a recognizable sender/provider marker, and leaves the final provider selection under user confirmation. The app submits it over the same pinned HTTPS/device-authenticated API; PHPNuxBill validates the provider format, customer reference and TrxID, prevents duplicate credits, and immediately runs active-package auto renewal after a successful customer wallet credit.
- SMS multipart send callbacks are handed to WorkManager for background DB updates and server sync. Stable per-part PendingIntent request codes are persisted in the local DB schema v6.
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
- The app performs an initial handshake and schedules the next heartbeat using the interval selected in PHPNuxBill Admin → Settings → App. The server returns the interval at every handshake and the app reschedules accordingly.
- Heartbeat work is kept in its own unique chain; event-triggered syncs use a separate unique queue. BootReceiver and MainActivity can both initialize scheduling without adding duplicate immediate handshakes. A process-wide lock also serialises worker execution.
- Only queued messages that have never been handed to SmsManager may be retried. A stale sending row is reset to queued only when no callback PendingIntent was registered for it.
- submitted_to_sim and sent messages are never automatically expired or resent. submitted_to_sim means Android accepted the send request; it is not a delivery receipt.
- Multipart callbacks are recorded per part. The message is reported as sent or failed only after every part callback arrives. A partially submitted multipart message is never automatically resent, even if one part reports failure.
- Android SMS send callbacks are not handset delivery receipts. A missing callback is treated conservatively to avoid duplicate messages. Per-part Android result codes are retained for diagnostics; generic operator failures are not treated as proof that SIM balance is insufficient. Confirmed full-message failures receive bounded automatic retries (up to three attempts) with backoff; partial multipart success is held for manual review.

## Incoming SMS privacy and retention
- Settings → Incoming SMS sender allowlist controls which originating sender IDs are accepted. The default list is bKash, NAGAD and ROCKET; PHPNuxBill-configured senders can be supplied through the optional allowed_senders handshake field and are stored separately from the editable local list.
- Non-allowlisted messages are discarded before they are persisted or uploaded.
- A daily WorkManager job deletes only uploaded incoming rows older than 30 days. Unuploaded rows are retained until the server accepts them. Manual “Delete local copy” removes only the selected phone-side inbox row and never requests deletion from PHPNuxBill.
- Log messages must never include SMS bodies, phone numbers, bearer tokens or raw server response bodies.

- Settings → App updates lets the user pause/resume automatic unmetered-network update checks; manual update checks remain available. Settings → Diagnostics can export a sanitized report with app/OS version, permission and battery state, sync timestamps and counts. It deliberately excludes SMS content, phone numbers, tokens, device IDs and raw server errors.

## Security
- HTTPS with system certificate-chain validation plus SHA-256 SPKI public-key pins. The previous leaf-certificate fingerprint remains as a temporary compatibility pin in the new client.
- Device-specific Bearer token; server stores only its SHA-256 hash.
- Never share the device token.
- TLS certificate rotation: first deploy the new certificate using the existing private key (same SPKI), or ship an app update with the new key SPKI in CERT_PIN_BACKUP while the old certificate is still active. Confirm the updated app is installed before rotating to a new key. Then promote the new pin to CERT_PIN_CURRENT and configure the next backup pin in a later release. Set pins in gradle.properties or override with Gradle project properties. Keep hostname verification enabled. The legacy leaf pin is retained temporarily so this app update does not strand installations on the currently deployed certificate; remove it only after the migration window.

## Signed app updates
- Automatic update downloads run only on unmetered networks. Settings → Check for updates now uses any connected network; if it is metered, the app asks for confirmation before downloading.
- Releases publish a SHA-256 checksum and an RSA/SHA-256 detached signature. The app verifies the signature with the embedded update-verification public key and then cross-checks the signed checksum against GitHub's release API digest before installing.
- GitHub Actions requires the UPDATE_CHECKSUM_PRIVATE_KEY_BASE64 repository secret. Store the base64-encoded PEM private key from the maintainer machine; never commit or upload the private key. The matching public key is embedded in UpdateSignatureVerifier.kt. On the maintainer machine, add the private key as a GitHub Actions secret with: base64 -w0 ~/.config/jm-sms-gateway/update-checksum-private.pem | gh secret set UPDATE_CHECKSUM_PRIVATE_KEY_BASE64 -R mahin-wpdev/jm-sms-gateway-android. The release workflow also refuses to build without the Android signing keystore and passwords.

## Encrypted settings compatibility
- security-crypto is pinned to its stable 1.1.0 release. Google deprecated EncryptedSharedPreferences, MasterKey and the other APIs in this artifact in favour of platform APIs and direct Android Keystore use; there is no stable drop-in encrypted-SharedPreferences replacement.
- Existing installations keep the encrypted preferences format so stored device tokens remain readable across upgrade. Do not replace it with plain SharedPreferences. A future migration must introduce a separately tested Android-Keystore-backed encrypted store and migrate values atomically before removing the legacy reader.

## Build
Use JDK 17+, Android SDK 35 and Gradle 8.14.8:
./gradlew assembleDebug

## Xiaomi / MIUI
Grant SMS and Phone permissions, enable Autostart, and set Battery saver to No restrictions. Background sync still depends on Android power-management policy.

## PHPNuxBill SMS categorization
The Admin → Logs → Message Log page has All SMS, Admin SMS and Reseller SMS filters. New PHPNuxBill message-log records and Android SIM outbox records store source_type and reseller_id; existing historical records default to Admin until reclassified.
