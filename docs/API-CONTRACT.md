# JM SMS Gateway HTTPS API v1

Base URL: https://160.236.59.73/api/sms-gateway/v1/

All requests require a unique per-device Bearer token and HTTPS. New app builds also send a persistent X-Installation-ID UUID. The first authenticated request binds it to the registered device; later requests must match. Legacy installations remain temporarily compatible until first binding. The Android client validates the system certificate chain and pins one or more SHA-256 Subject Public Key Info (SPKI) hashes; the previous leaf fingerprint is temporarily accepted during migration.

## GET handshake
Path: /handshake?device_id=01

Authenticates the device, updates last_seen_at, and returns server time, heartbeat interval (600 seconds), pending outgoing count and incoming message count. Optional additive fields: allowed_senders, an array of PHPNuxBill-configured sender IDs that the Android app adds to its local sender allowlist; device_owner_type and device_owner_label, returned from the server-side device assignment for display only. The client cannot set or override reseller ownership. Existing handshake fields and endpoint semantics are unchanged.

## POST incoming
Path: /incoming

Request JSON contains device_id and messages array with local_id, from, message, received_at.
Response: {"success":true,"accepted_local_ids":[123]}.
The server deduplicates by device/local ID/received timestamp and stores each message directly in tbl_sms_gateway_inbox. For the confirmed bKash Personal sender ID `bKash`, the exact Send Money SMS format below is parsed. When `Ref` resolves to one approved customer assigned to an active reseller, the amount is atomically debited from that reseller's available wallet and credited to that customer's wallet only; it does not activate or renew a package. The provider TrxID is reserved uniquely before the wallet transaction. The server also records the inbox outcome, receipt and wallet audit/ledger entries in the same financial transaction. Other provider flows (bKash Merchant, Nagad and Rocket) are unchanged by this Send Money feature; unsupported formats remain unverified/history-only as applicable. No HTTP webhook is called.

Confirmed bKash Personal sample (the `Ref` value is the exact customer username):

```text
You have received Tk 500.00 from 01628502000. Ref babu. Fee Tk 0.00. Balance Tk 846.59. TrxID DLD9S0QGG3 at 13/12/2026 17:22
```

The PHP server accepts the exact originating sender `bKash` by default. If a provider uses a different sender ID, configure it through `AUTORECHARGE_BKASH_PERSONAL_SENDER` or `sms_gateway_bkash_personal_senders`; the Android allowlist and server-side payment sender match are separate checks.

## GET outbox
Path: /outbox?device_id=01&limit=20

Response messages contain id, to and message. The server leases each item to one device for three minutes. Queued messages and expired leases are returned. Confirmed failed messages are eligible after a ten-minute cooldown while attempts are below five.

## POST status
Path: /outbox/{id}/status

Request JSON: {"device_id":"01","status":"submitted_to_sim"}.
Allowed statuses: submitted_to_sim, sent, failed. submitted_to_sim means Android accepted the send request; it is not a delivery receipt. Confirmed failed items can be retried by the server on a later heartbeat.

## Security
- Device tokens are hashed at rest.
- Device owner (Admin or a specific Reseller) is stored server-side and determines SMS routing and incoming payment ownership.
- Installation ID is bound to the registered device on first request; mismatched installations are rejected.
- No PHPNuxBill admin credentials are embedded in the APK.
- API requires HTTPS; app pins one or more certificate SPKI SHA-256 hashes and retains the previous leaf pin during migration.
