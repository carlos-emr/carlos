# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Bounded full-record passes, shared by the standalone runner and its quality checks."""
from concurrent.futures import ThreadPoolExecutor
import contextvars
import copy
import json

import host_checks
import instruction_text
import overview_addback
from validate_artifact import require

REQUEST_BYTES = 16000  # Mirrors ClinicalSummaryAgent.requestBytes().


def ollama_schema(schema, sources):
    """Constrain coverage and citations to this request, without a summary-length cap."""
    result = copy.deepcopy(schema)
    ids = [source["id"] for source in sources]
    coverage = result["properties"]["coverage"]
    coverage.update(minItems=0, maxItems=len(ids))  # Only uncited sources are reviewed by the model.
    coverage["items"]["properties"]["source_id"]["enum"] = ids
    citations = result["properties"]["claims"]["items"]["properties"]["source_ids"]
    citations["maxItems"] = len(ids)
    citations["items"]["enum"] = ids
    return result


class OutputLimitError(Exception):
    """The model reached its token budget; discard the response and split the input."""


def split(sources):
    if len(sources) > 1:
        middle = len(sources) // 2
        return copy.deepcopy(sources[:middle]), copy.deepcopy(sources[middle:])
    require(len(sources) == 1, "No sources to split")
    source = sources[0]
    text = source["text"]
    # Below this floor a source cannot be divided further, so if it still does not fit, the budget is
    # too small for the prompt rather than the source being too large. Say which, or the caller sees
    # an unexplained failure on a perfectly ordinary note.
    require(len(text) >= 1024,
            "A minimal source portion could not be completed; the request budget leaves too little room "
            "beside the prompt. Raise the adapter's requestBytes or shorten the prompt.")
    middle = len(text) // 2
    boundary = text.rfind("\n", 0, middle + 1)
    if boundary < middle // 2:
        boundary = text.rfind(". ", 0, middle + 1)
    if boundary >= middle // 2:
        middle = boundary + 1
    return ([dict(source, text=text[:middle + 128])],
            [dict(source, text=text[max(0, middle - 128):])])


def plan(sources, prompt, schema, request_bytes=REQUEST_BYTES):
    # Match the host request budget rather than a point or character limit on the summary.
    request = {"contract_version": 1, "request_id": "0" * 36, "workflow": "patient-overview",
               "data_classification": "verified-synthetic", "instructions": prompt,
               "sources": sources, "output_schema": schema}
    require(type(request_bytes) is int and REQUEST_BYTES <= request_bytes <= 60000, "Invalid request budget")
    if len(json.dumps(request, ensure_ascii=False, separators=(",", ":")).encode("utf-8")) <= request_bytes:
        return [copy.deepcopy(sources)]
    if len(sources) == 1:
        return [part for half in split(sources) for part in plan(half, prompt, schema, request_bytes)]
    batches, batch, kind = [], [], ""
    for source in sources:
        next_kind = source["id"].split("-", 1)[0]
        if batch and next_kind != kind:
            batches.append(batch)
            batch = []
        kind = next_kind
        batch.append(copy.deepcopy(source))
        request["sources"] = batch
        if len(json.dumps(request, ensure_ascii=False, separators=(",", ":")).encode("utf-8")) > request_bytes:
            batch.pop()
            if batch:
                batches.append(batch)
            batch = [copy.deepcopy(source)]
            request["sources"] = batch
            if len(json.dumps(request, ensure_ascii=False, separators=(",", ":")).encode("utf-8")) > request_bytes:
                batches.extend(plan(batch, prompt, schema, request_bytes))
                batch = []
    if batch:
        batches.append(batch)
    return batches


UNEXPLAINED = "no statement cites this note and the model gave no reason."
NOT_USED = "not used in this summary"  # what the reader is told about a note no statement cites


def unexplained_sources(output):
    """Sources the model neither cited nor reviewed, as recorded by complete_coverage."""
    return [entry["source_id"] for entry in output["coverage"] if entry["reason"].endswith(UNEXPLAINED)]


def complete_coverage(output, sources):
    """Record each cited source for the model, which reviews only the sources it did not cite.

    A source the model neither cited nor reviewed is recorded as exactly that. It is never described
    as reviewed by the model, and it no longer fails the whole draft: a short draft from a weaker
    stack shows its gaps instead of showing nothing.
    """
    result = copy.deepcopy(output)
    if not (isinstance(result, dict) and isinstance(result.get("claims"), list)
            and isinstance(result.get("coverage"), list)):
        return result  # Malformed output is rejected by validation, not repaired.
    reviewed = {entry.get("source_id") for entry in result["coverage"] if isinstance(entry, dict)}
    counts = {}
    for claim in result["claims"]:
        references = claim.get("source_ids") if isinstance(claim, dict) else None
        for source_id in dict.fromkeys(references if isinstance(references, list) else []):
            if isinstance(source_id, str):
                counts[source_id] = counts.get(source_id, 0) + 1
    # A host record of an unexplained note is stale once a later host statement cites that note.
    result["coverage"] = [entry for entry in result["coverage"]
                          if not (isinstance(entry, dict) and entry.get("source_id") in counts
                                  and str(entry.get("reason", "")).endswith(UNEXPLAINED))]
    reviewed = {entry.get("source_id") for entry in result["coverage"] if isinstance(entry, dict)}
    for entry in result["coverage"]:
        if isinstance(entry, dict) and entry.get("source_id") in counts:
            entry["status"] = "cited"  # Citations are a host-known fact; the model's reason is kept.
            # But not the "not used" label an earlier pass put in front of it: a statement added since (the overview
            # add-back) cites this note now, and a "Cited" badge must not sit beside "not used in this summary".
            label = f"{entry.get('source_id')}: {NOT_USED}; "
            reason = str(entry.get("reason", ""))
            if reason.startswith(label):
                entry["reason"] = f"{entry.get('source_id')}: {reason[len(label):]}"
    for source in sources:
        count = counts.get(source["id"])
        if count and source["id"] not in reviewed:
            result["coverage"].append({
                "source_id": source["id"], "status": "cited",
                "reason": f"{source['id']}: cited by {count} statement{'' if count == 1 else 's'} "
                          "in this draft."})
        elif not count and source["id"] not in reviewed:
            # Said plainly: this note is NOT used in the summary the reader is looking at. The wording still ends with
            # UNEXPLAINED, which is how `unexplained_sources` (and the Java host) recognise the record.
            result["coverage"].append({"source_id": source["id"], "status": "reviewed_not_cited",
                                       "reason": f"{source['id']}: {NOT_USED}; {UNEXPLAINED}"})
    # A note the model reviewed and chose not to cite says so too, in front of the model's own reason (kept): the reader
    # must see that this note is not in the summary, whatever the reason ("excluded" notes are the guard's and say their own).
    for entry in result["coverage"]:
        if (isinstance(entry, dict) and entry.get("status") == "reviewed_not_cited"
                and NOT_USED not in str(entry.get("reason", ""))):
            reason = str(entry.get("reason", ""))
            lead = f"{entry.get('source_id')}: "
            entry["reason"] = f"{lead}{NOT_USED}; {reason[len(lead):] if reason.startswith(lead) else reason}"
    return result


