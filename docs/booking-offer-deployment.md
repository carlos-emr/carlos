# Deploying the booking service

Run the common Flyway migration `V1.0.59.83` before enabling booking. On fresh
Ontario and BC installations it creates an empty `AppointmentSearch` table.
Configure active rules for each participating provider before testing. The
migration leaves installations with the 2018 table and their stored rules intact.
Keep the table during rollback. It stores configuration separately from visits.

All nodes accepting SOAP bookings must run the same version and use the same
installation value for `encryption.util.secret.key`. Check that the configured
Base64 value decodes to 16, 24 or 32 bytes before enabling bookings. Keep the
existing installation key and protect it with the other deployment secrets.

Drain booking traffic on older nodes before switching the booking endpoint to
the updated pool. Keep the old pool drained during the cutover. Earlier nodes
can produce incompatible offers. Have clients repeat the availability search
after upgrading, editing a schedule, rotating the key or rolling back. A restart
with an unchanged key and configuration preserves current encrypted offers.

The schedule XML is unchanged. Missing or invalid configuration prevents new
offers and confirmations. Verify a synthetic search and confirmation in staging,
including refusal of an offer issued before a schedule edit. If a rollback is
required, drain the new nodes first and route the booking endpoint to a single
compatible version. Never enable a plaintext fallback.
