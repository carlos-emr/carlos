<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# SMTP delivery on release/2026.08

CARLOS uses the Geronimo Jakarta Mail 2.1 specification JAR for message construction
and MIME. Both Jakarta Mail transport names resolve to CarlosSmtpTransport.
The rfc822 address mapping uses smtp. No schema or clinic configuration change is needed.

The per-account sender retains its privilege check, credential decryption, subject
folding and attachment handling. The LOCAL sender still accepts only localhost,
127.0.0.1 and ::1. AsyncMailSender and the ONE ID scheduler use the Spring sender.
A blank or unresolved ONE ID host keeps the notification in the outbox. Jakarta Mail
clients such as optional JavaMelody monitoring use the same provider discovery.
SendGrid still uses HTTP.

Authenticated connections require verified TLS. The default preference is LOGIN,
PLAIN, CRAM-MD5, DIGEST-MD5, then NTLM. The last two use the JDK SASL providers.
NTLM accepts a domain-qualified login (DOMAIN\user). A setting such as
`mail.smtp.auth.login.disable=true` skips a default mechanism. An explicit
`mail.smtp.auth.mechanisms` list replaces the defaults in the order specified.
Use the `mail.smtps.` prefix for SMTPS. If no permitted method is advertised,
the client sends no credentials. A rejected login ends the attempt.

Starting with `MAIL FROM`, the transport reads replies directly from the active
SMTP or TLS stream. Commons Net 3.13.0 returns partial lines at EOF and waits for more text
when a multiline reply ends with the code alone. Each reply line must end in
CRLF, fit within 512 octets and carry the same code. A final line may contain
just that code. After the terminating dot, only a complete 250 confirms acceptance.
Truncated replies at this point, including partial refusals, leave the message
UNCONFIRMED. In a batch, Spring checks the connection between messages. A bounded
NOOP detects a closed relay so Spring can reconnect for the next message without
repeating the accepted one.

An explicit password takes precedence when the login name also appears in the
transport URL. Jakarta Mail listeners receive MESSAGE_DELIVERED only for verified
acceptance. The envelope is all-or-nothing, so there is no partial delivery event.
Jakarta Mail has no event for an uncertain outcome. In that case the provider
sends MESSAGE_NOT_DELIVERED with neither sent nor unsent addresses, and CARLOS
records UNCONFIRMED. A listener must never treat a failure event alone as
permission to resend.

The verbose Maven tree resolves Geronimo Mail spec 1.2.0, Commons Net 3.13.0,
Commons IO 2.22.0 (over Net's 2.21.0), Jakarta Activation 2.1.4 and Angus Activation
2.0.3. Metro and MOXy are test dependencies. The Metro, MOXy and WSS4J exclusions
prevent the old mail libraries from returning. To check a candidate build, run

```sh
mvn dependency:tree -Dverbose '-Dincludes=jakarta.mail:*,org.eclipse.angus:*,org.apache.geronimo.specs:*,commons-net:*,commons-io:*'
mvn -Dtest=EmailDeliveryOutcomeUnitTest,CarlosSmtpTransportUnitTest,SMTPEmailSenderSubjectUnitTest,MailSenderTimeLimitUnitTest,EmailSendingExceptionUnitTest,EmailTransportConfigurationUnitTest,MailAttachmentCompatibilityUnitTest,EdtClientBuilderTransportUnitTest test
python3 scripts/ci/check_service_war.py target/*.war
```

## Verification for issue #7608

The Ubuntu 26.04 and JDK 25 loopback run passed 24 cases with the previous sender,
including disconnects after DATA with and without SIZE. With the new provider, 115
focused cases passed, including mechanism selection, connection reuse, multiline
refusals, delayed greetings, TLS negotiation, blocked writes,
timer cleanup, bad certificates, malformed replies, partial serialization and
SOAP 1.1/1.2 attachments. WSS4J produced the same canonical MIME headers on both
classpaths. The signed EBS request and response tests also passed.

A packaged WAR loaded under Tomcat 11.0.30 resolved both protocols to the CARLOS
provider. A direct Jakarta Mail submission and a Spring submission reached the
synthetic relay. The seven WAR checker tests passed. The Debian installation
passed `carlos-ctl check`, including the HTTPS front door and DrugRef lookup.
These checks use synthetic identities and do not establish delivery to a real inbox.

## Operator guidance and rollback

If ONE ID loses the final acknowledgment, the outbox records UNCONFIRMED as
the last error and moves the notice directly to EXHAUSTED for manual review.
The recovery page flags it. Check the relay queue and logs before selecting
**Send again**. A definite failure keeps the existing retry schedule.

An explicit 4xx or 5xx refusal during submission is a failure. If communication
breaks while finishing DATA or waiting for acceptance, the recipient may already
have the message. Ask the recipient or check the account’s sent messages before
resending. The relay queue and CARLOS delivery history can help investigate.
A successful final reply means the relay took responsibility, even if it
disconnected before QUIT. It does not prove delivery to the recipient’s inbox.

To roll back, stop outbound processing and restore the previous complete CARLOS
build for this release, including both mail JARs and its matching provider resources.
For a source rollback revert the transport, dependency and lock changes together,
rebuild and redeploy. Keep the database and settings. Verify a synthetic submission
to a test relay before resuming. Never replay UNCONFIRMED rows automatically.
