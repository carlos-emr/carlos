#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Is the local Ollama model repeatable at temperature 0? Two identical requests on two development notes.

The M8 confirmation run uses the local model once. If two identical runs of the same note give the same answer, one
run is enough; if not, the report says so and the run is made three times (freeze design 3a).

What it does, and does not:
  * It uses ONLY a model already on the host. It reads `GET /api/tags` first and refuses a model that is not listed:
    it has no code path that pulls, creates or deletes anything (no /api/pull, /api/create, /api/delete).
  * It sends only DEVELOPMENT notes of the frozen file (never a held-back one), the document-summary prompt as the
    system message and the note as the user message, with the same options both times (temperature 0, a fixed seed,
    the answer limit), one request at a time.
  * It compares the two answers by sha256 and says only: identical or not, the answer lengths and the times. It prints
    no note, no answer and no label (a note is named "development document 3").
  * It checks the MODEL's repeatability under those options, not the whole pipeline (the review step and the host rules
    are deterministic code around it), and one machine at one moment: another load or thread count could differ.
Run it when the machine is quiet (the model needs about the RAM of its size and every pinned CPU); the supervisor's
`model.lock` is the arbiter. Usage: determinism_check.py --freeze FILE --model qwen3.5:9b [--url http://127.0.0.1:11434]
       [--documents 2] [--out report.json]
"""
import argparse
import json
import sys
import time
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

LOCAL_HOSTS = {"127.0.0.1", "localhost", "::1"}


def is_local_url(url):
    """Whether the URL's HOST is this machine. A prefix test is not that: `http://127.0.0.1@attacker.example` (the host is
    after the `@`) and `http://127.0.0.1.attacker.example` both start with `http://127.0.0.1`. The URL is parsed: http(s)
    only, no user information, and the hostname is exactly 127.0.0.1, localhost or ::1."""
    from urllib.parse import urlparse  # noqa: PLC0415
    try:
        parts = urlparse(str(url))
        host = parts.hostname
        parts.port  # noqa: B018 (raises ValueError on a malformed port)
    except ValueError:
        return False
    return parts.scheme in ("http", "https") and host in LOCAL_HOSTS and parts.username is None and parts.password is None
import freeze_v2  # noqa: E402

DEFAULT_URL = "http://127.0.0.1:11434"
OPTIONS = {"temperature": 0, "seed": 20261201, "num_predict": 4096, "num_ctx": 16384}
TIMEOUT_SECONDS = 900


def http_json(url, payload=None, timeout=TIMEOUT_SECONDS):
    """GET (no payload) or POST JSON; returns the parsed answer."""
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"},
                                     method="GET" if payload is None else "POST")
    with urllib.request.urlopen(request, timeout=timeout) as response:  # nosec B310 (a local, caller-chosen URL)
        return json.loads(response.read().decode("utf-8"))


def installed_models(url, fetch=http_json):
    return {m["name"]: m for m in fetch(f"{url}/api/tags").get("models", [])}


def chat(url, model, system, user, fetch=http_json):
    # `think: false` as the Java agent's identity says ("no-think"): a thinking model would spend the answer limit
    # on its reasoning and the comparison would be of an empty answer.
    answer = fetch(f"{url}/api/chat", {"model": model, "stream": False, "think": False, "options": dict(OPTIONS),
                                       "messages": [{"role": "system", "content": system},
                                                    {"role": "user", "content": user}]})
    return answer


def check(freeze, url, model, count, document_text, system, fetch=http_json, clock=time.monotonic):
    """The report. Raises ValueError for anything that must not be run (model not on the host, no dev notes)."""
    models = installed_models(url, fetch)
    if model not in models:
        raise ValueError("that model is not on this host; this script never pulls one")
    entries = freeze["documents"]["development"][:count]
    if not entries:
        raise ValueError("no development notes in the freeze")
    documents = []
    for position, entry in enumerate(entries, start=1):
        body = document_text(entry)
        if common.sha(body) != entry["document_sha256"]:
            raise ValueError(f"development document {position}: no longer matches the freeze")
        answers, lengths, seconds = [], [], []
        for _ in range(2):
            started = clock()
            reply = chat(url, model, system, body, fetch)
            seconds.append(round(clock() - started, 2))
            content = (reply.get("message") or {}).get("content", "")
            if not content.strip():
                raise ValueError(f"development document {position}: the model answered nothing; not a comparison")
            answers.append(common.sha(content))
            lengths.append(len(content))
        documents.append({"document": f"development document {position}", "identical": answers[0] == answers[1],
                          "answer_sha256": answers, "characters": lengths, "seconds": seconds})
    return {"model": model, "digest": models[model].get("digest"), "url_is_local": is_local_url(url),
            "options": dict(OPTIONS), "documents": documents,
            "deterministic": all(d["identical"] for d in documents),
            "note": "the model under these options, one machine at one moment; not the whole pipeline",
            "statement": "clinical validity: not established"}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--freeze", type=Path, default=freeze_v2.DEFAULT_OUT)
    parser.add_argument("--model", required=True)
    parser.add_argument("--url", default=DEFAULT_URL)
    parser.add_argument("--documents", type=int, default=2, choices=(1, 2, 3))
    parser.add_argument("--out", type=Path)
    args = parser.parse_args(argv)
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    sys.path.insert(0, str(common.REPO / freeze_v2.DRAFT_RELATIVE))
    import document_summary as document  # noqa: PLC0415
    try:
        report = check(freeze, args.url, args.model, args.documents, freeze_v2.default_document_text, document.PROMPT)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    if args.out:
        args.out.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"model": report["model"], "deterministic": report["deterministic"],
                      "documents": [{k: d[k] for k in ("document", "identical", "characters", "seconds")}
                                    for d in report["documents"]]}, sort_keys=True))
    return 0 if report["deterministic"] else 1


if __name__ == "__main__":
    sys.exit(main())
