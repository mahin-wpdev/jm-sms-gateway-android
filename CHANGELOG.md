# Changelog

## v0.1.12+13
- Retry confirmed multipart SMS delivery failures on the next authenticated gateway sync without discarding queued messages.
- Keep uncertain SIM submission outcomes in manual review to prevent duplicate SMS.
- Preserve outgoing queue state across app database upgrades.
- Continue honoring the Admin-configured heartbeat interval (10-minute default).

## v0.1.19+20
- Remove the redundant startup-triggered immediate sync so the heartbeat chain performs only one initial handshake when BootReceiver and MainActivity both initialize scheduling.
- Add local incoming upload-state visibility and a scoped delete-local-copy action; server-side messages are never deleted by this action.
- Add outgoing attempt and multipart callback history, part-level Android error codes, server-status reporting state, retry eligibility and retry timing to message details.
- Keep whole-message retry blocked when any multipart segment succeeded; expose Android modem errors without claiming generic failures prove insufficient SIM balance.
- Expand the dashboard with today's incoming/outgoing totals, pending uploads, failed messages and active SIM service state.
- Add provider suggestions for recognizable pasted payment SMS and a privacy-safe diagnostics export that omits SMS bodies, phone numbers, tokens and device identifiers.
- Add an Admin-controlled-on-device automatic update toggle; manual update checks remain available when automatic checks are paused.
- Bound retained outgoing event history and ignore duplicate final multipart callbacks.
- Report app version/version code on authenticated PHPNuxBill API calls for Admin device inventory visibility.
- Upgrade local database schema to v10 with additive migrations; preserve existing inbox/outbox records.
