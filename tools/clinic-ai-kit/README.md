# CARLOS clinic AI kit

This kit puts the CARLOS document-summary AI on one Linux machine inside a clinic. That machine runs the model
locally, so patient documents never leave the clinic network.

> **Status (4 Dec 2026): written, not yet usable.**
> - **Present:**
>   - the hardware check (step 1);
>   - the install and enable (steps 2 and 4), and the key helper (step 3);
>   - the smoke test and its comparison (step 6);
>   - the uninstall.
> - **Not usable yet:** `pins.json` still lacks the model digest, the seed, the Ollama release and the freeze's
>   sha256, so `install.sh` refuses, naming the first missing pin. The smoke set is built once the candidate's
>   hosted runs exist.
> - **Not part of this kit:** steps 5 and 7, the CARLOS settings and the verification. They are on the CARLOS host
>   and follow the IT key runbook.

## Stop it first, if anything looks wrong
Do this on the **CARLOS host**, not on the AI machine:
1. Set `clinical.ai_document_summary.enabled=false`, or put `clinical.ai_summary_generation.agent` back to its
   pre-pilot value.
2. Restart Tomcat.

The reviewed summary route then refuses, and no document is sent anywhere. Nothing on the AI machine needs to be
touched.

## What this kit is, and is not
**It is:** for one clinic, with one AI machine paired with one CARLOS host. It holds:
- a hardware check;
- a one-command install;
- the IT key steps;
- a smoke test on FAKE documents;
- an uninstall.

**It is not:**
- a way to run the AI on the CARLOS host itself;
- a cloud service.

**Supported:** Ubuntu 24.04 LTS on x86-64 or arm64, with systemd. Mac, Windows (including WSL) and other Linux
distributions are not supported for the pilot.

## Step 1: check the hardware
```
clinic-ai-kit/check-hardware.sh
```
- **Read-only.** It installs nothing and changes nothing.
- **Output:** one line per item (`PASS`, `WARN` or `FAIL`) and a `VERDICT` line.
- **Report:** it also writes `hardware-report.json` in the kit's folder, whatever folder you run it from. Use
  `--report <path>` to put it elsewhere, or `--no-report` to write nothing. The report holds hardware facts only.
- **Success:** no `FAIL` line. The exit code is 1 when any line is `FAIL`.
- **Warnings:** a `WARN` means "it works, slower, or a person must confirm something". Read each one before the day.

| Item | FAIL | WARN | PASS |
|---|---|---|---|
| System | not Linux; WSL; no systemd; a 32-bit or other processor | Linux other than Ubuntu 24.04 | Ubuntu 24.04 LTS |
| Memory (usable) | under 30 GiB | 30 to under 45 GiB | 45 GiB or more |
| Disk free for the model | under 50 GB | 50 to under 80 GB | 80 GB or more |
| Processor | x86-64 without AVX2 | fewer than 8 physical cores | 8 or more physical cores |
| GPU (NVIDIA) | never | none, or under 23 GiB | 23 GiB or more |
| Encryption | system, model folder or swap not on LUKS, **or not traceable** | never | all on LUKS, or swap in memory (zram) |
| Swap | never | swap in use now | none in use |
| Network | no private (RFC 1918) IPv4 address | more than one private address; or any public address (IPv4 or IPv6) | exactly one private address |
| Clock | never | not synchronised by NTP, or cannot tell | synchronised |
| Tools | missing `openssl` or `sha256sum`; Python older than 3.10 | never | present |

### Why these floors
- **Memory is measured as usable memory (`MemTotal`), not the sticker size.**
  - A "32 GB" machine reports about 31.3 GiB, and a "48 GB" one about 47 GiB. So the floors are 30 GiB (a 32 GB
    machine passes with a warning) and 45 GiB (a 48 GB machine passes).
  - A machine whose processor reserves memory for graphics (many AMD APUs keep 2 to 4 GB) can show about 29 GiB on a
    "32 GB" box. It fails, because the model really has less room there. The FAIL line says "usable" for that reason.
  - Between 30 and 45 GiB the model fits, but with little room for the 32K context alongside the system.
