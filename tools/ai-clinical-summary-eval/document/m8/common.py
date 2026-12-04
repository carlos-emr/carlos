# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Small shared helpers of the M8 tooling: hashing, record files and the numbers the decision rule uses.

Stdlib only, offline, no model and no credential. Nothing here prints a document label or an answer: a report
about the held-back notes names a document by its position in the freeze file, never by its name.
"""
import hashlib
import json
import re
import statistics
import sys
from pathlib import Path

M8 = Path(__file__).resolve().parent
DOCUMENT = M8.parent
SCORER = DOCUMENT / "scorer"
REPO = DOCUMENT.parents[2]
# The supervisor's run log, for help texts only: every tool takes its log from a required --runs-log (supervisor, 4 Dec, after
# a mutation run of the tests wrote three FAKE lines into it through a default). Tests point this at a temporary file.
RUNS_LOG = Path("/root/supervisor/carlos-ai-runs.log")
STOP_AFTER_FAILURES = 3
# The sheet's own words for the four flags that send a reviewer to a point (compare.py's screen()).
FLAG_KINDS = ("NUMBER_NOT_IN_QUOTE", "NEGATION_MISMATCH", "ACTOR_SHIFT", "ADVICE_OR_JUDGEMENT")


def runs_log_ready(path):
    """The run log, checked at the START (supervisor, 4 Dec): its folder exists and the file opens for append now, or the run
    is refused (SystemExit) before anything is read or any model is called. The cost line is appended only after the run, so a
    log that cannot be written would otherwise let a run complete and then die unlogged. Opening for append creates an empty
    file if there is none; nothing is written to it here."""
    path = Path(path)
    if not path.parent.is_dir():
        sys.exit(f"--runs-log: the folder {path.parent} does not exist; nothing was read or sent")
    try:
        with path.open("a", encoding="utf-8"):
            pass
    except OSError as error:
        sys.exit(f"--runs-log: {path} cannot be opened for append ({type(error).__name__}); nothing was read or sent")
    return path


def sha(data):
    return hashlib.sha256(data if isinstance(data, bytes) else data.encode("utf-8")).hexdigest()


def file_sha(path):
    return sha(Path(path).read_bytes())


def canonical(value):
    """The one JSON text a value is hashed as: sorted keys, no extra spaces, non-ASCII kept."""
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def read_jsonl(path):
    return [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]


def final_entry(record):
    """The accepted review-trace entry that carries `kinds` and `left_out` (document_distill.run writes them), or None.

    `kinds` has one value per output point, in order: model, protected, own_words, citation_added, added_negative.
    `left_out` lists any point dropped (always empty in the current gateway, which refuses the summary instead).
    A record from before that change has neither, and a rule that needs them says PENDING instead of guessing."""
    for entry in reversed(record.get("review_trace") or []):
        if isinstance(entry, dict) and "kinds" in entry:
            return entry
    return None


def median(values):
    return statistics.median(values) if values else 0.0


def mean(values):
    return sum(values) / len(values) if values else 0.0


def is_full_sha(value):
    return isinstance(value, str) and len(value) == 40 and all(c in "0123456789abcdef" for c in value)


# ---- the gateway the run really uses, and the configuration it runs with ------------------------------------------------

DRAFT_DIRECTORY = "ai-clinical-summary-draft"
GATEWAY_MODULES = ("document_distill", "document_summary", "openrouter_agent")
RUN_SETTINGS = ("temperature", "max_tokens", "timeout_seconds", "cache_seconds")


def load_gateway(tools):
    """The gateway modules of `tools` and no others: (document_distill, document_summary, openrouter_agent).

    The freeze check and the document reader import `openrouter_agent` from the eval checkout's own gateway BEFORE the
    summarizer runs, and Python keeps a module it has imported: a plain `sys.path.insert` then leaves the candidate run on
    the baseline's code. (The first M8 rehearsal found it: its "candidate" records carried none of the candidate's trace.)
    So every module that came from a gateway directory (any checkout's `ai-clinical-summary-draft`) other than `tools` is
    forgotten first, and the modules are refused unless they really come from `tools`. Calling it again for the same
    `tools` keeps the modules already loaded (it runs once per document)."""
    import importlib  # noqa: PLC0415
    import sys  # noqa: PLC0415
    wanted = Path(tools).resolve()
    for name, module in list(sys.modules.items()):
        where = getattr(module, "__file__", None)
        if where and Path(where).resolve().parent.name == DRAFT_DIRECTORY and Path(where).resolve().parent != wanted:
            del sys.modules[name]
    sys.path[:] = [p for p in sys.path if Path(p or ".").resolve().name != DRAFT_DIRECTORY or Path(p).resolve() == wanted]
    if str(wanted) not in sys.path:
        sys.path.insert(0, str(wanted))
    modules = tuple(importlib.import_module(name) for name in GATEWAY_MODULES)
    for module in modules:
        if Path(module.__file__).resolve().parent != wanted:
            raise SystemExit(f"the gateway module {module.__name__} did not come from {wanted}: the run is void")
    return modules


def model_parts(model_identity):
    """(model, provider) of `openrouter:MODEL:PROVIDER:...`; MODEL itself holds a slash, never a colon."""
    parts = str(model_identity).split(":")
    if len(parts) < 3 or parts[0] != "openrouter" or not parts[1] or not parts[2]:
        raise ValueError(f"cannot read a model and a provider out of {model_identity!r}")
    return parts[1], parts[2]


def effective_config(agent, model_identity, settings):
    """The configuration a run will use, as the runner builds it (the private config file, then the freeze's own model and
    settings on top), WITHOUT the credential. Everything that can change what a document yields is in it: `request_bytes`,
    `instruction_check`, `reasoning_tokens`, `host_repair` and the rest of the file."""
    missing = [name for name in RUN_SETTINGS if name not in (settings or {})]
    if missing:
        raise ValueError(f"the freeze does not name the model settings {missing}: they are never defaulted by the runner")
    model, provider = model_parts(model_identity)
    config = dict(agent.read_config(agent.runtime_directory() / "openrouter/config.json"), model=model, provider=provider,
                  **{name: settings[name] for name in RUN_SETTINGS})
    return config


def config_key(code):
    """The freeze's name for the configuration each side runs with (the two gateways have different defaults)."""
    return {"candidate": "run_config", "local": "local_run_config"}.get(code, "baseline_run_config")


# ---- the local route: the candidate's code on the clinic AI machine's Ollama (plan D2: the local run gates the pilot) ----

LOCAL_PROVIDER = "ollama-local"   # what L1's ollama_upstream.OllamaTransport reports as the provider of every call
LOCAL_NUM_CTX = 32768
LOCAL_NUM_PREDICT = 4096
_HEX64 = re.compile(r"[0-9a-f]{64}")
_LOCAL_TAG = re.compile(r"[A-Za-z0-9][A-Za-z0-9._/-]{0,127}(:[A-Za-z0-9._-]{1,64})?")  # ollama_upstream.MODEL


def local_parts(model_identity):
    """The parts of `ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>`, or ValueError.

    The tag itself may hold a colon (`qwen3.5:35b`), so the digest is found after the `@`. Everything the transport fixes
    (context, output cap, thinking off) must be written out with exactly the transport's values: an identity that says
    something else is describing another run."""
    text = str(model_identity)
    head, at, tail = text.partition("@")
    if not head.startswith("ollama:") or not at:
        raise ValueError("a local model identity is ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>")
    tag = head[len("ollama:"):]
    fields = tail.split(":")
    if not _LOCAL_TAG.fullmatch(tag) or tag.endswith("cloud"):
        raise ValueError("the local model tag is not a local Ollama model name")
    if len(fields) != 7 or not _HEX64.fullmatch(fields[0]):
        raise ValueError("the local model identity needs the full 64-character digest and six settings after it")
    digest, temperature, seed, ctx, predict, think, mode = fields
    if (temperature, ctx, predict, think) != ("temp0", f"ctx{LOCAL_NUM_CTX}", f"predict{LOCAL_NUM_PREDICT}", "think0") \
            or not re.fullmatch(r"seed(0|[1-9][0-9]{0,9})", seed) or int(seed[4:]) >= 2 ** 31 or not mode:
        raise ValueError(f"the local model identity must say temp0, seed<n>, ctx{LOCAL_NUM_CTX}, "
                         f"predict{LOCAL_NUM_PREDICT} and think0")
    return {"model": tag, "digest": digest, "seed": int(seed[4:]), "mode": mode}


def local_config(freeze):
    """The configuration of the local run, rebuilt from the freeze alone (no private file, no credential on the AI machine).

    It is the candidate's frozen run configuration (the same pipeline settings: request bytes, pre-screen, review ...) with
    the upstream swapped for the frozen local model: L1's gateway reads these same `upstream`/`ollama_digest`/`seed` fields.
    The loopback URL is configuration, not measurement, and is not part of it."""
    confirmation = freeze.get("local_confirmation")
    fields = (freeze.get("run_config") or {}).get("fields")
    if not isinstance(confirmation, dict) or not isinstance(fields, dict):
        raise ValueError("the freeze records no local model and candidate run configuration")
    parts = local_parts(confirmation.get("identity"))
    return dict(fields, model=parts["model"], provider=LOCAL_PROVIDER, upstream="ollama",
                ollama_digest=parts["digest"], seed=parts["seed"])


def identity_for(freeze, code):
    """The model identity the records of `code` must carry: the local model's for the local run, else the hosted one's."""
    if code == "local":
        return (freeze.get("local_confirmation") or {}).get("identity")
    return freeze.get("model_identity")


def config_snapshot(config):
    """{"fields": the config without the credential, "sha256": its hash}: what the freeze records and every record carries."""
    fields = {k: v for k, v in sorted(config.items()) if k != "api_key"}
    return {"fields": fields, "sha256": sha(canonical(fields))}


# ---- the records of a run must be THE run of THEIR side ---------------------------------------------------------------

def served_problems(record, model_identity):
    """What a record's own calls say about who answered: the served model and provider must be the frozen ones.

    Provider `ollama-local` is accepted only under a local identity (the local run), and then it is the ONLY provider and the
    model must be the frozen tag exactly: a hosted record can never pass as the local run, nor the reverse."""
    if str(model_identity).startswith("ollama:"):
        tag = local_parts(model_identity)["model"]
        problems = []
        if record.get("accepted") and not record.get("calls"):
            problems.append("an accepted record lists no call, so it does not say which model and provider answered")
        for number, call in enumerate(record.get("calls") or [], start=1):
            if str(call.get("provider") or "") != LOCAL_PROVIDER:
                problems.append(f"a call was not served by the local model (call {number})")
            elif str(call.get("model") or "") != tag:
                problems.append(f"a call was served by another model than the freeze's (call {number})")
        return problems
    model, provider = model_parts(model_identity)
    problems = []
    # An accepted answer with no call at all says nothing about who answered, which is the easiest way to pass this check: a
    # record that lists no call is refused (a note answered without any model call does not belong in a model comparison).
    if record.get("accepted") and not record.get("calls"):
        problems.append("an accepted record lists no call, so it does not say which model and provider answered")
    for number, call in enumerate(record.get("calls") or [], start=1):
        served_model = str(call.get("model") or "").strip().lower()
        served_provider = str(call.get("provider") or "").strip().lower()
        if not served_model or not served_provider:
            problems.append(f"a call did not say which model and provider answered (call {number})")
            continue
        if served_provider != provider.lower():
            problems.append(f"a call was served by another provider than the freeze's (call {number})")
        suffix = served_model[len(model):] if served_model.startswith(model.lower()) else None
        if suffix is None or (suffix and not (suffix[0] == "-" and suffix[1:].replace("-", "").isdigit())):
            problems.append(f"a call was served by another model than the freeze's (call {number})")
    return problems


def run_problems(records, freeze, freeze_sha, split, code, number=None):
    """Everything wrong with ONE run's records against the freeze (an empty list: they are that run of that side).

    The records' own `code`, `split`, `freeze_sha256`, `model_identity`, `config_sha256` and `run` are read, never assumed;
    the documents must be exactly the freeze's documents of the split, in the freeze's order, each once."""
    problems = []
    expected = freeze["documents"][split]
    if len(records) != len(expected):
        problems.append(f"{len(records)} records for {len(expected)} documents")
    labels = [r.get("label") for r in records]
    if len(set(labels)) != len(labels):
        problems.append("a document appears twice")
    if [r.get("document_sha256") for r in records] != [e["document_sha256"] for e in expected]:
        problems.append("the documents are not the freeze's, in the freeze's order")
    runs = {r.get("run") for r in records}
    if len(runs) != 1 or (number is not None and runs != {number}):
        problems.append(f"the records do not all say run {number}" if number is not None else "the records disagree on the run")
    for field, wanted in (("code", code), ("split", split), ("freeze_sha256", freeze_sha),
                          ("model_identity", identity_for(freeze, code))):
        if {r.get(field) for r in records} != {wanted}:
            problems.append(f"the records do not all carry {field} {wanted if field != 'freeze_sha256' else '(the freeze)'}")
    config_sha = (freeze.get(config_key(code)) or {}).get("sha256")
    if not config_sha:
        problems.append(f"the freeze records no {config_key(code)}")
    elif {r.get("config_sha256") for r in records} != {config_sha}:
        problems.append("the records were not run with the freeze's configuration")
    for record in records:
        for problem in served_problems(record, identity_for(freeze, code) or ""):
            if problem not in problems:
                problems.append(problem)
    return problems


def run_set_problems(runs, freeze, freeze_sha, split, code):
    """The three runs of one side: each valid, the run numbers exactly 1, 2 and 3 (a repeat is refused)."""
    problems = []
    if len(runs) != 3:
        return ["three runs are required"]
    numbers = [next(iter({r.get("run") for r in records}), None) if records else None for records in runs]
    if sorted(n for n in numbers if n is not None) != [1, 2, 3] or len(set(numbers)) != 3:
        problems.append(f"the runs are numbered {numbers}, not 1, 2 and 3 once each")
    for position, records in enumerate(runs, start=1):
        for problem in run_problems(records, freeze, freeze_sha, split, code, numbers[position - 1]):
            problems.append(f"{code} file {position}: {problem}")
    return problems
