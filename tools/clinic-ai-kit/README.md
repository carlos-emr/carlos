# CARLOS clinic AI kit

This kit puts the CARLOS document-summary AI on one Linux machine inside a clinic. That machine runs the model
locally, so patient documents never leave the clinic network.

> **Status (4 Dec 2026): partly written.**
> - **Present:** the hardware check (step 1) and the smoke-test comparison (step 6).
> - **Not written yet:** the install, the key steps, the uninstall and `smoke-test.sh`. That script runs the FAKE
>   documents through this machine's gateway. The steps that use these parts are marked *(not yet written)*.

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

**Run the comparison** after this machine has answered every document twice:
```
python3 clinic-ai-kit/smoke/smoke_compare.py --set smoke-set.json --local run1.jsonl run2.jsonl --review review.csv
```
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

## Steps 2 to 5 and 7 *(not yet written)*
2. Install: `install.sh`, with a reserved private `--listen` address and the CARLOS host's IP.
3. Keys: IT key runbook v2, steps 1 to 4. CARLOS's key is made on the CARLOS host. Only certificates travel.
4. Start the gateway.
5. Connect CARLOS: runbook v2, steps 5 to 7.
7. Sign the pilot record, attaching `hardware-report.json`, the install record and the smoke-test report.

## For developers
```
CARLOS_EVAL_DOCUMENT_DIR=<tools/ai-clinical-summary-eval/document> \
    python3 -m unittest discover -s tools/clinic-ai-kit/tests -v
```
- **Hardware check tests:** they run on recorded command outputs. Nothing reads the machine the tests run on.
  `tests/fixtures/dev-wsl-capture-20261204/` is a real capture of a machine the check must refuse.
- **Smoke tests:** they use M8's real code from the evaluation tree. Without that tree they fail; they never skip.
- **Python versions:** `check_hardware.py` keeps to Python 3.6 syntax, so an old machine gets a FAIL line rather than
  a syntax error. `check-hardware.sh` refuses Python older than 3.10 with a FAIL line.