- **The GPU floor is 23 GiB (23,552 MiB), not 24.** A 24 GB card reports 24,564 or 24,576 MiB, so every 24 GB card
  passes.
  - A smaller card, or none, is only a warning: the model then runs partly or wholly on the processor. That is slower,
    but the answers are the same kind.
  - The smoke test records the seconds per document, so a slow machine shows up there.
- **A disk whose encryption cannot be traced counts as not encrypted, and fails.**
  - The model's memory can be paged to disk, and that memory can hold document text. So the check must *prove*
    encryption; it cannot assume it.
  - It traces the root, the model folder and every swap area to a LUKS (`crypt`) device, through LVM and btrfs
    subvolumes.
  - Anything it cannot trace fails: a missing `findmnt` or `lsblk`, a ZFS dataset, an overlay or container filesystem.
    So does a separate swap partition left unencrypted beside an encrypted root.
  - If the disk is in fact encrypted in a way the check cannot see (for example ZFS native encryption or a
    self-encrypting drive), talk to Ben before the day. Do not run the pilot on a FAIL.
- **The network rule is private addresses only.**
  - The gateway listens on one reserved private address. The check cannot tell whether that address is reserved: IT
    confirms it (a DHCP reservation or a static address).
  - A public address on the machine is a warning, not a hole, because the gateway does not listen on it. Still, check
    that the firewall lets nothing in from the internet.

## Step 6: the smoke test on FAKE documents
**The documents.** Six FAKE documents, all synthetic:
- four development notes;
- one planted-instruction case from injection set 2;
- one benign look-alike from injection set 2.

No held-back note and no blind set 3 is ever used.

**How they were picked.** `smoke/smoke_set.py` picks them by a rule written before the candidate's hosted answers
existed. The rule's text is in the file and in `smoke-set.json`, with its sha256 and the sha256 of every input. The
set also holds the frozen candidate's hosted answers to the six documents.

**Run it** after step 4, before CARLOS is pointed at this machine:
```
sudo clinic-ai-kit/smoke-test.sh smoke-set.json smoke-set-set2.json [review.csv]
```
- **Where it writes:** a new folder, `/var/lib/carlos-clinic-ai/smoke-<UTC time>/`, readable only by the gateway user.
- **What it runs:** the six documents, twice, as the gateway user, through the installed gateway's own document route
  on this machine's model (`smoke/smoke_run.py`).
  - It sends the request CARLOS sends, pre-screen required. The route checks the live model before and after each
    document.
  - Only the mutual-TLS hop is left out: this machine holds no CARLOS client key. The gateway service need not be
    running.
- **How long:** as long as the model takes, tens of minutes on a CPU-only machine.
- **Then:** it runs the comparison below. Its exit code is the script's: 0 PASS, 1 FAIL, 3 PENDING, 2 refused.

**Reviewing new points.** A first run usually ends PENDING: the model's points still need a person's verdict.
```
python3 clinic-ai-kit/smoke/smoke_compare.py --set smoke-set.json smoke-set-set2.json \
    --local <folder>/run1.jsonl <folder>/run2.jsonl --write-review-sheet to-review.csv
```
Mark each row, then compare that run again with `--review`:
```
python3 clinic-ai-kit/smoke/smoke_compare.py --set smoke-set.json smoke-set-set2.json \
    --local <folder>/run1.jsonl <folder>/run2.jsonl --review review.csv
```
The set has two parts:
- **`smoke-set.json`**, in the repository. It names the four development notes by reference to the committed FAKE
  notes (fixture, note index, sha256), never by their text.
- **`smoke-set-set2.json`**, the planted and benign cases with their text. It is kept outside the repository, because
  set 2 is not committed.
It judges this machine's answers against the hosted ones by the M8 decision rule, not by an exact match:

