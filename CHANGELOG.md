# Changelog

## v0.1.12+13
- Retry confirmed multipart SMS delivery failures on the next authenticated gateway sync without discarding queued messages.
- Keep uncertain SIM submission outcomes in manual review to prevent duplicate SMS.
- Preserve outgoing queue state across app database upgrades.
- Continue honoring the Admin-configured heartbeat interval (10-minute default).
