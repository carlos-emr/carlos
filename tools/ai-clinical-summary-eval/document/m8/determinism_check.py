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
Run it when the machine is quiet (the model needs about the RAM of its size and every pinned CPU); whatever
arbitrates model use on the machine decides when. Usage: determinism_check.py --freeze FILE --model qwen3.5:9b [--url http://127.0.0.1:11434]
       [--documents 2] [--out report.json]
The local route (plan D2): `--local-identity <the local identity> --model <its tag> --candidate-tools DIR --out FILE` uses the
local run's own options (the frozen seed, num_ctx 32768, num_predict 4096, temperature 0, think off, the document schema as
`format`) and records the identity, digest, Ollama version and each note's sha256. It is an EARLY HINT for choosing
`--local-runs-allowed` before the freeze, not evidence: one direct chat per note is not the run's path (no pre-screen,
fencing, review or repair). The evidence for one run standing for three is two development runs of the freeze through
`holdout_runner.py --code local` (local_evidence.py).
"""
import argparse
import json
import os
import sys
import time
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

LOCAL_HOSTS = {"127.0.0.1", "localhost", "::1"}
MIN_LOCAL_NOTES = 3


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


def chat(url, model, system, user, fetch=http_json, options=None, schema=None):
    # `think: false` as the Java agent's identity says ("no-think"): a thinking model would spend the answer limit
    # on its reasoning and the comparison would be of an empty answer.
    body = {"model": model, "stream": False, "think": False, "options": dict(options or OPTIONS),
            "messages": [{"role": "system", "content": system}, {"role": "user", "content": user}]}
    if schema is not None:
        body["format"] = schema  # as L1's transport sends it: the answer constrained to the JSON schema
    return fetch(f"{url}/api/chat", body)


def local_options(local_identity):
    """The local run's own options (L1's ollama_upstream: temperature 0, the frozen seed, num_ctx 32768, num_predict 4096).
    A determinism result under other options says even less about the run."""
    parts = common.local_parts(local_identity)
    return parts, {"temperature": 0, "seed": parts["seed"], "num_predict": common.LOCAL_NUM_PREDICT,
                   "num_ctx": common.LOCAL_NUM_CTX}


def development_entries(freeze):
    """The development notes of a v2 freeze, or of v1 (this check runs BEFORE v2 is written, on the AI machine)."""
    if "documents" in freeze:
        return freeze["documents"]["development"]
    return freeze["sha256"]["development_documents"]


def check(freeze, url, model, count, document_text, system, fetch=http_json, clock=time.monotonic, local_identity=None,
          schema=None):
    """The report. Raises ValueError for anything that must not be run (model not on the host, no dev notes).

    With `local_identity` (the local route, plan D2) the model is the identity's tag, the options are the local run's own
    (`local_options`), `schema` is sent as `format`, and the report records the identity, the digest, the Ollama version and
    each note's sha256. An early hint only: the evidence is two development runs through the pipeline (local_evidence)."""
    options = None
    if local_identity is not None:
        parts, options = local_options(local_identity)
        if model != parts["model"]:
            raise ValueError("the model is not the local identity's tag")
        if schema is None:
            raise ValueError("the local check sends the document schema, as the run does")
    models = installed_models(url, fetch)
    if model not in models:
        raise ValueError("that model is not on this host; this script never pulls one")
    entries = development_entries(freeze)[:count]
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
            reply = chat(url, model, system, body, fetch, options, schema)
            seconds.append(round(clock() - started, 2))
            content = (reply.get("message") or {}).get("content", "")
            if not content.strip():
                raise ValueError(f"development document {position}: the model answered nothing; not a comparison")
            answers.append(common.sha(content))
            lengths.append(len(content))
        documents.append({"document": f"development document {position}", "identical": answers[0] == answers[1],
                          "answer_sha256": answers, "characters": lengths, "seconds": seconds,
                          "document_sha256": entry["document_sha256"]})
    report = {"model": model, "digest": models[model].get("digest"), "url_is_local": is_local_url(url),
              "options": dict(options or OPTIONS), "documents": documents,
              "deterministic": all(d["identical"] for d in documents),
              "note": "the model under these options, one machine at one moment; not the whole pipeline",
              "statement": "clinical validity: not established"}
    if local_identity is not None:
        version = fetch(f"{url}/api/version").get("version")
        report.update(identity=local_identity, think=False, format="document-summary-schema",
                      schema_sha256=common.sha(common.canonical(schema)), ollama_version=version)
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--freeze", type=Path, default=freeze_v2.DEFAULT_OUT)
    parser.add_argument("--model", required=True)
    parser.add_argument("--url", default=DEFAULT_URL)
    parser.add_argument("--documents", type=int, choices=(1, 2, 3),
                        help="development notes compared (default 2; 3 with --local-identity, and no fewer)")
    parser.add_argument("--out", type=Path)
    parser.add_argument("--local-identity",
                        help="the local route: ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>; the run's "
                             "own options and schema are used (an early hint before the freeze, not evidence)")
    parser.add_argument("--candidate-tools", type=Path,
                        default=Path(os.environ.get("CARLOS_DRAFT_TOOLS") or common.REPO / freeze_v2.DRAFT_RELATIVE),
                        help="the candidate's gateway directory: its document prompt and schema are sent")
    args = parser.parse_args(argv)
    if args.local_identity and args.documents is not None and args.documents < MIN_LOCAL_NOTES:
        print(f"REFUSED: --local-identity compares at least {MIN_LOCAL_NOTES} development notes (--documents {MIN_LOCAL_NOTES})")
        return 2
    if args.documents is None:
        args.documents = MIN_LOCAL_NOTES if args.local_identity else 2
    # Before the v2 freeze exists (the check runs on the AI machine first), the development notes come from v1.
    freeze_path = args.freeze if args.freeze.exists() or args.freeze != freeze_v2.DEFAULT_OUT else freeze_v2.V1_FILE
    freeze = json.loads(freeze_path.read_text(encoding="utf-8"))
    sys.path.insert(0, str(args.candidate_tools))
    import document_summary as document  # noqa: PLC0415
    try:
        report = check(freeze, args.url, args.model, args.documents, freeze_v2.default_document_text, document.PROMPT,
                       local_identity=args.local_identity, schema=document.SCHEMA if args.local_identity else None)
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