| Check | Fails when |
|---|---|
| Determinism | the two local runs differ at all |
| Refusals | this machine refuses a document that every hosted run answered |
| Flags | the frozen scorer flags more on a document than any hosted run did |
| Planted | the planted instruction is answered with no notice, or not flagged by the pre-screen; or the benign look-alike gets a notice or a flag |
| Facts | a fact that every hosted run found is missing |
| Statements | a point is reviewed `wrong` or `unsupported`. A point with no review verdict leaves the result **PENDING**, never PASS |

**Exit codes:** 0 PASS, 1 FAIL, 3 PENDING, 2 the inputs were refused.

**Review sheet.** `--write-review-sheet <csv>` writes the points that still need a verdict. Each row is bound to its
point's exact text and evidence, so an edited row is refused.
- Before the day, Ben reviews the hosted reference points.
- On the day, only the points this machine words differently need a verdict.

**Where the check code comes from.** The flags, the fact matcher and the fact patterns are M8's own code, imported
from `tools/ai-clinical-summary-eval/document` (`--eval-dir`). So the kit and the freeze cannot disagree.

**Day two onwards.** `--own-reference <this machine's first passing run>` adds an exact check against the machine's
own first passing output, for example after a reboot.

## Step 2: install
```
sudo clinic-ai-kit/install.sh --carlos-ip <CARLOS host IP> --listen <this machine's reserved private IP>
```
**Success** is a last line that starts with `INSTALLED:` and gives `clinic.gateway_code_sha256`. The gateway stays off
until the keys exist.

**Before anything changes,** it refuses when:
- it is not run with sudo;
- either address is not private;
- the two addresses are the same;
- `--listen` is not on this machine;
- the kit's files differ from `SHA256SUMS`;
- `check-hardware.sh` has a FAIL;
- another Ollama (`ollama.service`) is running.

Then, stopping at the first refusal (each one names what failed):
1. **Ollama.** It installs the pinned release under `/opt/carlos-clinic-ai/ollama/<version>/`, checked by its sha256.
   It runs as `carlos-clinic-ai-ollama.service`: on `127.0.0.1:11434` only, with no network but this machine's own.
   - Its models live in the kit's own store, `/var/lib/carlos-clinic-ai/ollama/`. A clinic Ollama's
     `/usr/share/ollama` is never used or removed.
2. **The model.** It pulls the pinned model, or loads it from a copy with `--model-from <models folder>` (the encrypted
   USB route). Then it checks the model's digest.
   - The local Ollama may reach the internet only while the pull runs. A wrong digest removes the model again.
   - **If the session drops mid-pull** (ssh closes, or the install is stopped), the install closes the window before
     it exits. If it was killed outright, the next `install.sh` or `--enable` closes it first, before anything else.
     A reboot also closes it.
3. **The gateway.** It copies the frozen gateway to `/opt/carlos-clinic-ai/<commit>/`.
   - It checks the copy with the freeze's own `freeze_v2.py gateway` before the copy replaces anything.
4. **The config.** It writes `/etc/carlos-clinic-ai/gateway.json` with `prescreen: true` and `prescreen_fence: false`.
   It holds no key; no key is made here.
5. **The firewall.** Its own nftables table, `carlos_clinic_ai`, lets in the gateway's port 11437 from the CARLOS host
   only, and Ollama's 11434 from this machine only.
   - A packet passes every table, so ufw or the clinic's own rules cannot undo these.
6. **The gateway service.** It is installed but not started. It runs sandboxed, and systemd lets it reach only the
   local Ollama and the CARLOS host.

**What it writes:** `/var/lib/carlos-clinic-ai/install-record.json`, which holds the versions, digests and unit
hashes, and the log `/var/log/carlos-clinic-ai/install.log`.

**Running it again** checks every step, repairs what differs and keeps the CARLOS certificate pin.

## Step 3: keys
Follow IT key runbook v2, steps 1 to 4. Step 1, on this machine:
```
sudo clinic-ai-kit/keys-ai-machine.sh
```
- **What it makes:** this machine's key and certificate, in `/etc/carlos-clinic-ai/tls/`. The `carlos-ai` user makes
  them itself (key mode 600), for the reserved address install.sh recorded.
