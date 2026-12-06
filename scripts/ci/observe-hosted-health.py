# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Classify native health output by public CLI source line on a disposable lifecycle runner."""
import ast
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import sys
import time

def classify(source, output):
    messages = []
    for node in ast.walk(ast.parse(source)):
        if not isinstance(node, ast.Call) or not isinstance(node.func, ast.Name) or node.func.id != "_bad":
            continue
        arg = node.args[0]
        if isinstance(arg, ast.Constant):
            pattern = re.escape(arg.value)
        elif isinstance(arg, ast.JoinedStr):
            pattern = "".join(re.escape(part.value) if isinstance(part, ast.Constant) else ".*?"
                              for part in arg.values)
        else:
            continue
        messages.append((node.lineno, re.compile(pattern)))
    clean = re.sub(r"\x1b\[[0-9;]*m", "", output)
    failed = re.findall(r"^  FAIL\s+(.+)$", clean, re.MULTILINE)
    matches = [[line for line, pattern in messages if pattern.fullmatch(message)] for message in failed]
    return {"failedChecks": len(failed), "unmatched": sum(not hits for hits in matches),
            "sourceLines": sorted({line for hits in matches for line in hits}),
            "validatorSha256": hashlib.sha256(source.encode()).hexdigest()}

def inside():
    # Keep an already-open descriptor until the real check completes. The shell
    # owns and deletes its temporary output. No check is rerun or intercepted.
    limit = time.monotonic() + 60 * 65
    handle = None
    while time.monotonic() < limit:
        if handle is None:
            for p in Path("/tmp").glob("deb-upgrade-check.*"):
                if not re.fullmatch(r"deb-upgrade-check\.[a-zA-Z0-9]{6}", p.name):
                    continue
                try:
                    fd = os.open(p, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
                except FileNotFoundError:
                    continue
                info = os.fstat(fd)
                if stat.S_ISREG(info.st_mode) and info.st_uid == 0 and info.st_mode & 0o077 == 0:
                    handle = os.fdopen(fd, "rb")
                    break
                os.close(fd)
        if handle is not None:
            handle.seek(0)
            output = handle.read(262145)
            if len(output) > 262144:
                raise ValueError("Native health report is too large")
            text = output.decode(errors="replace")
            if "check(s) failed." in text or "All checks passed." in text:
                source = Path("/usr/lib/carlos-ctl/carlos_ctl/validate.py").read_text()
                print(json.dumps(classify(source, text)), flush=True)
                return
        time.sleep(0.25)
    raise RuntimeError("The check did not finish")

def host():
    temp = Path(os.environ["RUNNER_TEMP"])
    cell = temp / "lifecycle-private" / "evidence" / os.environ["ROLE"] / "container.json"
    limit = time.monotonic() + 30 * 60
    while time.monotonic() < limit:
        if cell.is_file():
            record = json.loads(cell.read_text())
            name = record["name"]
            if not re.fullmatch(r"carlos-5700-lifecycle-[0-9a-f]{16}", name):
                raise ValueError("Invalid disposable instance")
            inspected = subprocess.run(["docker", "inspect", "-f", "{{.State.Running}} {{.Image}}", name],
                                       capture_output=True, text=True, timeout=10)
            if inspected.returncode == 0 and inspected.stdout.strip() == "true " + record["image"]:
                break
        time.sleep(0.5)
    else:
        raise RuntimeError("The identified disposable instance did not start")
    with Path(__file__).open() as source:
        observed = subprocess.run(["docker", "exec", "-i", name, "python3", "-", "inside"],
                                  stdin=source, capture_output=True, text=True, timeout=65*60+15)
    if observed.returncode:
        raise RuntimeError("The native health report could not be classified")
    summary = json.loads(observed.stdout)
    if set(summary) != {"failedChecks", "unmatched", "sourceLines", "validatorSha256"}:
        raise ValueError("Invalid public health summary")
    (temp / "lifecycle-private" / "health-source-lines.json").write_text(json.dumps(summary))

if __name__ == "__main__":
    inside() if sys.argv[1:] == ["inside"] else host()
