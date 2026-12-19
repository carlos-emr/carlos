#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Rebuild or verify the synthetic FHIR R4 layout fixture offline. No clinical import."""
import argparse
import base64
import json
from copy import deepcopy
from pathlib import Path

EXAMPLES = Path(__file__).resolve().parents[1] / "docs/native-forms/examples"
OUTPUT = EXAMPLES / "grip-layout-questionnaire.json"
URL = "https://example.org/fhir/StructureDefinition/carlos-layout"
MAX_BYTES = 8192


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique_object(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "Duplicate JSON property")
    return obj


def parse(raw):
    return json.loads(raw.decode("utf-8"), object_pairs_hook=unique_object)


def properties(obj, *keys):
    require(isinstance(obj, dict) and obj.keys() == set(keys), f"Expected exactly {keys}")


def single(items):
    require(isinstance(items, list) and len(items) == 1, "Expected a single entry")
    return items[0]


def validate_layout(layout, ids):
    """Deliberately narrow grammar for one example, independent of the runtime."""
    properties(layout, "layoutVersion", "pages")
    version = layout["layoutVersion"]
    require(type(version) is int and version == 1, "Unsupported layout version")
    page = single(layout["pages"])
    properties(page, "label", "items")
    require(page["label"] == "Page 1", "Unexpected page label")
    grid = single(page["items"])
    properties(grid, "kind", "percent", "styles", "items")
    require(grid["kind"] == "grid" and grid["styles"] == ["paper"], "Invalid grid or style")
    width = grid["percent"]
    require(type(width) is int and 1 <= width <= 100, "Invalid grid width")
    row = single(grid["items"])
    properties(row, "kind", "items")
    cells = row["items"]
    require(row["kind"] == "row" and isinstance(cells, list) and len(cells) == len(ids),
            "Expected one cell for each question")
    for cell, key in zip(cells, ids):
        properties(cell, "kind", "items")
        require(cell["kind"] == "cell", "Invalid table cell")
        field = single(cell["items"])
        properties(field, "kind", "key")
        require(field["kind"] == "field" and field["key"] == key,
                f"Expected a single field referring to {key}")


def encode(layout):
    return json.dumps(layout, ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode("utf-8")


def attach(base, raw):
    result = deepcopy(base)
    result["id"] = "grip-layout-example"
    result["url"] = "https://example.org/fhir/Questionnaire/grip-layout-example"
    result["name"] = "GripLayoutExample"
    result["extension"] = [{
        "url": URL,
        "valueAttachment": {
            "contentType": "application/json",
            "data": base64.b64encode(raw).decode("ascii"),
        },
    }]
    return result


def decode(questionnaire, ids):
    extension = single(questionnaire.get("extension"))
    properties(extension, "url", "valueAttachment")
    require(extension["url"] == URL, "Unexpected layout extension")
    attachment = extension["valueAttachment"]
    properties(attachment, "contentType", "data")
    require(attachment["contentType"] == "application/json", "Unexpected attachment content type")
    data = attachment["data"]
    require(isinstance(data, str) and 0 < len(data) <= 4 * ((MAX_BYTES + 2) // 3),
            "Invalid attachment size")
    raw = base64.b64decode(data, validate=True)
    require(len(raw) <= MAX_BYTES, "Oversized layout")
    layout = parse(raw)
    validate_layout(layout, ids)
    require(raw == encode(layout), "Expected deterministic compact JSON")
    return layout


def rejection_tests(base, layout, ids):
    cases = []
    for key, value in (("contentType", "text/html"), ("data", "!!!"), ("url", "https://example.org")):
        bad = attach(base, encode(layout))
        bad["extension"][0]["valueAttachment"][key] = value
        cases.append(bad)
    raw = encode(layout)
    for old, new in ((b'"dom1"', b'"unknown"'), (b'"dom1"', b'"dom2"'),
                     (b'"layoutVersion":1', b'"layoutVersion":2'),
                     (b'"paper"', b'"unknown-style"'), (b'"row"', b'"cell"'),
                     (b'"field"', b'"field","script":true')):
        require(old in raw, "Stale mutation test")
        cases.append(attach(base, raw.replace(old, new, 1)))
    cases.extend(attach(base, data) for data in (b'{', b'{"a":1,"a":2}', b' ' * (MAX_BYTES + 1)))
    for number, bad in enumerate(cases, 1):
        try:
            decode(bad, ids)
        except ValueError:
            continue
        raise ValueError(f"Accepted invalid fixture {number}")
    return len(cases)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="regenerate the derived Questionnaire")
    args = parser.parse_args()
    definition = parse((EXAMPLES / "carlos-layout-extension.json").read_bytes())
    require(definition["url"] == URL and definition["version"] == "1.0.0", "Unexpected extension version")
    root, nested, url, value = definition["differential"]["element"]
    require(definition["context"] == [{"type": "element", "expression": "Questionnaire"}]
            and root["isModifier"] is False and root["min"] == 0 and root["max"] == "1"
            and nested["max"] == "0" and url["fixedUri"] == URL
            and value["min"] == 1 and value["max"] == "1" and value["type"] == [{"code": "Attachment"}],
            "Expected one optional non-modifier layout extension with an attachment")
    base = parse((EXAMPLES / "grip-questionnaire.json").read_bytes())
    require(base["resourceType"] == "Questionnaire"
            and not {"extension", "modifierExtension", "implicitRules"}.intersection(base),
            "Expected the plain questionnaire as the source")
    group = single(base["item"])
    require(group["type"] == "group" and group["repeats"] is False, "Expected one measurement series")
    ids = [q["linkId"] for q in group["item"]]
    require(ids == ["dom1", "dom2", "dom3", "domAvg"], "Unexpected questionnaire items")
    layout = parse((EXAMPLES / "grip-layout.json").read_bytes())
    derived = attach(base, encode(layout))
    require(decode(derived, ids) == layout, "Layout round trip failed")
    count = rejection_tests(base, layout, ids)
    expected = json.dumps(derived, ensure_ascii=False, indent=2) + "\n"
    if args.write:
        OUTPUT.write_text(expected, encoding="utf-8")
    require(decode(parse(OUTPUT.read_bytes()), ids) == layout, "Embedded layout differs from source")
    require(OUTPUT.read_text(encoding="utf-8") == expected, "Stale derived Questionnaire. Run with --write")
    print(f"Verified layout round trip, four item references and {count} rejected fixtures.")


if __name__ == "__main__":
    main()