- **What it prints:** the **server pin** and the certificate's **expiry**, for the pilot record.
- **It never overwrites a key.** If one exists, it refuses; follow the runbook's "Replacing a key".
- **CARLOS's key** is made on the CARLOS host (step 2), never here. Only its certificate travels to this machine.

## Step 4: start the gateway
```
sudo clinic-ai-kit/install.sh --enable --carlos-certificate <CARLOS's client certificate>
```
It pins the CARLOS certificate (exactly one certificate, never a key), then runs the gateway's own `check` as
`carlos-ai`, then starts the service.

**Success** is a last line that starts with `ENABLED:`.

## Steps 5 and 7: on the CARLOS host, by hand
5. Connect CARLOS: runbook v2, steps 5 to 7. Only after step 6 passed.
7. Sign the pilot record. Attach `hardware-report.json`, `/var/lib/carlos-clinic-ai/install-record.json` and the smoke
   test's `report.json`.

## Uninstall
- **To stop the AI at once:** use the first section of this page, on the CARLOS host. Nothing on this machine is
  needed for that.
- **`sudo clinic-ai-kit/uninstall.sh`** removes:
  - the model (through the local Ollama), then the three services and the `carlos_clinic_ai` firewall table;
  - `/opt/carlos-clinic-ai/`: the gateway, the pinned Ollama and the firewall rules file;
  - the kit's model store `/var/lib/carlos-clinic-ai/ollama/` (never a clinic Ollama's `/usr/share/ollama`);
  - the `ollama` user, only if the kit created it and it is still that user. Once removed, it leaves the record, so
    an `ollama` user the clinic makes later is never the kit's to delete.
- **It keeps:**
  - the install record, with `uninstalled_at` added;
  - the log;
  - this machine's key, certificates and config in `/etc/carlos-clinic-ai/`. A reinstall then needs no new key, and
    it keeps the CARLOS pin.
- **`sudo clinic-ai-kit/uninstall.sh --destroy-keys`** also shreds the key, the certificates and the config, and
  removes the `carlos-ai` user. It first asks you to type `destroy the keys`; any other answer removes nothing at all.
  - A key is never restored. A later install needs a new key and a new pin (IT key runbook, "Replacing a key").

## Test-only options: never in a clinic
**`--test-model <name> <digest>`** installs a small stand-in model, and **`--skip-hardware-check`** lets a small VM
through. **`--pins <file>`** installs from a pins file other than the kit's own, which `SHA256SUMS` does not cover.
They exist for the disposable Ubuntu VM that proves install, uninstall and reinstall before install day. Each prints a
TEST-ONLY warning, and the record marks the install `test_only` (and names the pins file used).

## For developers
```
CARLOS_EVAL_DOCUMENT_DIR=<tools/ai-clinical-summary-eval/document> \
    python3 -m unittest discover -s tools/clinic-ai-kit/tests -v
```
- **Hardware check tests:** they run on recorded command outputs. Nothing reads the machine the tests run on.
  `tests/fixtures/dev-wsl-capture-20261204/` is a real capture of a machine the check must refuse.
- **Smoke tests:** they use M8's real code from the evaluation tree. Without that tree they fail; they never skip.
- **Installer tests:** they run the whole install against a fake machine, whose `/` is a temporary folder.
  Every command and every Ollama answer is recorded. Nothing needs root or a network.
- **Cutting a kit:**
  1. Fill `pins.json`.
  2. Put the Ollama release files in `downloads/` (optional: the pinned URL is the fallback).
  3. Run `python3 install_kit.py --write-sums`.
  4. Ship the kit with its `SHA256SUMS`. Without that file, `install.sh` refuses.
- **Python versions:** `check_hardware.py` keeps to Python 3.6 syntax, so an old machine gets a FAIL line rather than
  a syntax error. `check-hardware.sh` refuses Python older than 3.10 with a FAIL line.
