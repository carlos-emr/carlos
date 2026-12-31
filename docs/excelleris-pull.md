# Excelleris Lab Pull (`release/excelleris_pull.py`)

## Purpose

`excelleris_pull.py` pulls pending lab results from the Excelleris HL7 pull endpoint and
uploads them straight into CARLOS EMR, or into OSCAR 19, with no middleware in between.

CARLOS no longer ships `ExcellerisDownload.sh`. Clinics using the shell script and Mule
can [switch to direct uploads](#replacing-excellerisdownloadsh-with-excelleris_pullpy).

No change to CARLOS or OSCAR is needed. The upload uses the lab-upload route both EMRs
already expose to external lab senders (`lab/newLabUpload`), which is exactly what the
Mule bridge spoke. CARLOS checksums every upload and answers `409` for a file it already
imported, which is what makes the tool's retry logic safe. OSCAR 19 records the checksum
before it imports, so on OSCAR 19 a `409` is not proof of import; the tool takes it as one
only when `done/` holds an archive of the same bytes (its own record of an earlier import)
and otherwise moves the file to `failed/` for a person to verify (see Operations).

The same client works with both generations of CARLOS. Where its comments refer to
`LabUpload2Action`, the Spring MVC handler is `SignedLabUploadController`. The address,
multipart fields, upload limit and acknowledgement rules are unchanged.

Files:

| File | Role |
|---|---|
| `release/excelleris_pull.py` | The tool. Python 3.10+, standard library plus `python3-cryptography`. |
| `release/excelleris_pull.conf.example` | Annotated configuration template. Copy and edit. |
| `release/test_excelleris_pull.py` | Unit and live-TLS tests. Run manually, see below. |

## How one run works

A run is normally started by cron or a systemd timer every few minutes.

1. **Retry.** Any file still waiting in `<state_dir>/inbox` from an earlier run is uploaded
   first, so a CARLOS outage never loses a pull that Excelleris has already been told we
   received.
2. **Pull.** Log in to Excelleris with the clinic's client certificate, pull pending results,
   write them to the inbox (fsync'd, mode 0600), and only then send Excelleris a positive
   acknowledgment. An empty pull, an error document, a failed pull or a failed write gets a
   negative acknowledgment, so Excelleris keeps the results pending.
3. **Upload.** Log in to the EMR (CARLOS always; OSCAR 19 only when credentials are
   configured), obtain a CSRF token (CARLOS only), and post each inbox file as the signed and
   encrypted envelope the EMR's lab upload action expects.
4. **Housekeeping.** Uploaded files are compressed into `<state_dir>/done`; files the EMR
   definitively rejected move to `<state_dir>/failed` for a person to look at; `done` files
   older than the retention window are purged.

Every failure after a run has started ends in an alert email (if configured), an `ERROR` line
in the log and a non-zero exit. Configuration errors and a root refusal exit 2 before logging
starts and report on stderr only. The only quiet early exit is when a previous run still holds
the lock.

```
Excelleris --(mutual TLS GET)--> inbox/ --(AES + RSA + MD5withRSA multipart POST)--> EMR
                                   |                                                  |
                                   +------------- 200 or 409 -------------------------+
                                   v
                                 done/*.xml.xz

  400 / 403 / 406 from the upload action itself
  (or 409 on OSCAR 19 without the same bytes in
  done/, or a file too large for the EMR)        -> failed/ at once
  5xx, a login redirect, an unreadable reply, a
  bare HTTP 403 on CARLOS (a firewall in front
  of the upload action)                          -> stays in inbox/, retried next
                                                   run, failed/ after max_upload_attempts
  429 (rate limited)                             -> the pass stops; everything left
                                                   waits for the next run, nothing charged
```

## One-time setup in the EMR

No code change. All of this is done through the existing administration pages.

### CARLOS

1. **Service account.** Create a dedicated provider login for the tool. Give it only the
   `_lab` security object with write access. Do not enrol it in MFA, do not attach it to more
   than one facility, and do not leave a forced password reset pending. Each of those stops a
   scripted login, and the tool's alert says which one it hit.
2. **Key pair.** Administration > Key Manager > Create Key. The name is the value you will
   put in `[carlos] service`. Choose type `OTHER` and type `ExcellerisON` in the box. The
   type selects the upload handler; a BC site uses the handler its Excelleris feed is parsed
   with, normally `PATHL7`.
3. **Client private key.** As an administrator open
   `<base_url>/admin/keygen/getPublicKey?id=<service>` and copy the
   `base64EncodedPrivateKey` value. This endpoint writes an audit log entry each time it is
   read.
4. **Server public key.** Copy the long block at the top of the Key Manager page.

### OSCAR 19

Set `[carlos] flavour = oscar19`. The OSCAR 19 line (Bitbucket `oscaremr/oscar`, branch
`stable` and tag `OSCAR_19_RC1`; the `oscar-emr` Debian package is built from `stable` by
`release/make_deb.sh`, and its `source.txt` names that branch) has the same upload action, parameters, `ExcellerisON` and
`PATHL7` handlers and cryptography; it differs only in Struts 1 `*.do` routes, a
`GET logout.jsp`, and having no CSRF layer. The flavour switch covers exactly those three
things. Two parts of the setup are simpler than on CARLOS:

- **No login is needed.** OSCAR 19 exempts the upload route from its login filter and its
  upload action makes no privilege check. That is how the Mule bridge uploaded, with no OSCAR
  credentials at all. Leave `username`, `password` and `pin` empty to do the same. Set all
  three to log in first instead; either way works. If you do log in, note that OSCAR 19
  blanks a username that is not plain alphanumeric (at most 30 characters) and a PIN that
  is not all digits (at least four) before checking them, so such an account can never log
  in from a script. OSCAR 19 answers the scripted login with a JSON body rather than the
  redirect CARLOS sends for a provider account; the tool accepts both.
- **The Mule key file is reusable.** A site that ran the Mule bridge has a `keyPair.key`, the
  Create Key download that holds the service name, the client private key and the server
  public key. Point `[carlos] key_pair_file` at it and nothing else in `[carlos]` beyond
  `flavour` and `base_url` is required. The key's type stays whatever it was registered with.
- The Key Manager is at `admin/keygen/`. The private key is also available from
  `admin/keygen/getPublicKey.json?id=<service>`, the server public key from
  `admin/keygen/keyManager.jsp`.
- `base_url` is the OSCAR context path, for example `https://emr.example.ca/oscar`.
- `[excelleris]` is the same section whatever the flavour. `product` keeps its default of
  `CARLOS` on OSCAR 19 unless set; `product = OSCAR` sends the OSCAR 19 package script's
  header instead.

The OSCAR 19 contract above was verified against the shipped artifact as well as the branch:
the `oscar-emr` 19-99~5040 package carries the Bitbucket build 5040 WAR byte for byte
(manifest `git-SHA-1` b425be0, the `stable` head), and the compiled `LoginFilter`,
`LabUploadAction`, `LabUploadForm`, `LoginAction` and `ExcellerisOntarioHandler` classes of
build 5036 disassemble to exactly the behaviour described.

## One-time setup on the host

1. Install `python3-cryptography` (`apt install python3-cryptography`); any version from 3.4
   (Ubuntu 22.04) upward works. Nothing else is needed beyond the Python standard library.
2. Create a service user, for example `carlos-excelleris`. The tool refuses to run as root.
3. Create the directories and give them to that user:

   ```sh
   install -d -m 0750 -o carlos-excelleris -g carlos-excelleris /etc/carlos-excelleris
   install -d -m 0700 -o carlos-excelleris -g carlos-excelleris /var/lib/carlos-excelleris
   install -d -m 0750 -o carlos-excelleris -g carlos-excelleris /var/log/carlos-excelleris
   ```

   Then install the tool itself; it is not part of the `carlos-emr` package:

   ```sh
   install -d -m 0755 /opt/carlos-excelleris
   install -m 0755 release/excelleris_pull.py /opt/carlos-excelleris/excelleris_pull.py
   ```

4. Copy `release/excelleris_pull.conf.example` to `/etc/carlos-excelleris/pull.conf`, fill
   it in, and make it private. The tool refuses to start if group or other can read it:

   ```sh
   chown carlos-excelleris:carlos-excelleris /etc/carlos-excelleris/pull.conf
   chmod 600 /etc/carlos-excelleris/pull.conf
   ```

5. Put the Excelleris PFX beside it, also mode 0600. If only the PEM pair extracted from the
   PFX is available (a GoFetchRover installation keeps one), use `client_cert_file` and
   `client_key_file` instead; the key file must be 0600. If you keep the two EMR keys in
   files rather than inline (`client_private_key_file`, `server_public_key_file`), those
   files must be 0600 too.
6. Validate offline, then prove the credentials and network path without pulling anything:

   ```sh
   sudo -u carlos-excelleris python3 /opt/carlos-excelleris/excelleris_pull.py --config /etc/carlos-excelleris/pull.conf --check-config
   sudo -u carlos-excelleris python3 /opt/carlos-excelleris/excelleris_pull.py --config /etc/carlos-excelleris/pull.conf --dry-run
   ```

   `--check-config` loads the keys, the PFX and any `ca_file` bundles and prints the
   configuration with secrets masked. `--dry-run` logs in and out of both Excelleris and the
   EMR and touches no data.

7. Point the configuration at the Excelleris **test** endpoint for the first real pull, then
   switch `url` to production.

## Configuration reference

INI format. Values are taken literally (`%` and `;` inside a value are fine). Do not quote.

### `[excelleris]`

| Key | Required | Meaning |
|---|---|---|
| `context` | no | Clinic name. Informational; appears in alert emails. |
| `url` | yes | Pull endpoint. Ontario test `https://api.ontest.excelleris.com/hl7pull.aspx`, Ontario production `https://api.on.excelleris.com/hl7pull.aspx`, BC replaces `on` with `bc`. |
| `user_id` | yes | Clinic Excelleris user id. |
| `password` | yes | Clinic Excelleris password. Any characters; it is URL-encoded correctly. |
| `pfx_file` | yes, unless the PEM pair is given | Path to the PFX Excelleris issued, mode 0600. |
| `pfx_password` | no | PFX passphrase. |
| `client_cert_file` and `client_key_file` | alternative to `pfx_file` | The certificate (with chain) and the unencrypted private key extracted from the PFX, as PEM. The key file must be mode 0600. Cannot be combined with `pfx_file`. |
| `timeout_seconds` | no | Per-request timeout, default 60, minimum 5. |
| `ca_file` | no | Extra PEM bundle to trust, for a TLS-intercepting proxy or a test endpoint. Server verification is never disabled. Must be a regular file owned by the service user or root and not writable by group or other. |
| `product` | no | `CARLOS` (default) or `OSCAR`: the application name in the User-Agent header, `CARLOS` or `OSCAR19` (the OSCAR 19 script's name). The header is in the format Excelleris requires, `Mozilla/5.0 (Windows NT 6.2; <name>; <tool version>) Gecko/20100101 Firefox/32.0`, so Excelleris can enable features per client. Independent of `[carlos] flavour`: the EMR behind the tool never changes the header Excelleris sees. |
| `user_agent` | no | The whole User-Agent header, sent verbatim; overrides `product`. For a site that must keep a string it was conformance-tested under. Keep it in the format above. |

### `[carlos]`

| Key | Required | Meaning |
|---|---|---|
| `flavour` | no | `carlos` (default) or `oscar19`. Selects the EMR routes and the CSRF step only; it has no effect on the `[excelleris]` section. |
| `base_url` | yes | EMR base URL including the context path, no trailing slash. |
| `username` | carlos: yes; oscar19: optional | Service account login, 1 to 30 letters or digits. For `oscar19`, leaving all three credentials empty uploads without a session, as Mule did. Set all three or none. |
| `password` | as above | Service account password. |
| `pin` | as above | Digits only: exactly four on CARLOS, at least four on OSCAR 19. |
| `service` | yes, unless `key_pair_file` names it | Key name registered in Key Manager. The EMR picks the upload handler from the key's type. With `key_pair_file`, leave it empty or set it to the name inside the file; any other value is rejected at startup, because the file's private key only signs for that name. |
| `key_pair_file` | alternative to the two keys | The `keyPair.key` file the Create Key page downloads (service name, client private key, server public key). Mode 0600. Cannot be combined with the keys below. |
| `client_private_key` or `client_private_key_file` | one of, unless `key_pair_file` | Base64 PKCS#8 private key from the Key Manager JSON endpoint. PEM armour and line breaks are tolerated. |
| `server_public_key` or `server_public_key_file` | one of, unless `key_pair_file` | Base64 X.509 public key from the Key Manager page. |
| `timeout_seconds` | no | Per-request timeout, default 120, minimum 5. |
| `ca_file` | no | PEM bundle for an EMR served under a private CA. Must be a regular file owned by the service user or root and not writable by group or other. |
| `pinned_cert_sha256` | no | Accept exactly one EMR certificate by its SHA-256 fingerprint, instead of checking its CA, expiry and hostname. Only accepted when `base_url` is `localhost`, `127.0.0.1` or `::1`, and not together with `ca_file`. For an EMR on the same host whose certificate cannot verify (self-signed, issued for another name, or expired), which the Mule bridge used to accept blindly. Paste the output of `openssl x509 -noout -fingerprint -sha256 -in cert.pem` (the `sha256 Fingerprint=` prefix and colons are optional). Any other certificate is refused during the handshake, before a request is sent, and the error names the fingerprint the server presented. See "An EMR whose certificate does not verify". |
| `max_upload_attempts` | no | Runs with a transient upload failure (5xx, a redirect to the login page, an unreadable reply) tolerated for one file before it moves to `failed/`. Default 24, minimum 1. Permanent rejections by the upload action (400, 403, 406) go to `failed/` at once. CARLOS' upload action reports its answer in an HTTP 200 `<outcome>` document, so a bare HTTP 403 there came from something in front of it (usually the web application firewall) and is retried as transient. On OSCAR 19 the HTTP status is the action's answer, so a 403 from a proxy in front of it also goes to `failed/` at once (see Alert messages). A 429 is not charged to any file (see Operations). |

### `[paths]`

| Key | Required | Meaning |
|---|---|---|
| `state_dir` | yes | Absolute path to a directory dedicated to this tool. The tool creates it, and `inbox/`, `done/` and `failed/` under it, mode 0700, plus `run.lock` (mode 0600). The path must be the real path, written out in full (no symbolic link at any level, no `.` or `..` components), and a directory that already exists is accepted only if it is a real directory owned by the user the tool runs as; otherwise the run stops with a configuration error before anything is written or any permission is changed, so a mistaken path cannot tighten another service's directory or send PHI through a link. Lab results live here: keep it on local, encrypted storage and out of any backup that is not itself PHI-grade. |
| `log_file` | yes | Absolute path. Never contains result content or credentials. |
| `retention_days` | no | Days to keep compressed, already-imported pulls in `done/`. Default 90. `0` keeps forever and logs a warning every run. |

### `[alerts]`

| Key | Required | Meaning |
|---|---|---|
| `email` | no | Failure alerts go here through sendmail. Empty disables email; failures are still logged and still exit non-zero. |
| `from` | no | Sender address. Defaults to `carlos-excelleris@<hostname>`. |
| `sendmail` | no | Path to sendmail, default `/usr/sbin/sendmail`. |

## Running

```
excelleris_pull.py --config PATH [--check-config | --dry-run | --no-upload | --upload-only] [-v]
```

| Flag | Effect | Old script equivalent |
|---|---|---|
| `--check-config` | Validate config, keys, PFX and CA bundles. No network. | none |
| `--dry-run` | Log in and out of Excelleris, and of the EMR where credentials are configured. No pull, no upload. Cannot be combined with the two modes below. | none |
| `--no-upload` | Pull and acknowledge only; leave files in the inbox. | `-s` |
| `--upload-only` | Upload whatever is in the inbox; do not pull. | `-a` |
| `-v` | Debug logging. Adds request metadata only, never payloads. | `-v` |

Exit codes:

| Code | Meaning |
|---|---|
| 0 | Success, including "nothing to do". |
| 1 | A step failed. An alert was sent if email is configured. |
| 2 | Configuration or usage error, or run as root. |
| 3 | A previous run still holds the lock. Nothing was done and no alert is sent. |

### Scheduling

A system crontab entry in `/etc/cron.d/carlos-excelleris` (the user field is only valid there):

```
*/15 * * * * carlos-excelleris /usr/bin/python3 /opt/carlos-excelleris/excelleris_pull.py --config /etc/carlos-excelleris/pull.conf
```

Or, in the service user's own crontab (`crontab -u carlos-excelleris -e`), the same line without
the user field.

Or a systemd timer. The service unit should run as the service user and may use
`ProtectSystem=strict` with `ReadWritePaths=` for the state and log directories, following
the pattern of the `carlos-emr-backup` units shipped by the Debian package.

## Operations

- **`inbox/`** holds pulls that Excelleris has acknowledged but the EMR has not yet
  accepted. The next run retries them before pulling anything new. A non-empty inbox after
  a run always comes with an alert, except after `--no-upload` or `--dry-run`, which exit 0
  without that alert. `--no-upload` leaves queued files pending and can add newly pulled files
  to `inbox/`; `--dry-run` does not pull or upload. A transient EMR failure (5xx, a proxy error, a session
  bounce, a connection that dropped during the upload) leaves the file here with a
  `.attempts` sidecar that counts one attempt per run (a run retries the backlog before and
  after the pull, but counts it once); after `max_upload_attempts` such runs it moves to
  `failed/` so a file that fails every time still surfaces. A connection failure on one file
  does not stop the others: the tool goes on to the next file, and only gives up on the pass
  (keeping the rest for the next run) after two files in a row could not be sent.
- **`done/`** holds `.xml.xz` copies of imported pulls until `retention_days` expires. An
  archive the purge cannot delete is alerted, since it keeps results on disk past retention.
- **`failed/`** holds files the EMR's upload action rejected for a reason in the request itself
  (400, an upload-source 403, a 406 signature failure; on CARLOS a bare HTTP 403 from the
  firewall is retried instead, see Troubleshooting), files that exhausted their transient-failure attempts, pulls too
  large for the EMR's upload limit (see Known limits), and, on OSCAR 19, a `409` for a file
  `done/` holds no copy of. They are not retried. Fix the cause, then move the file back into
  `inbox/` or run it through the EMR's own upload page.
- **A corrupt `.attempts` sidecar** (unreadable, or not a number) keeps its file in `inbox/`
  unsent for that run and puts an alert line naming it in the run's failure mail; the other
  inbox files and the pull go ahead. The counter is the retry cap, so it is never silently
  treated as zero. Fix or delete the sidecar.
- **Files placed in `inbox/` by hand** (a `*.xml` moved back from `failed/`, or one produced
  elsewhere) are uploaded on the next run. A file whose name the tool did not generate is
  first renamed to `<run id>-manual.xml` so that only tool-made names ever appear in logs and
  alert mail; the original name is not logged.
- **Duplicates** are harmless on CARLOS. If a positive acknowledgment was lost and Excelleris
  re-sends, CARLOS answers `409` and the tool treats that as success, because CARLOS records
  the checksum together with the import. OSCAR 19's upload action records the checksum before
  it parses, so there a `409` only says the bytes were seen before: by this tool's own attempt
  that then failed (a 5xx, or a connection lost mid-upload), or, before the tool was installed,
  by the Mule bridge, a manual upload or another sender whose import failed. On OSCAR 19 the
  tool therefore accepts a `409` only when `done/` still holds an archive of the same bytes,
  its own record of an earlier successful import (so a re-send after a lost acknowledgment is
  still handled quietly, within `retention_days`). Any other OSCAR 19 `409` goes to `failed/`
  with an alert. Check the EMR inbox for the results; if they are missing, an administrator
  must delete the file's row from the `fileUploadCheck` table before the same bytes can be
  uploaded again. If they are there, delete the parked file.
- **Rate limiting.** CARLOS' rate-limit filter, which is enforced by default
  (`WAF_RATE_LIMIT_ENABLED=true`, `WAF_RATE_LIMIT_MODE=enforce`; loopback callers are
  exempt, and detect mode only logs), allows 30 requests a minute on the upload route and
  answers `429` with a `Retry-After` header; a proxy may throttle too. A `429` is a
  signal about the queue, not the file, so the tool stops the upload pass at once, charges no
  file an attempt (on OSCAR 19 the in-flight marker is taken back), skips the second pass of
  that run, and alerts with the `Retry-After` value and the number of files waiting. The next
  run continues from where it stopped, oldest first. Where the limit is enforced, a backlog
  of more than 30 files may therefore drain over several runs rather than burning attempts.
- **Interrupted runs.** A pull is written to `inbox/` as a `.xml.part` file and renamed into
  place before Excelleris is acknowledged; a kill, reboot or power loss in between leaves the
  `.part` behind. Each run removes such leftovers (and stale `.attempts.tmp` files) first, under
  the run lock, and logs one warning per file; one it cannot remove is reported (by kind and
  error, never by a name the tool did not make) and alerted, and stays for the next run.
  Nothing is lost: Excelleris was never told the pull was stored, so it sends those results
  again.
- **Lock contention** (exit 3) means the previous run is still working, usually because the
  EMR is slow. It is not a failure and does not email.
- **Logs** carry one `>>>>>` line per run start and one `<<<<<` line per finish. Nothing
  from a result file is ever logged, with or without `-v`.

### Alert messages and what they mean

| Alert detail contains | Cause |
|---|---|
| `access denied` | Wrong Excelleris user id or password. |
| `unexpected reply` on Excelleris login | Endpoint URL wrong, certificate rejected, or Excelleris maintenance page. |
| `forced password reset pending` | Clear the flag on the service account in the EMR. |
| `enrolled in MFA` | The service account must not use MFA. |
| `more than one facility` | Attach the service account to exactly one facility. |
| `redirected the login to its logout page; check [carlos] flavour` | CARLOS routes were sent to an OSCAR 19, or the base URL is wrong. |
| `unexpected reply HTTP 404` on login | OSCAR 19 routes were sent to a CARLOS. |
| `could not obtain a CSRF token` | The CARLOS session was not established, or the base URL is wrong. |
| `above the ... limit ... accepts` | The pull (or an inbox file) is larger than the configured flavour's multipart limit; it was parked in `failed/` without an upload attempt. See Known limits. |
| `attempt counter` | A `.attempts` sidecar in `inbox/` is unreadable or malformed. Fix or delete it; the run resumes next time. |
| `unreachable` | The EMR could not be reached (login failed to connect, or two files in a row could not be sent). Everything in `inbox/` waits for the next run. |
| `duplicate (409) with no record in done/` | OSCAR 19 only. The EMR already holds the file's checksum but this tool has no archive of an import of those bytes; the results may not be in the EMR. Verify in the EMR inbox (see Operations). |
| `could not be removed` | A temp file left by an interrupted run could not be deleted from `inbox/`; see the log line for the error. |
| `rate limited (429)` | The EMR or a proxy throttled the upload pass; the files named as kept wait for the next run and were not charged an attempt. Only a concern if it repeats every run (then the run cadence or the backlog needs attention). |
| `state directory ... symbolic link` / `owned by uid` / `not a directory` | `[paths] state_dir` (or `inbox/`, `done/`, `failed/` under it) is not a dedicated directory owned by the service user. Nothing was written or changed. Fix the path or the ownership. |
| `past retention could not be removed` | A `done/` archive older than `retention_days` could not be deleted, so imported results stayed on disk past their retention; see the log line for the error. |
| `signature validation failed` (406) | `service` does not match the key name, or the client private key is not the one the EMR generated for it. |
| `upload-source validation` (403, CARLOS) | CARLOS refused the upload before checking the signature; see the CARLOS log. |
| `upload-source validation` (403, OSCAR 19) | OSCAR 19 answers with the HTTP status itself, so a 403 from a proxy or firewall in front of it cannot be told from the upload action's own refusal. The file moves to `failed/` at once and is not retried. Check the proxy or firewall for a refusal of that request; once it is fixed, move the file from `failed/` back into `inbox/`. |
| `HTTP 403 (the upload action answers 200` (CARLOS) | Something in front of the upload action refused the request, usually the packaged web application firewall (`carlos-ctl waf tail` shows the rule). The file stays in `inbox/` and is tried again each run until `max_upload_attempts`, then moved to `failed/`. Builds without firewall rule 1085 (before 2026.08.0) refused about one correctly signed file in 400 this way, because the random Base64 of `key` or `signature` matched an attack pattern (#6976): after upgrading, move those files from `failed/` back into `inbox/`. |
| `instead of an upload result` | The EMR answered HTTP 200 with a page, not a result: usually the multipart layer refused the request (size limit). The file stays in `inbox/`. |
| `could not import the file` | The handler type on the key is wrong for the feed, or the EMR log has the parse error. |
| `does not match [carlos] pinned_cert_sha256` | The EMR now serves a different certificate (renewed or replaced). Check it is the expected one, then paste the fingerprint the message names. |
| `uses a cipher this OpenSSL does not enable` | The PFX uses a legacy cipher. Re-export it with the command in the message. |

## Converting a GoFetchRover (LifeLabs/Rover) installation

GoFetchRover (GetWellClinic, AGPL-3) is a Docker bundle in which a `rover` container pulls
from Excelleris and drops the XML into a folder that a `muled` container (the same Mule 1.3.3
bridge) uploads to OSCAR. Nothing from it is reused here, but everything it already holds
maps onto this tool's configuration, so a switch is a copy of existing material, not a new
enrolment with LifeLabs or a new key in OSCAR. Default install root is `/opt/gofetchrover`.

### What to copy, and where it goes

| GoFetchRover location | Holds | `pull.conf` |
|---|---|---|
| `volumes/rover/rover_config.json` → `base_url` | `https://api.on.excelleris.com/` or the `ontest` host, trailing slash | `[excelleris] url` = that value with `hl7pull.aspx` appended, no trailing slash before it |
| `rover_config.json` → `user_id`, `password` | LifeLabs credentials | `[excelleris] user_id`, `password` |
| `volumes/secrets/*.pfx` | The PFX LifeLabs issued (uploaded there before the extract step) | `[excelleris] pfx_file`, `pfx_password`, if the passphrase is still known |
| `volumes/secrets/client_certificate*.pem` and `client_key*.pem` | The PEM pair the extract step produced (`openssl pkcs12 -clcerts` / `-nocerts -nodes`) | `[excelleris] client_cert_file`, `client_key_file`, when the PFX or its passphrase is gone. The key file must be mode 0600. |
| `volumes/secrets/root_certificate*.pem` | LifeLabs root for the **test** host; production uses public CAs | `[excelleris] ca_file` only for the test host; leave unset for production |
| `rover_config.json` → `app_name`, `app_version` | The User-Agent LifeLabs conformance-tested the site under (`GoFetchRover`, `1.0.0-alpha`) | `[excelleris] user_agent` with that exact string if the site wants to keep it; otherwise `product` selects the application name (`CARLOS` or `OSCAR19`) and the tool's version fills the header |
| `volumes/keys/<Service>.key` | The OSCAR Key Manager download, one per lab; `LifelabsHL7` (type `ExcellerisON`) for Ontario, `LifelabsRover` (type `EXCELLERIS`) for BC in their naming | `[carlos] key_pair_file` pointing at the LifeLabs one. The service name inside the file is used; `service` may stay empty. CARLOS has no reader for uploads under a key of type `EXCELLERIS`: a BC site creates a new key of type `PATHL7` instead. |
| `volumes/LabProperties.properties` → `oscarURL` | `https://host:8443/oscar/lab/newLabUpload.do` | `[carlos] base_url` = that URL without `/lab/newLabUpload.do`; `flavour = oscar19` when the URL ends in `.do` |
| `LabProperties.properties` → `smtpServer`, `recipientEmailAddress` | Mule's error mail | `[alerts] email`; delivery is through the host's sendmail rather than an SMTP setting |
| `volumes/incoming/<KeyName>/`, `volumes/completedHL7dir/`, `volumes/errorHL7dir/` | Mule's inbox, done and error folders | `[paths] state_dir` with `inbox/`, `done/`, `failed/` created by the tool |
| `volumes/rover/gfr.log`, `rover_error.log` | Rover's logs | `[paths] log_file` |
| `Docker/rover/Dockerfile` cron line (`1 8,20 * * *` by default) | Pull schedule | The cron entry or timer for this tool |

### Steps

1. Stop only the Rover container (`docker stop gofetchrover-rover-1`). Leave `muled` running
   if Dynacare, Alpha Labs or Med-Health still feed it; this tool replaces the LifeLabs leg
   only, and Mule keeps serving the other labs untouched.
2. Create the service user and directories as in the host setup above, and copy the files in
   the table into `/etc/carlos-excelleris/` with mode 0600 (the certificate PEM may stay
   world-readable; the key, PFX, key pair and config must not be).
3. Fill in `pull.conf` from the table. Three details that differ from GoFetchRover:
   - `url` is the full endpoint. GoFetchRover appends `hl7pull.aspx` itself.
   - A self-signed Excelleris endpoint is not accepted. GoFetchRover allows
     `"root_cert_path": false`; here, put the endpoint's certificate in `ca_file` instead.
   - The OSCAR login (`username`, `password`, `pin`) is not needed for `flavour = oscar19`.
     Leave all three empty and the upload is session-less, exactly as Mule's was.
   - Mule never checked OSCAR's certificate, so the `https://localhost:8443` connector it
     used often carries a self-signed or long-expired one. Check with
     `curl -s -o /dev/null -w '%{http_code}\n' https://localhost:8443/oscar/index.jsp`; a
     `000` means it will not verify. Then set `pinned_cert_sha256` (see "An EMR whose
     certificate does not verify").
4. Run `--check-config`, then `--dry-run` against the same `base_url` GoFetchRover used,
   then one real pull against the LifeLabs test host if the site still has test
   credentials. A result file that GoFetchRover had already handed to Mule is answered
   with 409 by OSCAR; since this tool has no record of importing it, it is parked in
   `failed/` with an alert, to be checked once in the EMR inbox (Mule's import either
   succeeded, in which case delete the parked file, or failed, in which case see Operations).
5. Schedule the tool and remove the Rover cron, or the whole `rover` service from
   `docker-compose.yml`.

### Behaviour differences worth knowing

| GoFetchRover | This tool |
|---|---|
| Sends the Excelleris parameters as a POST body. | Sends them as a GET query, as the OSCAR shell script always did. Excelleris accepts both. |
| Queries with `Pending=Yes`. | Same. |
| Refuses the pull and sends a negative ack when `MessageCount` disagrees with the number of `Message` elements. | Same: the batch is refused with an alert and Excelleris keeps it pending, rather than acknowledging a message the header says is there but the body does not hold. |
| Writes the XML to `volumes/rover/xml/` and copies it to the Mule inbox; Mule uploads and moves it to `completedHL7dir`. | Writes once to `inbox/`, uploads directly, compresses into `done/`. |
| Positive ack after the copy to the Mule folder, before the upload. | Positive ack after the file is fsync'd locally, before the upload. Same ordering, same recovery: an unsent file is retried next run and a duplicate is a 409. |
| Error mail from Mule via SMTP. | Alert mail from the tool via sendmail, naming the failing step. |
| Runs as a container; secrets in `volumes/secrets`. | Runs as a service user; refuses root; refuses group- or world-readable secrets. |

## An EMR whose certificate does not verify

The tool verifies the EMR's certificate like any HTTPS client: a trusted issuer (the system
store, plus `[carlos] ca_file`), a validity period that includes today, and a name matching
the host in `base_url`. `ca_file` fixes only the first. An OSCAR reached on
`https://localhost:8443` with a certificate issued for `*.clinic.example`, or one that
expired years ago because the Mule bridge never noticed, fails the other two.

When the EMR runs on the same host as the tool, pin that certificate instead:

```sh
openssl s_client -connect localhost:8443 -servername localhost </dev/null 2>/dev/null \
  | openssl x509 -noout -fingerprint -sha256
```

```ini
[carlos]
base_url = https://localhost:8443/oscar
pinned_cert_sha256 = AB:CD:...:EF
```

What the pin does and does not do:

- The connection is still TLS 1.2 or better, and still encrypted.
- Exactly the certificate with that fingerprint is accepted. Its issuer, dates and names are
  not looked at, so expiry no longer stops uploads; nothing else about the EMR side changes.
- Any other certificate is refused during the TLS handshake, before a byte of the request is
  written; the run alerts and names the fingerprint the server presented.
- It is refused at startup for a `base_url` that is not `localhost`, `127.0.0.1` or `::1`.
  Without a hostname or CA check, a pin is only as safe as the route to the server, and
  loopback never leaves the machine. An EMR on another host needs a certificate that
  verifies, or `ca_file` for a private CA.
- When the EMR's certificate is replaced (a renewal, a new keystore), uploads stop with that
  alert until the new fingerprint is pasted in. Files wait in `inbox/` meanwhile.

Every run logs the pinned fingerprint at `INFO`, so the log shows the mode is in use.

## What the Mule bridge did, and what this tool does instead

Read from `hl7_file_management` (Bitbucket `oscaremr/hl7_file_management`, `Uploader.java`
and `mule-config*.xml`), so the comparison is against the actual bridge, not a guess.

| Mule bridge | This tool |
|---|---|
| Polled an incoming directory every second for `*.hl7` and `*.xml` dropped by any producer. | Pulls from Excelleris itself and drops the result in `inbox/`; anything else placed in `inbox/` as `*.xml` is uploaded on the next run too (renamed to a run-id name first, see Operations). One feed (one service key) per configuration file; run several configurations for several feeds. |
| Read the service name and both keys from `keyPair.key`. | Same file via `key_pair_file`, or the two keys separately. |
| Signed with MD5withRSA, encrypted with AES then RSA PKCS#1 v1.5, posted `importFile`, `key`, `signature`, `service` as multipart to `lab/newLabUpload.do`. | Identical envelope and fields. `use_http_response_code` is sent to OSCAR 19 as Mule sent it; not to CARLOS, whose default error page (`web.xml` `<error-page>` without a code, `errorpage.jsp`) turns the action's `sendError(200)` into a 500. Verified by tests that decrypt and verify exactly as the EMR does. |
| Never logged in. OSCAR 19 exempts the route from its login filter. | Same on `oscar19` when no credentials are configured. CARLOS requires a logged-in `_lab` session, so the tool logs in there. |
| Parsed `<outcome>` from the `uploadComplete.jsp` XML reply. | Same on CARLOS: the `<outcome>` document is the result. On OSCAR 19 the HTTP status is the result, and an `<outcome>` document is still honoured if a build returns one. A 200 that is neither is never archived as a success. |
| Moved files to `completed` or `error` directories, renamed with a timestamp; emailed on error. | `done/` (compressed, with retention) and `failed/`; alert email with the failing step. |
| Accepted any server certificate (`EasySSLProtocolSocketFactory`). | Verifies the server certificate; `ca_file` adds a private CA. On a loopback `base_url`, `pinned_cert_sha256` accepts the one certificate it names, so an EMR Mule reached despite an expired or wrong-name certificate still works without accepting any other. |
| 8 second connection timeout, no read timeout. | Configurable timeout on connect and read. |
| For MDS results, appended the audit text to a `CURHST.0` file. | Not implemented. MDS is a different lab feed; an Excelleris upload's audit is always `success`. |

## Replacing `ExcellerisDownload.sh` with `excelleris_pull.py`

If your cron job runs the script from a CARLOS checkout, switch it before updating
that checkout. A separate copy of the script will stay in place after an upgrade.

1. Configure `pull.conf` using the mapping below and run `--check-config`.
2. Disable the old cron job and let any running pull finish. Check that Mule has
   delivered the queued results and resolve any failed uploads.
3. Run `--dry-run` as the service user. Once it succeeds, schedule `excelleris_pull.py`
   in the old cron slot. Run only one downloader for each Excelleris account.

The Excelleris requests follow the same sequence for both `[carlos] flavour` settings.

- The same four `GET`s in the same order, with the same query strings byte for byte
  (parameter names and order included): `Page=Login&Mode=Silent&UserID=…&Password=…`,
  `Page=HL7&Query=NewRequests&Pending=Yes`, `Page=HL7&ACK=Positive|Negative`, `Logout=Yes`.
- The same request headers: `Host`, `Accept: */*` (curl's default), and the session cookie
  Excelleris set at login. The tool's HTTP library adds two transport
  headers curl does not send, `Accept-Encoding: identity` and `Connection: close`; they
  govern compression and connection reuse only. curl negotiates HTTP/2 where a server offers
  it; the tool always speaks HTTP/1.1.
- The same client certificate from the same PFX, with server verification on.
- The same acknowledgment rule: positive only when the pull holds at least one `<Message>`
  (the script tested the first line for `<Message `; the tool parses the document), negative
  otherwise, including after a failed download; `ReturnCode="0"` accepted. Two differences: a
  `MessageCount` that disagrees with the number of `<Message>` elements is refused with a
  negative acknowledgment and an alert (the script never looked at the count; the Mule bridge
  refused it too), and an acknowledgment reply that is neither form (a maintenance page, say)
  is an alert here, where the script only logged it. The exception is the negative
  acknowledgment that closes an empty pull, the normal quiet run: nothing was delivered, so
  an empty reply (what the Ontario test host sends) is logged at `INFO` and any other odd
  reply as a `WARNING`, without failing the run.
- One difference by design: a password is URL-encoded. The script sent it raw, which broke
  on `&`, `+`, `%`, `#` and spaces. For any other password the bytes are identical.
- One difference by design: the User-Agent. The script's string carries a literal backslash
  before every slash (`Mozilla\/5.0 (...) Gecko\/20100101 Firefox\/32.0`: bash keeps `\/`
  verbatim inside double quotes), which is not the format Excelleris requires. The tool sends
  the clean format with its own version (see `product` above).
- Redirects: followed, as with the script's `curl -L`, to any `https://` destination, with
  the cookie jar deciding per destination which cookies go along, and with the method and
  body kept (a redirected POST is re-sent as a POST). A `Location` pointing at plain
  `http://` is refused as a transport failure, since Excelleris requires TLS 1.2 or better
  on every hop: the run alerts and the next run retries; when it happens on the pull itself
  (after login) a negative acknowledgment is sent first, so Excelleris re-delivers.

### Excelleris EMR interface requirements

Excelleris' notes for EMR clients, and where the tool meets each:

| Requirement | How the tool meets it |
|---|---|
| URLs and DNS names are not hard-coded; updatable in configuration | `[excelleris] url` and `[carlos] base_url` are required settings with no default in the code. |
| TLS 1.2 or better | Every TLS context the tool builds pins TLS 1.2 as the minimum, the client-certificate one included; server verification is never disabled. |
| Send back all cookies the server issues | One cookie jar per Excelleris session; every cookie set by the server or an appliance in front of it is returned on the following requests under normal cookie rules. |
| Follow all redirects; a redirected POST is re-sent as a POST | Followed to any `https://` destination with the original method and body (the four Excelleris operations are GETs, so a POST redirect only arises if that ever changes). Plain `http://` targets are refused, per the TLS requirement. |
| User-Agent `Mozilla/5.0 (Windows NT 6.2; [ApplicationName]; [VersionID]) Gecko/20100101 Firefox/32.0` | Sent in exactly that format with `CARLOS` (or `OSCAR19`) and the tool's version; `[excelleris] user_agent` overrides it for a site conformance-tested under another string. |

`CurlWireParityTest` compares the four requests from curl and the Python tool against
the same local TLS server. It checks the request lines, cookies and headers.

On the host side: the same `YYYYMMDD-HHMMSS.xml` file names, the same `xz` compression of
the kept copy (the script ran `xz` on its own copy and on Mule's done directory; the tool
compresses into `done/`), one run at a time under a lock, an email on failure. What the
script handed to Mule, the tool uploads itself.

| `ExcellerisDownload.sh` flag | `excelleris_pull.py` |
|---|---|
| `-s` (suppress the Mule hand-off) | `--no-upload` |
| `-a` (go on to the Mule hand-off even when nothing was pulled) | Every run already uploads whatever is in `inbox/` before and after the pull; `--upload-only` does only that, without a pull. |
| `-v` | `-v` / `--verbose` |
| `-h` | `--help` |

| `config_inc.txt` | `pull.conf` |
|---|---|
| `CONTEXT` | `[excelleris] context` |
| `USERNAME`, `PASSWORD` | `[excelleris] user_id`, `password` |
| `PFX`, `CERT_PASS` | `[excelleris] pfx_file` (full path now), `pfx_password` |
| `HL7URLPATH` | `[excelleris] url` |
| `MULE_HOME`, `MULE_HL7PATH`, `MULE_ERRORS`, `MULE_DONE`, `MULE_LOG`, `SLEEP` | Gone. Results go directly to the EMR. |
| `LOG_FILE` | `[paths] log_file` |
| `EMAIL` | `[alerts] email` |
| (none) | `[carlos]` section: the EMR login and keys the Mule bridge used to hold in its own configuration. |

Deliberate changes from the shell script:

- Runs as a service user and refuses root.
- Config file must be mode 0600; a world-readable config is rejected instead of sourced.
- Credentials never appear on a command line or in a URL that is logged.
- Result files are private (0700 directories, 0600 files) and are purged on a schedule.
- Every network call has a timeout.
- Every error path alerts. The shell script's `set -e` silently killed most of its own error
  handling, including the email.

## Moving a site from OSCAR 19 to CARLOS

A site that runs the tool against OSCAR 19 keeps the same installation when the EMR
changes. What carries over and what changes in `pull.conf`:

| Item | On the move |
|---|---|
| `[excelleris]` (credentials, certificate, `url`, `product` / `user_agent`, `timeout_seconds`) | Unchanged. The header Excelleris sees is the same before and after. |
| `[carlos] flavour` | `oscar19` → `carlos`. |
| `[carlos] base_url` | The CARLOS context path. |
| `[carlos] username`, `password`, `pin` | Required on CARLOS: a provider login with `_lab` write access, no MFA, one facility, no pending password reset. |
| `[carlos] service`, `key_pair_file` or the two keys | Unchanged when the database was imported with `carlos-ctl`: the OSCAR 19 import copies the `publicKeys` and `oscarKeys` tables (both are listed as copied in `debian/assets/o19-manifest/o19_preflight.json`), so the service name, the client private key and the server public key stay valid. A CARLOS set up with a fresh database needs a new key from its Key Manager instead. |
| `[paths] state_dir`, `log_file`, `[alerts]` | Unchanged. Files still in `inbox/` at the switch are uploaded to CARLOS by the next run; `done/` keeps its retention. |

Run `--check-config` after editing, then `--dry-run` to prove the CARLOS login and CSRF
token before the first scheduled run.

## Security notes

- Excelleris mandates credentials in the query string of a GET. That is their protocol. The
  URL is built in memory, sent over mutual TLS, and never written to this tool's logs or
  error messages. Logging by Excelleris or a TLS-intercepting proxy is outside this guarantee.
- The PFX, or the PEM pair, is combined into one PEM in a private temporary directory,
  because Python's `ssl` module can only load a client certificate from a file. The file is
  0600, exists only until the TLS context has read it (before the first connection is made),
  and is also deleted in a `finally` should the run fail before that point.
- The upload envelope (AES-128-ECB payload, RSA PKCS#1 v1.5 wrapped key, MD5withRSA
  signature) is the legacy format the EMR's `SignedLabMessage` decrypts. It is kept in one
  class, `LabUploadEnvelope`, so it can be swapped when CARLOS issue #3413 lands a modern
  format.
- Server certificates are always verified. `ca_file` adds a trust anchor. The one exception
  is `[carlos] pinned_cert_sha256`, which replaces verification with an exact SHA-256 match
  and is only accepted for an EMR on loopback; nothing disables verification outright.

## Testing

The tests need `python3-cryptography` and no network. They start two local HTTPS servers that
impersonate Excelleris (client certificate required) and the EMR (both flavours), and drive
the real transport, TLS, certificate handling and cryptography through them.

```sh
python3 -m unittest release/test_excelleris_pull.py -v
```

They are not part of the repository's CI, which does not discover tests under `release/`.
`CurlWireParityTest` also needs `curl` on the machine running the tests and is skipped
without it.

## Known limits

- The EMR stand-ins in the tests encode the CARLOS and OSCAR 19 contracts as read from their
  source. A `--dry-run` against a real dev instance is the gate before production.
- CARLOS refuses multipart uploads above 50 MiB (`MultipartParts.MAX_BODY_BYTES`); OSCAR 19 above
  100 MiB (`maxFileSize` on its Struts controller). A pull that would exceed the limit of the
  configured flavour is still acknowledged (it is safe on disk, and a negative acknowledgment
  would re-deliver the same oversized batch every run), but it is never sent: it goes straight
  to `failed/` with an alert. Split the `<HL7Messages>` document at `<Message>` boundaries into
  smaller documents and upload them through the EMR's upload page; neither EMR's Excelleris
  handler reads the `MessageCount` attribute.
- `release/` is gitignored in this repository. New files there must be added with
  `git add -f`.
