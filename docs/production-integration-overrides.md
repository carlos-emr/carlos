# Required production integration configuration

Before enabling an integration, reconcile the deployed external `carlos.properties`
with the settings below. The shipped file is a development example. Load the
external file using `-Dcarlos_override_properties=/absolute/path/carlos.properties`
and keep its secrets outside version control. Follow [startup configuration](startup-encryption-key.md)
for the durable file and encryption key requirements. Disabled integrations do
not require invented production credentials.

| Integration | Settings to review | Production acceptance |
| --- | --- | --- |
| Legacy mail | `email.host`, `email.port` | Confirm the intended relay and a synthetic delivery through the actual mail path. A loopback relay is valid only when a managed local MTA is deliberately installed and monitored. |
| Modern email | Persisted `EmailConfig` provider and transport JSON (`host`, `port`, authentication/TLS settings) | Configure the provider through the email administration workflow. `LOCAL` accepts only loopback hosts and disables authentication/TLS; changing `email.host` cannot convert it into a remote authenticated SMTP provider. Select a supported remote provider/transport for the relay and test delivery. |
| FHIR sender identity | `ws_endpoint_url_base` | Replace `https://127.0.0.1:8081/oscar` with the externally reachable, correctly named deployment URL/context. `SenderFactory` puts this value in sender metadata; it does not select an outbound FHIR destination. Validate recipient/destination configuration independently. |
| DrugRef | `drugref_url`, `drugref.allow.insecure.http` | The default loopback URL continues to work. Use HTTPS for a remote instance. For a trusted internal HTTP service such as an isolated development bridge, see the [DrugRef configuration](drugref-service.md). Verify both a synthetic lookup and an interaction check. |
| Ontario HCV | `hcv.type`, `hcv.service.url`, `hcv.service.user`, `hcv.service.pass`, `hcv.service.conformanceKey`, `hcv.service.id` | Online validation requires an explicit endpoint and the operator's enrollment settings. Check a sanctioned synthetic validation in the intended environment. |
| Ontario MCEDT | `mcedt.mailbox.enabled`, `mcedt.service.url`, `mcedt.service.user`, `mcedt.service.pass`, `mcedt.service.conformanceKey`, `mcedt.service.id`, `mcedt.service.designated.ids` | Use the enrolled service IDs and the correct HTTPS endpoint. The mailbox setting selects the manual interface (`false`) or automated mailbox (`true`) in the admin menu. Neither value disables MCEDT service calls. The legacy `mcedt.enabled` setting is unused. |
| HCV and MCEDT signing | `hcv.service.clientKeystore.properties`, `hcv.keystore.user`, `hcv.keystore.pass`, `mcedt.service.clientKeystore.properties`, `mcedt.keystore.user`, `mcedt.keystore.pass` | Set each enabled service's absolute path to its readable keystore properties file. Check the corresponding keystore user, password, alias, certificate chain and expiry. Verify each service independently with an approved synthetic request. |
| SMART clients | Registered client ID and authentication method | Match the stored client ID exactly, including case. For `client_secret_basic`, check the full encoded Authorization value as described below. |

## Before upgrading to 2026.08

Review the deployed override file even when the package preserves it. Sites that
inherit the old `/var/lib/hcv/clientKeystore.properties` or
`/var/lib/mcedt/clientKeystore.properties` paths must now set the corresponding
property explicitly. The bundled HCV conformance URL and example credentials
have been cleared. Signing keys are loaded on first use, so a successful startup
does not confirm that either integration works.

Review `login_local_ip` after carrying forward clinic settings. Addresses now
match exactly, by CIDR, or by whole address groups. For example, a clinic
that intends to include the IPv6 network `fd12:3456::/32` should specify that
CIDR or the prefix `fd12:3456:`. The old text fragment `fd12:3456` no longer
matches, and `fd12:3456::` matches one address. Confirm the intended network
with the clinic and test both browser and SOAP sign-in. This setting affects
which PIN policy applies and whether failed logins count toward lockout.

Existing non-loopback DrugRef URLs using HTTP, including
`http://drugref:8080/drugref2/DrugrefService`, require migration to HTTPS or
an explicit `drugref.allow.insecure.http=true` on a trusted internal network.
An existing deployment does not automatically inherit the devcontainer setting.

For SOAP clients, send uncompressed SOAP 1.1 requests as `text/xml`. Use
`GET ?wsdl` for the service description and POST for operations. Check the
encoded size of the entire body, including the envelope and any credentials.
The servlet limits are 16 KiB for `LoginService`, 64 MiB for `LabUploadService`
and 256 KiB for other services. For services that require WS-Security, the
complete SOAP header must fit in the first 32 KiB. If a UsernameToken includes
a nonce, its encoded text cannot exceed 256 characters. Allow for the XML
encoding when sizing batches. The receive deadline is five minutes for lab uploads and
30 seconds for other services.

The packaged Debian proxy can reject a lab upload before it reaches CARLOS.
nginx caps the request body at 50 MiB and ModSecurity sets a 16 MiB limit
for non-file bodies, including SOAP XML. Size batches for the lowest applicable
limit and test representative requests through the deployed proxy before
switching clients.

For SMART Basic authentication, check the byte length of the value the client
sends, including the six bytes of `Basic ` and the Base64 text. The limit is
512 bytes. Form-encode the ID and secret individually before joining them with
a colon and Base64-encoding the result. A 128-byte alphanumeric ID and a
250-byte alphanumeric secret produce 514 bytes. Coordinate rotation of
over-limit credentials with the client operator before the upgrade. Existing
registrations are not rewritten. Changing a client secret revokes its existing
grants, so plan for users to authorize the app again. Test both code exchange
and refresh without recording the header.

For SMART `private_key_jwt` clients, check both inline and remote JWKS before
upgrading. RS384 signing keys must be 2,048 to 8,192 bits inclusive. Replace
any larger key with a supported key and confirm the client has switched to it
before the upgrade. Otherwise token exchanges and refreshes signed with the old
key fail with HTTP 401. ES384 continues to use P-384.

For clients using remote signing keys, publish new keys
alongside the previous ones ahead of rotation. Concurrent requests with an
uncached key can receive HTTP 401 while the first request refreshes the key set.

Record the environment, deployed file/configuration identity, synthetic check
outcome and operator sign-off in the deployment record, without copying secrets
or clinical payloads. A successful application startup does not qualify these
external services. Refuse production traffic for an unqualified enabled
integration; retain its previous known-good configuration for recovery.