def merge(outputs, sources):
    if len(outputs) == 1:
        return outputs[0]
    result = {"sections": [], "claims": [], "coverage": []}
    unique, sections, reviews, owners = {}, {}, {}, {}
    for output in outputs:
        membership = {claim_id: section for section in output["sections"] for claim_id in section["claim_ids"]}
        for claim in output["claims"]:
            key = claim["text"].strip()
            section = membership[claim["id"]]
            if key in unique:
                existing = unique[key]
                existing["source_ids"] = list(dict.fromkeys(existing["source_ids"] + claim["source_ids"]))
                if owners[key] == "clinical_overview" and section["id"] != "clinical_overview":
                    sections[owners[key]]["claim_ids"].remove(existing["id"])
                    if section["id"] not in sections:
                        sections[section["id"]] = dict(section, claim_ids=[])
                        result["sections"].append(sections[section["id"]])
                    sections[section["id"]]["claim_ids"].append(existing["id"])
                    owners[key] = section["id"]
                continue
            new = dict(copy.deepcopy(claim), id=f"claim-{len(unique) + 1}")
            unique[key] = new
            result["claims"].append(new)
            owners[key] = section["id"]
            if section["id"] not in sections:
                sections[section["id"]] = dict(section, claim_ids=[])
                result["sections"].append(sections[section["id"]])
            sections[section["id"]]["claim_ids"].append(new["id"])
        for entry in output["coverage"]:
            reviews.setdefault(entry["source_id"], []).append(entry)
    cited = {source_id for claim in result["claims"] for source_id in claim["source_ids"]}
    for source in sources:
        source_id = source["id"]
        entries = reviews.get(source_id, [])
        require(entries, "Unprocessed source")
        status = "cited" if source_id in cited else (
            "excluded" if all(entry["status"] == "excluded" for entry in entries) else "reviewed_not_cited")
        reasons = list(dict.fromkeys(f"{entry['status']}: {entry['reason']}" for entry in entries))
        result["coverage"].append({"source_id": source_id, "status": status,
                                   "reason": f"{source_id} — all {len(entries)} passes processed. " + "; ".join(reasons)})
    result["sections"] = [section for section in result["sections"] if section["claim_ids"]]
    return result


def finish(output, sources):
    """Apply the host guarantees to a whole draft: text that is an instruction to software is quarantined (no claim is built
    on it and the source gets a visible notice), then omitted observations, unreported conflicts, then citations."""
    output, _notices = instruction_text.quarantine(output, sources)
    # A source that is nothing but such text is not read for observations or medication conflicts either.
    usable = instruction_text.usable(sources)
    restored, _added = host_checks.restore_observations(output, usable)
    restored, _added = host_checks.note_medication_conflicts(restored, usable, host_checks.configured_classes())
    # The negatives and the arranged follow-up the claims left out come back as the notes' own sentences.
    restored, _added = overview_addback.add(restored, usable)
    return complete_coverage(restored, sources)


PARALLEL_PASSES = 3  # A long chart's passes are independent; run them side by side, in planned order.


def generate(sources, prompt, schema, infer, validate_part, request_bytes=REQUEST_BYTES, workers=PARALLEL_PASSES):
    def run(part):
        try:
            output = infer(part)
        except OutputLimitError:
            return [item for smaller in split(part) for item in run(smaller)]
        # A claim that cites a source the model itself marked "excluded" contradicts that review: refused here.
        output = instruction_text.refuse_excluded_citations(output)
        output = complete_coverage(output, part)
        validate_part(part, output)
        return [output]

    parts = plan(sources, prompt, schema, request_bytes)
    if len(parts) == 1 or workers <= 1:
        outputs = [item for part in parts for item in run(part)]
    else:
        with ThreadPoolExecutor(max_workers=min(workers, len(parts))) as pool:
            # Each task runs in a copy of this thread's context, so a local-model call made in it is still stopped
            # when CARLOS gives the request up (ollama_upstream.cancel_scope). One copy per task: a context cannot be
            # entered by two threads at once.
            futures = [pool.submit(contextvars.copy_context().run, run, part) for part in parts]
            outputs = [item for future in futures for item in future.result()]
    return finish(merge(outputs, sources), sources)
