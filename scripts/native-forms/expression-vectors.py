#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
"""Writes src/test/resources/native-forms/expressions.json, the shared fixtures of the native form expression language.

Java (ExpressionFixtureUnitTest) and Node (scripts/native-form-expression.test.js) evaluate the same expressions. The
expected values do not come from either implementation: operator vectors are written down here, and the calculations of
the existing forms are repeated with Python's decimal and datetime from the formula of the legacy page.

  expression-vectors.py            write the fixture file
  expression-vectors.py --check    fail when the fixture file differs from this script
  expression-vectors.py --legacy   compare exact decimal results with the binary arithmetic of the legacy pages
"""
import json
import math
import sys
from datetime import date, datetime, timedelta, timezone
from decimal import ROUND_FLOOR, ROUND_HALF_UP, Decimal, localcontext
from pathlib import Path
from zoneinfo import ZoneInfo

FILE = Path(__file__).resolve().parents[2] / "src/test/resources/native-forms/expressions.json"
ZONE = "America/Toronto"

OPERATORS = {
    "and": "boolean+ -> boolean", "or": "boolean+ -> boolean", "if": "boolean, T, T -> T", "in": "T, T[] -> boolean",
    "map": "T, table -> T", "bands": "decimal, table -> T", "cases": "table -> T", "rows": "group -> rows",
    "countRows": "rows, boolean? -> decimal", "where": "rows, boolean -> rows", "each": "rows, T -> T[]",
    "not": "boolean -> boolean", "answered": "any -> boolean", "missing": "any -> boolean",
    "anyAnswered": "any+ -> boolean", "allAnswered": "any+ -> boolean",
    "eq": "T, T -> boolean", "ne": "T, T -> boolean", "contains": "text, text -> boolean",
    "startsWith": "text, text -> boolean", "consistsOf": "text, text -> boolean",
    "lt": "O, O -> boolean", "le": "O, O -> boolean", "gt": "O, O -> boolean", "ge": "O, O -> boolean",
    "add": "decimal+ -> decimal", "sumOf": "decimal+ -> decimal", "mul": "decimal+ -> decimal",
    "sub": "decimal, decimal -> decimal", "div": "decimal, decimal -> decimal", "idiv": "decimal, decimal -> decimal",
    "mod": "decimal, decimal -> decimal", "pow": "decimal, decimal -> decimal", "min2": "decimal, decimal -> decimal",
    "max2": "decimal, decimal -> decimal", "neg": "decimal -> decimal", "abs": "decimal -> decimal",
    "floor": "decimal -> decimal", "ceil": "decimal -> decimal", "round": "decimal, digits -> decimal",
    "sum": "decimal+ -> decimal", "mean": "decimal+ -> decimal", "min": "O+ -> O", "max": "O+ -> O",
    "first": "T+ -> T", "count": "any+ -> decimal", "at": "T[], decimal -> T",
    "concat": "text+ -> text", "join": "text, text+ -> text", "split": "text, text -> text[]", "lines": "text -> text[]",
    "trim": "text -> text", "upper": "text -> text", "lower": "text -> text",
    "slice": "text, decimal, decimal? -> text", "part": "text, decimal, decimal? -> text", "padLeft": "text, size, character -> text", "length": "text -> decimal",
    "replace": "text, text, text -> text", "text": "any -> text", "number": "text -> decimal",
    "leadingNumber": "text -> decimal", "fixed": "decimal, digits -> text", "format": "date, pattern, language? -> text",
    "date": "decimal, decimal, decimal -> date", "toDate": "text, order -> date", "year": "date -> decimal",
    "month": "date -> decimal", "day": "date -> decimal", "addDays": "date, decimal -> date",
    "addMonths": "date, decimal -> date", "addYears": "date, decimal -> date", "days": "date, date -> decimal",
    "age": "date, date, unit -> decimal", "minutes": "text -> decimal", "elapsed": "date, text, date, text -> decimal",
}


# ---- building expressions

class Operators(type):
    """op.add(1, 2) is {"add": [1, 2]}; one argument that is not a list is written without brackets."""

    def __getattr__(cls, name):
        def write(*arguments):
            single = len(arguments) == 1 and not isinstance(arguments[0], list)
            return {name.rstrip("_"): arguments[0] if single else list(arguments)}
        return write


class op(metaclass=Operators):
    """The operators. A class and not a variable, because Semgrep inserts the value of a variable at every use, and there are hundreds."""


def item(name):
    return {"item": name}


def items(names):
    return {"items": list(names)}


def row(field):
    return {"var": "row", "field": field}


def day(text):
    return op.toDate(text, "year-first")


# ---- canonical values

def canonical(value):
    """Text of a value as the fixture file writes it; numbers without trailing zeros."""
    if isinstance(value, (list, tuple)):
        return [canonical(entry) for entry in value]
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, int):
        return str(value)
    if isinstance(value, Decimal):
        text = format(value, "f")
        text = text.rstrip("0").rstrip(".") if "." in text else text
        return "0" if text == "-0" else text
    return value.isoformat() if isinstance(value, date) else value


def entered(answers):
    """Answers as somebody typed them, which keeps the decimals."""
    return {key: format(value, "f") if isinstance(value, Decimal) else canonical(value) for key, value in answers.items()}


# ---- operator vectors: expression, expected value

TYPES = {
    "item": {"n": "decimal", "m": "decimal", "s": "text", "t": "text", "h": "text", "b": "boolean", "c": "boolean", "d": "date", "e": "date", "v": "date", "w": "date"},
    "fact": {"patient.birthDate": "date", "patient.names": "text[]"},
    "derived": {"score": "decimal"},
    "parameter": {"mode": "text"},
    "variable": {"note": "text", "found": {"code": "text", "amount": "decimal"}, "list": {"code": "text", "amount": "decimal"}},
    "result": {"history": {"code": "text", "on": "date", "value": "decimal", "current": "boolean"}},
    "group": {"visits": {"on": "date", "weight": "decimal", "place": "text", "seen": "boolean"}, "none": {"x": "text"}},
    # The package's own release
    "release": "2.0.0",
}
CONTEXT = {
    "zone": ZONE,
    "locale": "en",
    "item": {"n": "7.50", "s": "Abc", "b": "true", "c": "false", "d": "2026-01-31", "t": "", "h": "\t\t\r\n \t"},
    # The text of the same answers. That of "e" is no date, so the answer itself is missing.
    "written": {"n": "7.50", "s": "Abc", "t": "", "h": "\t\t\r\n \t", "e": "2020-00-15", "v": "0000-00-00", "w": "0000-00-00 00:00:00.0"},
    "stored": {"n": "7", "s": "", "h": "  "},
    "fact": {"patient.birthDate": "1980-02-29", "patient.names": ["Ann", "", "Bo"]},
    "derived": {"score": "12"},
    "parameter": {"mode": "review"},
    "variable": {"note": "x", "found": {"code": "A", "amount": "3"},
                 "list": [{"code": "A", "amount": "1"}, {"code": "B"}, {"code": "", "amount": "4"}]},
    "result": {"history": [{"code": "A", "on": "2026-01-02", "value": "1.5", "current": "true"},
                           {"code": "B", "on": "2026-01-03", "current": "false"},
                           {"code": "A", "on": "2026-01-04", "value": "2.5"}]},
    "group": {"visits": [{"on": "2026-01-10", "weight": "70", "place": "north", "seen": "true"},
                         {"on": "2026-02-10", "place": ""},
                         {"on": "2026-03-10", "weight": "72.5", "place": "south", "seen": "false"}], "none": []},
    "record": {"isNew": "false", "isReadOnly": "true", "isLatest": "true", "created": "2026-01-01", "edited": "2026-01-05",
               "author": "FAKE-Provider", "id": "17", "origin": "unknown", "page": "2"},
    "submission": "sign",
}
# What saved the first revision of a record. An empty text is the earlier program, and a missing one could not be read.
FIRST_RELEASES = {"new record": "2.0.0", "earlier program": "", "lower": "1.9.12", "equal": "1.10.0", "higher": "1.10.1", "unreadable": None, "damaged": "1.10"}
ZONES = ("America/Vancouver", "America/Toronto", "America/Regina")
MISSING = None
HISTORY = {"result": "history"}
UNKNOWN = op.lt(item("m"), 1)


def references_and_literals():
    return [
        # references
        (item("n"), "7.50"), (item("m"), MISSING), (item("t"), MISSING), (item("b"), "true"), (item("d"), "2026-01-31"),
        ({"items": ["n", "m"]}, ["7.50", MISSING]), ({"items": ["s", "t"]}, ["Abc", MISSING]),
        ({"written": "n"}, "7.50"), ({"written": "e"}, "2020-00-15"), ({"written": "t"}, MISSING), ({"written": "m"}, MISSING), ({"written": "v"}, MISSING), ({"written": "w"}, MISSING),
        (op.and_(op.missing(item("e")), op.answered({"written": "e"})), "true"), (op.gt(op.length({"written": "e"}), 9), "true"),
        ({"stored": "n"}, "7"), ({"stored": "s"}, MISSING), ({"stored": "d"}, MISSING),
        ({"fact": "patient.birthDate"}, "1980-02-29"), ({"fact": "patient.names"}, ["Ann", MISSING, "Bo"]),
        ({"derived": "score"}, "12"), ({"parameter": "mode"}, "review"), ({"var": "note"}, "x"),
        ({"var": "found", "field": "amount"}, "3"),
        ({"column": "weight"}, ["70", MISSING, "72.5"]), ({"column": "place"}, ["north", MISSING, "south"]),
        ({"record": "isNew"}, "false"), ({"record": "edited"}, "2026-01-05"), ({"record": "id"}, "17"), ({"record": "origin"}, "unknown"),
        ({"submission": True}, "sign"),
        # literals
        (12.5, "12.5"), (-0.25, "-0.25"), (1000.0, "1000"), (0.0001, "0.0001"), (1e-7, "0.0000001"), ("x", "x"), (True, "true"),
        (MISSING, MISSING), (123456789012345, "123456789012345"), (0, "0"), ("", ""),
    ]


def logic_and_presence():
    return [
        # logic
        (op.and_(True, True), "true"), (op.and_(True, False), "false"), (op.and_(item("b")), "true"),
        (op.and_(True, UNKNOWN), MISSING), (op.and_(UNKNOWN, False), "false"), (op.or_(False, UNKNOWN), MISSING),
        (op.or_(UNKNOWN, True), "true"), (op.or_(False, False), "false"),
        (op.and_(items(["b", "c"])), "false"), (op.or_(items(["b", "c"])), "true"),
        (op.not_(True), "false"), (op.not_(False), "true"), (op.not_(UNKNOWN), "true"),
        (op.if_(True, 1, 2), "1"), (op.if_(False, 1, 2), "2"), (op.if_(UNKNOWN, 1, 2), "2"), (op.if_(False, 1, MISSING), MISSING),
        # presence
        (op.answered(item("n")), "true"), (op.answered(item("t")), "false"), (op.answered(item("c")), "true"),
        (op.missing(item("m")), "true"), (op.missing(op.div(1, 0)), "true"), (op.missing(item("n")), "false"),
        (op.anyAnswered(items(["m", "n"])), "true"), (op.anyAnswered(item("m"), item("t")), "false"),
        (op.anyAnswered(item("c")), "true"), (op.allAnswered(items(["m", "n"])), "false"),
        (op.allAnswered(item("n"), item("s"), item("d")), "true"),
        # An empty text box of the original pages: the indentation of its source, stored. It stays a text, but is no answer.
        (op.answered(item("h")), "false"), (op.missing(item("h")), "true"), (op.anyAnswered(item("h"), item("m")), "false"),
        (op.anyAnswered(item("h"), item("s")), "true"), (op.allAnswered(item("s"), item("h")), "false"), (op.count(item("h"), item("s")), "1"),
        (op.answered({"written": "h"}), "false"), (op.answered({"stored": "h"}), "false"), (op.answered("\u00a0"), "false"), (op.answered(" x\n"), "true"),
        (op.answered(""), "false"), (op.anyAnswered({"column": "place"}), "true"),
        (item("h"), "\t\t\r\n \t"), (op.length(item("h")), "6"), (op.first(item("h"), "x"), "\t\t\r\n \t"), (op.trim(item("h")), MISSING), (op.eq(item("h"), item("h")), "true"),
    ]


def comparisons():
    return [
        # comparison
        (op.eq(item("n"), 7.5), "true"), (op.eq(item("n"), 7), "false"), (op.eq(item("m"), 7), "false"), (op.ne(item("m"), 7), "false"),
        (op.ne(item("n"), 7), "true"), (op.eq("a", "A"), "false"), (op.eq(item("d"), day("2026-01-31")), "true"),
        (op.eq(item("b"), True), "true"), (op.eq(item("c"), False), "true"), (op.lt(1, 2), "true"), (op.lt(2, 2), "false"),
        (op.le(2, 2), "true"), (op.gt(2, 2), "false"), (op.ge(2, 2), "true"), (op.ge(-1, 0), "false"),
        (op.lt(item("m"), 2), MISSING), (op.ge(2, item("m")), MISSING), (op.lt("a", "b"), "true"), (op.lt("Z", "a"), "true"),
        (op.lt("10", "9"), "true"), (op.lt(day("2026-01-31"), day("2026-02-01")), "true"),
        (op.gt(day("0999-12-31"), day("1000-01-01")), "false"),
        (op.in_("a", ["b", "a"]), "true"), (op.in_("a", ["b"]), "false"), (op.in_(item("m"), [1, 2]), "false"),
        (op.in_(item("n"), [7.5]), "true"), (op.in_("Bo", {"fact": "patient.names"}), "true"),
        (op.in_("", {"fact": "patient.names"}), "false"),
    ]


def arithmetic():
    return [
        # exact arithmetic
        (op.add(0.1, 0.2), "0.3"), (op.add(1, item("m")), MISSING), (op.add(items(["n", "m"])), MISSING), (op.add(1), "1"),
        (op.add(items(["n"]), 1.25, 2), "10.75"), (op.sumOf({"column": "weight"}), MISSING), (op.sumOf(1, 2, 3), "6"),
        (op.sub(1, 1.1), "-0.1"), (op.sub(5, 5), "0"), (op.mul(0.1, 0.2), "0.02"), (op.mul(-3, 0), "0"), (op.mul(2, 3, 4), "24"),
        (op.mul(2, item("m")), MISSING), (op.div(1, 3), "0." + "3" * 34), (op.div(2, 3), "0." + "6" * 33 + "7"),
        (op.div(1, 0), MISSING), (op.div(0, 3), "0"), (op.div(-1, 8), "-0.125"), (op.div(10, 4), "2.5"),
        (op.div(1, 300), "0.00" + "3" * 34), (op.div(1, op.pow(10, 10)), "0.0000000001"),
        (op.div(1, op.mul(3, op.pow(10, 9))), "0." + "0" * 9 + "3" * 31),
        (op.idiv(7, 2), "3"), (op.idiv(-7, 2), "-4"), (op.idiv(7, -2), "-4"), (op.idiv(-7, -2), "3"), (op.idiv(7.5, 0.5), "15"),
        (op.idiv(1, 0), MISSING), (op.mod(7, 2), "1"), (op.mod(-7, 2), "1"), (op.mod(7, -2), "-1"), (op.mod(-7, -2), "-1"),
        (op.mod(7.5, 2), "1.5"), (op.mod(6, 3), "0"), (op.mod(1, 0), MISSING),
        (op.neg(5), "-5"), (op.neg(0), "0"), (op.neg(item("n")), "-7.5"), (op.abs(-0.5), "0.5"), (op.abs(item("n")), "7.5"),
        (op.min2(1, 2), "1"), (op.max2(1, 2), "2"), (op.max2(item("n"), 7.5), "7.50"), (op.max2(1, item("m")), MISSING),
        # powers
        (op.pow(2, 10), "1024"), (op.pow(1.1, 2), "1.21"), (op.pow(0, 0), "1"), (op.pow(-2, 3), "-8"), (op.pow(5, 0), "1"),
        (op.pow(-2, 0.5), MISSING), (op.pow(0, -1), MISSING), (op.pow(2, 64), "18446744073709551616"), (op.pow(10, 30), MISSING),
        (op.pow(10, 29), "1" + "0" * 29), (op.pow(0.1, 41), "0"), (op.pow(0.1, 40), "0." + "0" * 39 + "1"), (op.pow(10, -64), "0"),
        (op.pow(1, -5), "1"), (op.pow(4, 0.5), "2"), (op.pow(2, 0.5), "1.41421356237"), (op.pow(2, -1), "0.5"), (op.pow(10, 0.5), "3.16227766017"),
        (op.pow(1000, -0.5), "0.0316227766017"), (op.pow(2, 65), "36893488147400000000"), (op.pow(10, 40.5), MISSING),
        # bounds of a calculated number
        (op.mul(op.pow(10, 29), 9.5), "95" + "0" * 28), (op.mul(op.pow(10, 29), 10), MISSING),
        (op.mul(-1, op.pow(10, 29), 10), MISSING), (op.add(op.pow(10, 29), 0.123456), "1" + "0" * 29 + ".1235"),
        (op.add(op.pow(10, 29), 0.00005), "1" + "0" * 29), (op.add(op.pow(10, 29), 0.00015), "1" + "0" * 29 + ".0002"),
        # rounding
        (op.round(2.5, 0), "3"), (op.round(-2.5, 0), "-3"), (op.round(2.45, 1), "2.5"), (op.round(1.005, 2), "1.01"),
        (op.round(-0.04, 1), "0"), (op.round(7, 2), "7"), (op.round(item("m"), 1), MISSING), (op.floor(-1.5), "-2"),
        (op.floor(1.5), "1"), (op.ceil(-1.5), "-1"), (op.ceil(1.2), "2"), (op.ceil(-0.5), "0"), (op.floor(3), "3"),
        (op.ceil(op.number("9" * 30 + ".1")), MISSING), (op.ceil(op.number("-" + "9" * 30 + ".1")), "-" + "9" * 30),
        (op.ceil(op.number("9" * 30)), "9" * 30), (op.floor(op.number("-" + "9" * 30 + ".1")), MISSING),
        (op.round(op.number("9" * 30 + ".5"), 0), MISSING), (op.round(op.number("-" + "9" * 30 + ".5"), 0), MISSING),
        (op.round(op.number("9" * 30 + ".4"), 0), "9" * 30), (op.round(op.number("9" * 30 + ".995"), 2), MISSING),
        (op.round(op.number("9" * 30 + ".994"), 2), "9" * 30 + ".99"),
        (op.fixed(2, 2), "2.00"), (op.fixed(2.345, 2), "2.35"), (op.fixed(-0.004, 2), "0.00"), (op.fixed(-0.005, 2), "-0.01"), (op.fixed(1.5, 0), "2"),
    ]


def lists_and_selection():
    return [
        # lists
        (op.sum(items(["n", "m"])), "7.5"), (op.sum(item("m")), MISSING), (op.sum({"column": "weight"}), "142.5"),
        (op.mean({"column": "weight"}), "71.25"), (op.mean(item("m")), MISSING), (op.mean(1, 2, 2), "1." + "6" * 32 + "7"),
        (op.mean(-1, 1), "0"), (op.min(3, item("m"), 2), "2"), (op.max({"column": "weight"}, 70), "72.5"), (op.max(item("m")), MISSING),
        (op.min({"column": "on"}), "2026-01-10"), (op.max({"fact": "patient.names"}, "Aa"), "Bo"), (op.min(item("n"), 7.5), "7.50"),
        (op.count({"column": "weight"}), "2"), (op.count({"column": "seen"}), "1"), (op.count(item("m")), "0"),
        (op.count(item("b"), item("c"), item("n")), "2"), (op.first(item("m"), item("n"), 3), "7.50"),
        (op.first({"fact": "patient.names"}), "Ann"), (op.first(item("m"), item("m")), MISSING),
        (op.at({"column": "weight"}, 2), "72.5"), (op.at({"column": "weight"}, 1), MISSING), (op.at({"column": "weight"}, 3), MISSING),
        (op.at({"column": "weight"}, -1), MISSING), (op.at({"column": "weight"}, 0.5), MISSING),
        # selection
        (op.map("a", {"a": 1, "b": 2}), "1"), (op.map("c", {"a": 1}, 9), "9"), (op.map("c", {"a": 1}), MISSING),
        (op.map(item("m"), {"1": 1}, 9), MISSING), (op.map(item("n"), {"7.5": "yes"}), "yes"),
        (op.map(item("b"), {"true": "Y", "false": "N"}), "Y"), (op.map("toString", {"a": 1}, 0), "0"),
        (op.map("a", {"a": op.add(1, 1)}), "2"),
        (op.bands(4, [[0, "low"], [5, "high"]]), "low"), (op.bands(5, [[0, "low"], [5, "high"]]), "high"), (op.bands(-1, [[0, "low"]]), MISSING),
        (op.bands(-1, [[0, "low"]], "none"), "none"), (op.bands(item("m"), [[0, "low"]], "none"), MISSING),
        (op.bands(4.99, [[-1, 1], [4.99, 2], [5, 3]]), "2"),
        (op.cases([False, 1], [True, 2], [True, 3]), "2"), ({"cases": [[False, 1], 9]}, "9"), ({"cases": [[UNKNOWN, 1]]}, MISSING),
    ]


def texts():
    return [
        # text
        (op.concat("a", item("t"), "b"), "ab"), (op.concat(item("t"), item("t")), MISSING), (op.concat({"fact": "patient.names"}), "AnnBo"),
        (op.join(", ", "a", item("t"), "b"), "a, b"), (op.join(", ", item("t")), MISSING), (op.join(" ", {"fact": "patient.names"}), "Ann Bo"),
        (op.trim(" \t a b\u00a0\n"), "a b"), (op.trim("   "), MISSING), (op.trim("\u200bx"), "\u200bx"), (op.trim("\u001fx"), "\u001fx"),
        (op.upper("aé ß"), "AÉ SS"), (op.lower("ÀB"), "àb"), (op.upper("i"), "I"),
        (op.slice("abcdef", 0, 3), "abc"), (op.slice("abcdef", 4), "ef"), (op.slice("abc", -5, 99), "abc"), (op.slice("abc", 2, 1), MISSING),
        (op.part("604-555-0123", 0, 3), "604"), (op.part("604-555-0123", 4), "555-0123"), (op.part(item("t"), 0, 3), MISSING),
        (op.slice("a\U0001F600b", 1, 2), "\U0001F600"), (op.slice("abc", 0.5), MISSING), (op.slice("abc", 5, 9), MISSING),
        (op.padLeft("7", 3, "0"), "007"), (op.padLeft("1234", 3, "0"), "1234"), (op.length("a\U0001F600b"), "3"), (op.length(item("t")), MISSING),
        (op.contains("abc", "b"), "true"), (op.contains("abc", ""), "true"), (op.contains(item("t"), "b"), "false"),
        (op.startsWith("abc", "ab"), "true"), (op.startsWith("abc", "b"), "false"), (op.consistsOf("1201", "012"), "true"),
        (op.consistsOf("12a", "012"), "false"), (op.consistsOf(item("t"), "0"), "false"),
        (op.replace("a.b.c", ".", "-"), "a-b-c"), (op.replace("abc", "", "x"), "abc"), (op.replace("aaa", "aa", "$&"), "$&a"),
        (op.replace("a", "a", ""), MISSING),
        (op.split("120/80", "/"), ["120", "80"]), (op.split("/a//", "/"), [MISSING, "a", MISSING, MISSING]), (op.split("abc", ""), MISSING),
        (op.split("a.b", "."), ["a", "b"]), (op.lines("a\r\nb\n\nc\rd"), ["a", "b", MISSING, "c", "d"]), (op.lines(item("t")), MISSING),
        (op.text(item("n")), "7.50"), (op.text(op.add(item("n"), 0)), "7.5"), (op.text(True), "true"), (op.text(item("d")), "2026-01-31"),
        (op.text(item("m")), MISSING),
        (op.number(" 12.50 "), "12.50"), (op.number("+5."), "5"), (op.number("-.5"), "-0.5"), (op.number("1e3"), MISSING),
        (op.number("1,5"), MISSING), (op.number("."), MISSING), (op.number("12a"), MISSING), (op.number("007"), "7"), (op.number("-0"), "0"),
        (op.number("1" + "0" * 30), MISSING), (op.number("0." + "0" * 40 + "1"), MISSING), (op.number("- 5"), MISSING), (op.number("\u0661"), MISSING),
        (op.leadingNumber("120/80"), "120"), (op.leadingNumber(" 5.5kg"), "5.5"), (op.leadingNumber("5.kg"), "5"),
        (op.leadingNumber("kg 5"), MISSING), (op.leadingNumber("-3-4"), "-3"),
    ]


def days_and_times():
    return [
        # dates
        (op.date(2026, 2, 29), MISSING), (op.date(2024, 2, 29), "2024-02-29"), (op.date(2024, 2, 1.5), MISSING), (op.date(0, 1, 1), MISSING),
        (op.date(9999, 12, 31), "9999-12-31"), (op.toDate("2026-1-5", "year-first"), "2026-01-05"),
        (op.toDate("5/1/2026", "day-first"), "2026-01-05"), (op.toDate("5/1/2026", "month-first"), "2026-05-01"),
        (op.toDate("5/1-2026", "day-first"), MISSING), (op.toDate("5/1/26", "day-first"), MISSING),
        (op.toDate(" 2026/01/05 ", "year-first"), "2026-01-05"), (op.toDate("2026-13-01", "year-first"), MISSING),
        (op.toDate("1900-02-29", "year-first"), MISSING), (op.toDate("2000-02-29", "year-first"), "2000-02-29"),
        (op.year(item("d")), "2026"), (op.month(item("d")), "1"), (op.day(item("d")), "31"), (op.year(item("e")), MISSING),
        (op.addDays(item("d"), 1), "2026-02-01"), (op.addDays(item("d"), -31), "2025-12-31"), (op.addDays(item("d"), 0.5), MISSING),
        (op.addDays(day("9999-12-31"), 1), MISSING), (op.addDays(day("0001-01-01"), -1), MISSING),
        (op.addDays(day("2000-02-28"), 2), "2000-03-01"), (op.addDays(day("1900-02-28"), 1), "1900-03-01"),
        (op.addMonths(item("d"), 1), "2026-02-28"), (op.addMonths(item("d"), -2), "2025-11-30"), (op.addMonths(item("d"), 25), "2028-02-29"),
        (op.addMonths(item("d"), 100000), MISSING), (op.addYears(day("2024-02-29"), 1), "2025-02-28"),
        (op.addYears(day("2024-02-29"), -4), "2020-02-29"), (op.addYears(item("d"), 2147483647), MISSING), (op.addDays(item("d"), 2147483648), MISSING),
        (op.days(day("2024-02-28"), day("2024-03-01")), "2"), (op.days(item("d"), day("2026-01-01")), "-30"),
        (op.days(day("0001-01-01"), day("1970-01-01")), "719162"),
        (op.age({"fact": "patient.birthDate"}, day("2026-02-28"), "years"), "45"), (op.age({"fact": "patient.birthDate"}, day("2026-03-01"), "years"), "46"),
        # Somebody born on 29 February is a year older on 1 March when the year has no such day, as on the original pages. Months follow the same rule.
        *((op.age(day(birth), day(on), unit), count) for birth, on, years, months in [
            ("1964-02-29", "2026-02-28", "61", "743"), ("1964-02-29", "2026-03-01", "62", "744"),
            ("1964-02-29", "2024-02-28", "59", "719"), ("1964-02-29", "2024-02-29", "60", "720"), ("1964-02-29", "2024-03-01", "60", "720"),
            ("2024-02-29", "2025-02-28", "0", "11"), ("2024-02-29", "2025-03-01", "1", "12"), ("2024-02-29", "2026-02-28", "1", "23"),
            ("2024-02-29", "2024-03-28", "0", "0"), ("2024-02-29", "2024-03-29", "0", "1"), ("2025-02-28", "2028-02-28", "3", "36"),
        ] for unit, count in (("years", years), ("months", months))),
        (op.age(day("2026-01-31"), day("2026-02-28"), "months"), "0"), (op.age(day("2026-01-31"), day("2026-03-01"), "months"), "1"),
        (op.age(day("2026-01-31"), day("2026-03-30"), "months"), "1"), (op.age(day("2026-01-31"), day("2026-03-31"), "months"), "2"),
        (op.age(day("2026-01-31"), day("2026-02-27"), "months"), "0"), (op.age(day("2026-01-01"), day("2026-01-14"), "weeks"), "1"),
        (op.age(day("2026-01-01"), day("2026-01-01"), "days"), "0"), (op.age(day("2026-01-02"), day("2026-01-01"), "days"), MISSING),
        (op.format(item("d"), "yyyy/MM/dd"), "2026/01/31"), (op.format(day("2006-03-04"), "d-M-yy"), "4-3-06"),
        (op.format(item("d"), "MMM d, yyyy"), "Jan 31, 2026"), (op.format(item("d"), "MMMM"), "January"),
        (op.format(item("d"), "d MMMM yyyy", "fr"), "31 janvier 2026"), (op.format(item("d"), "MMM", "es"), "ene"), (op.format(item("e"), "MMM", "fr"), MISSING),
        (op.format(day("0099-12-01"), "yyyy yy"), "0099 99"), (op.format(item("e"), "yyyy"), MISSING),
        # times
        (op.minutes("00:00"), "0"), (op.minutes("23:59"), "1439"), (op.minutes("24:00"), MISSING), (op.minutes("0930"), "570"),
        (op.minutes("930"), MISSING), (op.minutes("9:30"), "570"), (op.minutes("09:30:59"), "570"), (op.minutes("09:60"), MISSING),
        (op.minutes("09:30:60"), MISSING), (op.minutes("093000"), MISSING),
        (op.elapsed(item("d"), "23:00", day("2026-02-01"), "01:30"), "150"), (op.elapsed(day("2026-02-01"), "01:30", item("d"), "23:00"), "-150"),
        (op.elapsed(item("d"), "x", item("d"), "01:00"), MISSING),
        (op.elapsed(day("2026-03-07"), "12:00", day("2026-03-08"), "12:00"), "1380"),
        (op.elapsed(day("2026-03-08"), "02:30", day("2026-03-08"), "04:00"), MISSING),
        (op.elapsed(day("2026-11-01"), "00:30", day("2026-11-01"), "02:30"), "180"),
        (op.elapsed(day("2026-11-01"), "01:30", day("2026-11-01"), "04:00"), "210"),
    ]


def rows():
    return [
        # rows
        (op.countRows("visits"), "3"), (op.countRows("none"), "0"), (op.countRows(op.rows("visits")), "3"),
        (op.countRows("visits", op.answered(item("weight"))), "2"), (op.countRows("visits", op.gt(item("weight"), item("n"))), "2"),
        (op.countRows(HISTORY, op.eq(row("code"), "A")), "2"), (op.countRows({"var": "list"}), "3"),
        (op.each("visits", op.mul(item("weight"), 2)), ["140", MISSING, "145"]), (op.each("visits", op.format(item("on"), "MM")), ["01", "02", "03"]),
        (op.each("none", item("x")), []), (op.each("visits", row("place")), ["north", MISSING, "south"]),
        (op.each(HISTORY, row("value")), ["1.5", MISSING, "2.5"]), (op.sum(op.each(HISTORY, row("value"))), "4"),
        (op.each(op.where(HISTORY, op.eq(row("code"), "A")), row("on")), ["2026-01-02", "2026-01-04"]),
        (op.at(op.each(op.where(HISTORY, op.eq(row("code"), "A")), row("on")), 1), "2026-01-04"),
        (op.countRows(op.where(op.where(HISTORY, op.eq(row("code"), "A")), row("current"))), "1"),
        (op.sum(op.each({"var": "list"}, row("amount"))), "5"),
        (op.each("visits", op.countRows("visits", op.lt(item("on"), day("2026-02-01")))), ["1", "1", "1"]),
        (op.each("none", op.countRows("visits")), []), (op.each("visits", op.countRows(HISTORY, op.eq(row("code"), "A"))), ["2", "2", "2"]),
    ]

# Month names: language, pattern, text of 2026-08-01
MONTHS = [("en-CA", "MMM d", "Aug 1"), ("fr", "d MMMM yyyy", "1 août 2026"), ("fr-CA", "d MMM", "1 août"), ("es", "MMMM", "agosto"),
          ("pt-BR", "MMM", "ago."), ("pl", "d MMMM", "1 sierpnia"), ("de", "MMMM", "August")]

# Results that a condition or a key chooses in the first context: expression, position of the result or -1 for none, and whether the key has a
# value or every condition that was asked can be decided. A comparison with something missing counts as false, but nobody knows whether it is.
CHOICES = [
    (op.if_(op.eq(item("s"), "Abc"), 1, 2), 0, True), (op.if_(op.eq(item("s"), "x"), 1, 2), 1, True),
    (op.if_(op.eq(item("m"), 1), 1, 2), 1, False), (op.if_(op.ne(item("m"), 1), 1, 2), 1, False), (op.if_(op.lt(item("m"), 1), 1, 2), 1, False),
    (op.if_(op.not_(op.eq(item("n"), 1)), 1, 2), 0, True), (op.if_(op.not_(op.eq(item("m"), 1)), 1, 2), 0, False),
    (op.if_(op.answered(item("m")), 1, 2), 1, True), (op.if_(op.missing(item("m")), 1, 2), 0, True), (op.if_(op.anyAnswered(items(["m", "n"])), 1, 2), 0, True),
    (op.if_(op.in_(item("m"), [1, 2]), 1, 2), 1, False), (op.if_(op.contains(item("t"), "a"), 1, 2), 1, False),
    (op.if_(op.and_(op.answered(item("m")), op.eq(item("m"), 1)), 1, 2), 1, True), (op.if_(op.and_(item("b"), op.eq(item("m"), 1)), 1, 2), 1, False),
    (op.if_(op.or_(item("b"), op.eq(item("m"), 1)), 1, 2), 0, True), (op.if_(op.or_(item("c"), op.eq(item("m"), 1)), 1, 2), 1, False),
    (op.if_(op.if_(op.eq(item("m"), 1), True, False), 1, 2), 1, False), (op.if_(op.cases([op.eq(item("m"), 1), True], False), 1, 2), 1, False),
    (op.if_(op.gt(op.countRows({"rows": "visits"}, op.eq(item("place"), "north")), 0), 1, 2), 0, True),
    (op.cases([op.eq(item("n"), 1), 1], [op.eq(item("s"), "Abc"), 2]), 1, True), (op.cases([op.eq(item("m"), 1), 1], [op.eq(item("s"), "Abc"), 2]), 1, False),
    (op.cases([op.eq(item("s"), "Abc"), 1], [op.eq(item("m"), 1), 2]), 0, True), (op.cases([op.eq(item("n"), 1), 1], 2), 1, True),
    (op.map(item("s"), {"x": 1, "Abc": 2}), 1, True), (op.map(item("s"), {"x": 1}, 2), 1, True), (op.map(item("s"), {"x": 1}), -1, True),
    (op.map(item("m"), {"1": 1}, 2), -1, False), (op.map(op.eq(item("m"), 1), {"true": 1, "false": 2}), 1, False),
    (op.bands(item("n"), [[0, 1], [7.5, 2], [8, 3]]), 1, True), (op.bands(item("n"), [[8, 1]], 2), 1, True), (op.bands(item("n"), [[8, 1]]), -1, True),
    (op.bands(item("m"), [[0, 1]], 2), -1, False),
    (op.cases([op.eq(item("n"), 1), 1], [op.eq(item("n"), 2), 2]), -1, True), (op.cases([op.eq(item("m"), 1), 1], [op.eq(item("n"), 2), 2]), -1, False),
]

# Expressions that must be refused: expression, code of the server, position
ERRORS = [
    ({"unknown": 1}, "SCHEMA", "/unknown"), ({}, "SCHEMA", ""), ({"add": [1], "sub": [1, 2]}, "SCHEMA", ""), ([1], "SCHEMA", ""),
    ({"add": [[1]]}, "SCHEMA", "/add/0"), ({"item": 5}, "SCHEMA", "/item"), ({"item": "nobody"}, "REFERENCE", "/item"),
    ({"items": []}, "SCHEMA", "/items"), ({"items": ["n", "x"]}, "REFERENCE", "/items/1"), ({"items": ["n", "s"]}, "TYPE", "/items/1"),
    ({"written": "nobody"}, "REFERENCE", "/written"), ({"written": "weight"}, "REFERENCE", "/written"),
    (op.add({"written": "n"}, 1), "TYPE", "/add/0"), ({"column": "n"}, "REFERENCE", "/column"), ({"item": "weight"}, "REFERENCE", "/item"), ({"fact": "x"}, "REFERENCE", "/fact"),
    ({"record": "x"}, "REFERENCE", "/record"), ({"record": "constructor"}, "REFERENCE", "/record"), ({"submission": False}, "SCHEMA", "/submission"),
    ({"record": "savedBefore"}, "SCHEMA", "/release"), ({"record": "savedBefore", "release": "1.0"}, "SCHEMA", "/release"),
    ({"record": "savedBefore", "release": "1.02.0"}, "SCHEMA", "/release"), ({"record": "savedBefore", "release": 1}, "SCHEMA", "/release"),
    ({"record": "savedBefore", "release": "1.0.0\n"}, "SCHEMA", "/release"), ({"record": "savedBefore", "release": "2.0.1"}, "REFERENCE", "/release"),
    ({"record": "savedBefore", "release": "10.0.0"}, "REFERENCE", "/release"), ({"record": "isNew", "release": "1.0.0"}, "SCHEMA", "/release"),
    ({"item": "n", "release": "1.0.0"}, "SCHEMA", "/release"), ({"release": "1.0.0"}, "SCHEMA", ""), ({"record": "firstRelease"}, "REFERENCE", "/record"),
    ({"item": "n", "field": "x"}, "SCHEMA", "/field"), ({"var": "row", "field": "code"}, "REFERENCE", "/var"),
    ({"result": "history", "field": "x"}, "REFERENCE", "/result"), ({"var": "found", "field": 3}, "SCHEMA", "/field"),
    (op.add(1, "x"), "TYPE", "/add/1"), (op.add(1, True), "TYPE", "/add/1"), (op.add(op.sub(1)), "SCHEMA", "/add/sub"),
    (op.sub(1, 2, 3), "SCHEMA", "/sub"), ({"sub": []}, "SCHEMA", "/sub"), ({"add": []}, "SCHEMA", "/add"),
    (op.sub(items(["n"]), 1), "TYPE", "/sub/0"), (op.eq(1, "1"), "TYPE", "/eq/1"), (op.eq(item("n"), None), "TYPE", "/eq/1"),
    (op.lt(True, False), "TYPE", "/lt/0"), (op.max(True), "TYPE", "/max"), (op.and_(1), "TYPE", "/and"), (op.if_(1, 2, 3), "TYPE", "/if/0"),
    (op.if_(True, 2, "x"), "TYPE", "/if/2"), (op.in_(1, []), "SCHEMA", "/in/1"), (op.in_(1, ["a"]), "TYPE", "/in/1/0"),
    (op.in_(1, [None]), "SCHEMA", "/in/1/0"), (op.in_("a", item("s")), "TYPE", "/in/1"),
    (op.map("a", {}), "SCHEMA", "/map/1"), (op.map("a", {"a": 1, "b/c": "x"}), "TYPE", "/map/1/b~1c"), (op.map(1, {"01": 1}), "TYPE", "/map/1/01"),
    (op.map(item("d"), {"a": 1}), "TYPE", "/map/0"), (op.map(True, {"yes": 1}), "TYPE", "/map/1/yes"),
    (op.bands(1, []), "SCHEMA", "/bands/1"), (op.bands(1, [[1, 1], [1, 2]]), "SCHEMA", "/bands/1/1/0"),
    (op.bands(1, [["1", 1]]), "SCHEMA", "/bands/1/0/0"), (op.bands(1, [[1]]), "SCHEMA", "/bands/1/0"), (op.bands("x", [[1, 1]]), "TYPE", "/bands/0"),
    ({"cases": [[True]]}, "SCHEMA", "/cases/0"), ({"cases": [[1, 1]]}, "TYPE", "/cases/0/0"), (op.cases([True, 1], [True, "x"]), "TYPE", "/cases/1/1"),
    (op.cases([True, 1], 2, [True, 3]), "SCHEMA", "/cases/1"),
    (op.round(1, 21), "SCHEMA", "/round/1"), (op.round(1, 0.5), "SCHEMA", "/round/1"), (op.round(1, item("n")), "SCHEMA", "/round/1"),
    (op.padLeft("a", 3, "ab"), "SCHEMA", "/padLeft/2"), (op.padLeft("a", 0, "b"), "SCHEMA", "/padLeft/1"),
    (op.toDate("x", "iso"), "SCHEMA", "/toDate/1"), (op.age(item("d"), item("d"), "hours"), "SCHEMA", "/age/2"),
    (op.format(item("d"), "yyy"), "SCHEMA", "/format/1"), (op.format(item("d"), "HH:mm"), "SCHEMA", "/format/1"), (op.format(item("d"), "MMMM", "de"), "SCHEMA", "/format/2"), (op.format(item("d"), "MMMM", item("t")), "SCHEMA", "/format/2"), (op.format(item("n"), "yyyy"), "TYPE", "/format/0"),
    (op.rows("nobody"), "REFERENCE", "/rows"), (op.countRows("n"), "REFERENCE", "/countRows"), (op.countRows(item("n")), "TYPE", "/countRows"),
    (op.countRows("visits", 1), "TYPE", "/countRows/1"), (op.each("visits", None), "TYPE", "/each/1"),
    # Whether the row of the loop is meant or the one of the rule cannot be told.
    (op.each("visits", {"stored": "weight"}), "REFERENCE", "/each/1/stored"), (op.countRows("visits", op.gt({"stored": "weight"}, 5)), "REFERENCE", "/countRows/1/gt/0/stored"),
    (op.each(HISTORY, item("weight")), "REFERENCE", "/each/1/item"), (op.each(HISTORY, row("x")), "REFERENCE", "/each/1/var"),
    (op.add(op.rows("visits")), "TYPE", "/add"), (op.answered(items(["n"])), "TYPE", "/answered"), (op.at(item("n"), 0), "TYPE", "/at/0"),
    (1234567890123456, "SCHEMA", ""), (0.1234567890123456, "SCHEMA", ""), (op.add(1, 1e-16), "SCHEMA", "/add/1"),
]


# ---- calculations of the existing forms

def calculation(name, types, expression, reference, answers, legacy=None):
    """Each entry of answers is a dictionary of typed values, or only the values in the order of the types.
    The reference gets every answer, or the dictionary as it is when there are many. A legacy function repeats the binary
    arithmetic of the page, and has to give the same."""
    vectors = []
    for given in answers:
        given = given if isinstance(given, dict) else dict(zip(types, given if isinstance(given, tuple) else (given,)))
        given = {key: value for key, value in given.items() if value is not None}
        full = {key: given.get(key) for key in types}
        expected = canonical(reference(**full) if len(types) <= 12 else reference(given))
        if legacy and canonical(legacy(**full)) != expected:
            raise AssertionError(f"{name}: {given} is {expected}, the legacy page gives {canonical(legacy(**full))}")
        vectors.append({"answers": entered(given), "expected": expected})
    return {"name": name, "types": types, "expression": expression, "vectors": vectors}


def D(text):
    return Decimal(text)


def on(text):
    return date.fromisoformat(text)


def exact(function):
    """Runs a reference with enough digits; a missing argument makes the result missing."""
    def run(**answers):
        if None in answers.values():
            return None
        with localcontext() as context:
            context.prec = 60
            return function(**answers)
    return run


def half_up(value, digits=0):
    return value.quantize(Decimal(1).scaleb(-digits), ROUND_HALF_UP)


def nearest_tenth(tenths):
    """Math.round(tenths) / 10 of the pages, in binary."""
    return Decimal(repr(math.floor(tenths + 0.5) / 10))


NUMBER, TEXT, YES, DATE = "decimal", "text", "boolean", "date"


@exact
def pounds_reference(pounds):
    kg = half_up(pounds * D("0.4536"), 1)
    return kg if pounds > 5 and kg < 1000 else None


def pounds_legacy(pounds):
    kg = nearest_tenth(float(pounds or 0) * 10 * 0.4536)
    return kg if (pounds or 0) > 5 and kg < 1000 else None


# Body mass index, one decimal.
def measured(function):
    return lambda weight, height: None if None in (weight, height) or weight <= 0 or height <= 0 else function(weight, height)


bmi_exact = exact(lambda weight, height: half_up(weight / (height / 100) ** 2, 1))
bmi_reference = measured(lambda weight, height: bmi_exact(weight=weight, height=height))
bmi_legacy = measured(lambda weight, height: nearest_tenth(float(weight) * 10 / (float(height) / 100) ** 2))


def weights_and_heights():
    # Pounds to kilograms, nearest tenth, only above 5 lb and below 1000 kg.
    kilograms = op.round(op.mul(item("pounds"), 0.4536), 1)
    yield calculation("weight from pounds", {"pounds": NUMBER},
                      op.if_(op.and_(op.gt(item("pounds"), 5), op.lt(kilograms, 1000)), kilograms, None), pounds_reference,
                      [None, D("0"), D("5"), D("5.1"), D("-10"), D("150"), D("62.5"), D("187.5"), D("2204.4"), D("2204.5"), D("2204.6")], pounds_legacy)

    # Two-way conversion with a factor, three decimals as text.
    yield calculation("kilograms to pounds", {"kg": NUMBER}, op.fixed(op.mul(item("kg"), 2.20462262185), 3),
                      exact(lambda kg: format(half_up(kg * D("2.20462262185"), 3), "f")), [None, D("0"), D("1"), D("72.5"), D("0.001"), D("999.9")])
    yield calculation("pounds to kilograms", {"lb": NUMBER}, op.fixed(op.div(item("lb"), 2.20462262185), 3),
                      exact(lambda lb: format(half_up(lb / D("2.20462262185"), 3), "f")), [None, D("0"), D("1"), D("160"), D("2.205")])

    # Feet and inches to centimetres. Inches may be left out.
    inches = op.first(item("inches"), 0)
    yield calculation("height from feet and inches", {"feet": NUMBER, "inches": NUMBER},
                      op.if_(op.lt(inches, 12), op.round(op.add(op.mul(item("feet"), 30.48), op.mul(inches, 2.54)), 1), None),
                      lambda feet, inches: None if feet is None or (inches or 0) >= 12 else half_up(feet * D("30.48") + (inches or 0) * D("2.54"), 1),
                      [(D("5"), D("7")), (D("5"), None), (None, D("7")), (D("0"), D("0")), (D("5"), D("12")), (D("5"), D("11.99")), (D("6"), D("2.5")), (D("0"), D("1.5"))],
                      lambda feet, inches: None if feet is None or (inches or 0) >= 12 else nearest_tenth((float(feet) * 30.48 + float(inches or 0) * 2.54) * 10))
    yield calculation("body mass index", {"weight": NUMBER, "height": NUMBER},
                      op.if_(op.and_(op.gt(item("weight"), 0), op.gt(item("height"), 0)),
                             op.round(op.div(item("weight"), op.pow(op.div(item("height"), 100), 2)), 1), None),
                      bmi_reference,
                      [(D("70"), D("175")), (D("70.55"), D("169.5")), (None, D("170")), (D("70"), None), (D("0"), D("170")), (D("70"), D("0")), (D("-70"), D("170")),
                       (D("98"), D("200")), (D("97.8"), D("200")), (D("250"), D("100")), (D("3.2"), D("50"))], bmi_legacy)


# Age in years or months with one decimal, rounded down, as plotted on a growth chart.
def growth(period, legacy):
    def reference(birth, visit):
        if None in (birth, visit) or visit < birth:
            return None
        tenths = (visit - birth).days * 10
        if legacy:
            return f"{math.floor(tenths / period) / 10:.1f}"
        return format((tenths / D(str(period))).to_integral_value(ROUND_FLOOR) / 10, ".1f")
    return reference


def growth_ages():
    lived = op.days(item("birth"), item("visit"))
    for label, period in (("years", 365), ("months", 30.5)):
        yield calculation("growth chart age in " + label, {"birth": DATE, "visit": DATE},
                          op.if_(op.ge(lived, 0), op.fixed(op.div(op.floor(op.div(op.mul(lived, 10), period)), 10), 1), None), growth(period, False),
                          [(on("2020-02-29"), on("2020-02-29")), (on("2020-02-29"), on("2021-02-28")), (on("2020-02-29"), on("2021-02-27")), (on("2024-01-01"), on("2024-03-02")),
                           (on("2024-01-02"), on("2024-01-01")), (None, on("2024-01-01")), (on("2024-01-01"), None)], growth(period, True))


# Questionnaires with one check box per answer. The names are question + answer.
def weighted(options, unanswered):
    """Sum of the weights of the ticked boxes; boxes of one weight are counted together."""
    by_weight = {}
    for name, weight in options.items():
        by_weight.setdefault(weight, []).append(name)
    total = op.add(*[op.mul(weight, op.count(items(names))) for weight, names in sorted(by_weight.items()) if weight])
    return total if unanswered == 0 else op.if_(op.or_(items(options)), total, unanswered)


def ticked(options, unanswered):
    def reference(answers):
        chosen = [options[name] for name, value in answers.items() if value]
        return sum(chosen) if chosen else unanswered
    return reference


def choose(questions, letters, pick):
    return {f"q{question}{letters[pick(question)]}": True for question in questions}


def five_answers(number, **texts):
    if number is None and not any(texts.values()):
        return None
    says_yes = [(text or "").lower() == "yes" for text in texts.values()]
    return 2 * ((number or 0) > 2) + 2 * says_yes[0] + sum(says_yes[1:])


def points(name, weight):
    return op.if_(op.eq(op.lower(item(name)), "yes"), weight, 0)


# Means that accept a few unanswered questions. The divisor is the number of questions, not of answers.
def mean_of(names, allowed, digits):
    return op.if_(op.le(op.sub(len(names), op.count(items(names))), allowed), op.round(op.div(op.sum(items(names)), len(names)), digits), None)


def mean_reference(allowed, digits):
    def reference(**answers):
        present = [value for value in answers.values() if value is not None]
        if not present or len(answers) - len(present) > allowed:
            return None
        with localcontext() as context:
            context.prec = 60
            return half_up(sum(present) / len(answers), digits)
    return reference


def questionnaires():
    ten = {f"q{q}{letter}": (value if q in (1, 2, 4) else 3 - value) for q in range(1, 11) for value, letter in enumerate("abcd")}
    yield calculation("ten questions with reversed weights", {name: YES for name in ten}, weighted(ten, None), ticked(ten, None),
                      [{}, {"q1a": True}, {"q1d": True, "q3d": True}, choose(range(1, 11), "abcd", lambda q: 0), choose(range(1, 11), "abcd", lambda q: 3),
                       choose(range(1, 11), "abcd", lambda q: 3 if q in (1, 2, 4) else 0), {"q1a": False, "q2c": True}])
    twenty = {f"q{q}{letter}": (3 - value if q in (4, 8, 12, 16) else value) for q in range(1, 21) for value, letter in enumerate("abcd")}
    yield calculation("twenty questions with four reversed", {name: YES for name in twenty}, weighted(twenty, 0), ticked(twenty, 0),
                      [{}, choose(range(1, 21), "abcd", lambda q: 0), choose(range(1, 21), "abcd", lambda q: 3),
                       choose(range(1, 21), "abcd", lambda q: 0 if q in (4, 8, 12, 16) else 3), choose(range(1, 8), "abcd", lambda q: q % 4)])
    long = {f"q{q}{letter}": 5 - value for q in range(1, 33) for value, letter in enumerate("abcde")}
    yield calculation("thirty-two questions with five weights", {name: YES for name in long}, weighted(long, 0), ticked(long, 0),
                      [{}, choose(range(1, 33), "abcde", lambda q: 0), choose(range(1, 33), "abcde", lambda q: 4), choose(range(1, 30), "abcde", lambda q: q % 5)])
    yield calculation("number of boxes", {f"b{i}": YES for i in range(1, 14)}, op.count(items(f"b{i}" for i in range(1, 14))),
                      lambda answers: sum(answers.values()), [{}, {"b1": True}, {"b1": False, "b13": True}, {f"b{i}": True for i in range(1, 14)}])
    yield calculation("five questions with a number and four texts", {"number": NUMBER, "first": TEXT, "second": TEXT, "third": TEXT, "fourth": TEXT},
                      op.if_(op.anyAnswered(item("number"), item("first"), item("second"), item("third"), item("fourth")),
                             op.add(op.if_(op.gt(item("number"), 2), 2, 0), points("first", 2), points("second", 1), points("third", 1), points("fourth", 1)), None),
                      five_answers, [{}, {"number": D("0")}, {"number": D("2")}, {"number": D("3")}, (D("5"), "Yes", "YES", "yes", "Yes"), (None, "No", "No", "No", "No"),
                                     (None, "Yes", None, None, None), (D("2"), "no", "yes", None, "x")])


def categories_and_means():
    # Codes with points, and a category for the sum.
    minutes = {"none": 0, "under30": 15, "under60": 45, "under180": 120, "over180": 180}
    yield calculation("sum of coded minutes", {"walk": TEXT, "swim": TEXT, "cycle": TEXT}, op.sum(*[op.map(item(name), minutes) for name in ("walk", "swim", "cycle")]),
                      lambda **answers: sum(known) if (known := [minutes[value] for value in answers.values() if value in minutes]) else None,
                      [{}, ("none", None, None), ("under30", "over180", "under60"), ("unknown", None, None), ("unknown", "under180", None), ("over180", "over180", "over180")])
    for limits in ((0, 1, 6, 11), (0, 1, 19, 48)):
        yield calculation(f"category from {limits[2]} and {limits[3]}", {"total": NUMBER, "taken": YES},
                          op.if_(item("taken"), op.bands(item("total"), [[limit, i + 1] for i, limit in enumerate(limits)]), 1),
                          lambda total, taken, limits=limits: 1 if not taken else None if total is None or total < 0 else sum(total >= limit for limit in limits),
                          [(D(str(value)), True) for value in (-1, 0, 0.99, 1, limits[2] - 0.01, limits[2], limits[3], 1000)] + [(None, True), (D("30"), False), (D("30"), None), (None, None)])
    for count, allowed, digits in ((6, 2, 2), (3, 1, 2), (3, 0, 2), (4, 1, 0)):
        names = [f"a{i}" for i in range(1, count + 1)]
        scores = [D("1.5"), D("2"), D("3"), D("4.25"), D("0"), D("5")][:count]
        yield calculation(f"mean of {count} with {allowed} missing", {name: NUMBER for name in names}, mean_of(names, allowed, digits), mean_reference(allowed, digits),
                          [{}, tuple(scores), tuple(scores[:-1]), tuple([None] * (allowed + 1) + scores[allowed + 1:]), tuple([None] * allowed + scores[allowed:]),
                           tuple([D("0.01")] * (count - 1) + [D("0.02")]), tuple([D("-1.005")] * count), tuple([D("0")] * count)])
    yield calculation("whole dollars", {"amount": NUMBER}, op.round(item("amount"), 0), exact(lambda amount: half_up(amount)),
                      [None, D("0"), D("0.49"), D("0.50"), D("1.5"), D("2.5"), D("9998.995")])
# Filtration rate: 186 x (creatinine / 88.4)^-1.154 x years^-0.203, x 0.742 for one sex, at most 90, for ages 18 to 85.
FACTORS = {"F": D("0.742"), "M": D("1")}


def rate(creatinine, sex, birth, today):
    """Unrounded, or None when the page gives no estimate."""
    if None in (creatinine, sex, birth, today) or not 10 <= creatinine <= 999 or creatinine % 1 or sex.strip().upper() not in FACTORS:
        return None
    if not 18 <= today.year - birth.year <= 85:
        return None
    with localcontext() as context:
        context.prec = 60
        return min(Decimal(90), 186 * (creatinine / D("88.4")) ** D("-1.154") * Decimal(today.year - birth.year) ** D("-0.203") * FACTORS[sex.strip().upper()])


def rate_legacy(creatinine, sex, birth, today):
    if rate(creatinine, sex, birth, today) is None:
        return None
    factor = 0.742 if sex.strip().upper() == "F" else 1
    return math.floor(min(186 * (float(creatinine) / 88.4) ** -1.154 * (today.year - birth.year) ** -0.203 * factor, 90) + 0.5)


def real_power(base, exponent):
    """12 significant digits; the result of a whole exponent up to 64 stays exact."""
    if None in (base, exponent) or base <= 0:
        return None
    with localcontext() as context:
        context.prec = 80
        value = (exponent * base.ln()).exp()
        context.prec = 12
        return +value if value < Decimal(10) ** 30 else None


TODAY = on("2026-06-01")


def near_a_boundary():
    """Every whole creatinine, age and sex whose estimate is within 0.001 of a rounding boundary."""
    with localcontext() as context:
        context.prec = 40
        by_creatinine = {c: 186 * (c / D("88.4")) ** D("-1.154") for c in range(10, 1000)}
        by_age = {years: Decimal(years) ** D("-0.203") for years in range(18, 86)}
        for c, first in by_creatinine.items():
            for years, second in by_age.items():
                for sex, factor in FACTORS.items():
                    value = first * second * factor
                    if value < D("90.001") and abs(value % 1 - D("0.5")) < D("0.001"):
                        yield D(str(c)), sex, date(2026 - years, 12, 31), TODAY


def filtration():
    yield calculation("real power", {"base": NUMBER, "exponent": NUMBER}, op.pow(item("base"), item("exponent")), real_power,
                      [(D(base), D(exponent)) for base, exponent in
                       (("2", "0.5"), ("0.0001", "-1.154"), ("999.9", "-0.203"), ("1.000000001", "0.5"), ("0.999999999", "-7.25"), ("7", "64.5"), ("10", "29.999"), ("10", "30.001"),
                        ("0.1", "-29.5"), ("0.5", "65"), ("123456789012345678901234.5678", "0.3333333333"), ("88.4", "-2"), ("3", "-0.000000001"), ("-2", "0.5"), ("0", "0.5"))]
                      + [(None, D("2.5")), (D("2"), None)])
    years = op.sub(op.year(item("today")), op.year(item("birth")))
    sex = op.upper(op.trim(item("sex")))
    estimate = op.mul(186, op.pow(op.div(item("creatinine"), 88.4), -1.154), op.pow(years, -0.203), op.if_(op.eq(sex, "F"), 0.742, 1))
    yield calculation("filtration rate", {"creatinine": NUMBER, "sex": TEXT, "birth": DATE, "today": DATE},
                      op.if_(op.and_(op.eq(item("creatinine"), op.floor(item("creatinine"))), op.ge(item("creatinine"), 10), op.le(item("creatinine"), 999),
                                     op.in_(sex, ["F", "M"]), op.ge(years, 18), op.le(years, 85)), op.round(op.min2(estimate, 90), 0), None),
                      lambda **answers: None if rate(**answers) is None else half_up(rate(**answers)),
                      [(D(c), sex, on(birth), TODAY) for c, sex, birth in
                       (("88", "M", "1960-12-31"), ("88", "F", "1960-12-31"), ("120", "f ", "1941-01-01"), ("120", "M", "1940-01-01"), ("250", "M", "2008-12-31"),
                        ("250", "M", "2009-01-01"), ("10", "M", "1990-01-01"), ("999", "F", "1950-01-01"), ("9", "M", "1960-01-01"), ("1000", "M", "1960-01-01"),
                        ("88.5", "M", "1960-01-01"), ("88", "X", "1960-01-01"), ("0", "M", "1960-01-01"))]
                      + [(None, "M", on("1960-01-01"), TODAY), (D("88"), None, on("1960-01-01"), TODAY), (D("88"), "M", None, TODAY), *near_a_boundary()], rate_legacy)


def weeks(form, otherwise=None):
    def reference(due, visit):
        days = -1 if None in (due, visit) else 280 - (due - visit).days
        return form.format(*divmod(days, 7)) if days >= 0 else otherwise
    return reference


def gestation_weeks():
    # Gestation, from an estimated due date 280 days after the start.
    gestation = op.add(280, op.days(item("due"), item("visit")))
    visits = [(on("2026-10-08"), on(visit)) for visit in ("2026-01-01", "2025-12-31", "2026-01-07", "2026-01-08", "2026-10-08", "2026-10-20", "2024-02-29")]
    visits += [(None, on("2026-01-01")), (on("2026-10-08"), None)]
    for name, texts, form in (("weeks and days with a slash", ("w/", "d"), "{}w/{}d"), ("weeks and days with a plus", ("w+",), "{}w+{}")):
        yield calculation("gestation in " + name, {"due": DATE, "visit": DATE},
                          op.if_(op.ge(gestation, 0), op.concat(op.text(op.idiv(gestation, 7)), texts[0], op.text(op.mod(gestation, 7)), *texts[1:]), None), weeks(form), visits)
    yield calculation("completed weeks or unknown", {"due": DATE, "visit": DATE},
                      op.first(op.text(op.age(op.addDays(item("due"), -280), item("visit"), "weeks")), "Unknown"), weeks("{}", "Unknown"), visits)
    yield calculation("due date", {"period": DATE}, op.addDays(item("period"), 280), lambda period: period and period + timedelta(280),
                      [None, on("2026-01-01"), on("2024-02-29"), on("2025-12-31"), on("2023-05-25")])


# Ages
def years_old(birth, today):
    return None if None in (birth, today) or birth > today else today.year - birth.year - ((today.month, today.day) < (birth.month, birth.day))


def completed_months(birth, today):
    """Text of years and months. A birthday on a day that the month lacks falls on the first day of the next one."""
    if None in (birth, today) or birth > today:
        return None
    months = (today.year - birth.year) * 12 + today.month - birth.month - (today.day < birth.day)
    return "{} years {} months".format(*divmod(months, 12))


def chart_age(birth, today):
    """The age text of the chart. It counts 365 days for the whole year between, also in a leap year."""
    if None in (birth, today):
        return None
    if today < birth:
        return "Not Born"
    if years_old(birth, today) >= 2:
        return f"{years_old(birth, today)} years"
    last = date(birth.year, 12, 31)
    days = (today - birth).days if today.year - birth.year < 2 else (last - birth).days + today.timetuple().tm_yday + 365
    if days // 7 > 9:
        return f"{days // 30} months"
    return f"{days // 7} weeks" if days >= 14 else f"{days} days"


def completed_ages():
    ages = [(on("1996-02-29"), on(text)) for text in ("2026-02-28", "2026-03-01", "2024-02-29", "2024-02-28", "1996-02-29", "1996-02-28")]
    ages += [(None, on("2026-01-01")), (on("1990-07-15"), on("2026-07-14")), (on("1990-07-15"), on("2026-07-15"))]
    birthday = op.sub(op.sub(op.year(item("today")), op.year(item("birth"))), op.if_(op.lt(op.format(item("today"), "MM-dd"), op.format(item("birth"), "MM-dd")), 1, 0))
    yield calculation("age by month and day", {"birth": DATE, "today": DATE}, op.if_(op.le(item("birth"), item("today")), birthday, None), years_old, ages)
    months = op.age(item("birth"), item("today"), "months")
    yield calculation("age in completed years and months", {"birth": DATE, "today": DATE},
                      op.if_(op.answered(months), op.concat(op.text(op.idiv(months, 12)), " years ", op.text(op.mod(months, 12)), " months"), None), completed_months,
                      ages + [(on("2026-01-31"), on("2026-02-28")), (on("2026-01-31"), on("2026-03-01")), (on("2026-01-31"), on("2026-03-30"))])
    between = op.days(op.date(op.add(op.year(item("birth")), 1), 1, 1), op.date(op.add(op.year(item("birth")), 2), 1, 1))
    span = op.sub(op.year(item("today")), op.year(item("birth")))
    counted = op.sub(op.days(item("birth"), item("today")), op.if_(op.and_(op.eq(span, 2), op.eq(between, 366)), 1, 0))
    yield calculation("age text of the chart", {"birth": DATE, "today": DATE},
                      op.cases([op.not_(op.allAnswered(item("birth"), item("today"))), None], [op.lt(item("today"), item("birth")), "Not Born"],
                               [op.ge(birthday, 2), op.concat(op.text(birthday), " years")], [op.ge(counted, 70), op.concat(op.text(op.idiv(counted, 30)), " months")],
                               [op.ge(counted, 14), op.concat(op.text(op.idiv(counted, 7)), " weeks")], op.concat(op.text(counted), " days")),
                      chart_age, ages + [(on("2026-01-01"), on(text)) for text in ("2026-01-01", "2026-01-14", "2026-01-15", "2026-03-11", "2026-03-12", "2027-12-31", "2028-01-01", "2025-12-31")]
                      + [(on("2023-06-30"), on("2025-06-29")), (on("2022-06-30"), on("2024-06-29")), (on("2023-03-10"), on("2025-01-28")), (on("2023-03-10"), on("2025-01-29"))])


def moment(local, zone):
    """A time that occurs twice is the first of the two (fold 0). One that the clocks skip is another time when it comes back from UTC, and does not exist."""
    instant = local.replace(tzinfo=ZoneInfo(zone)).astimezone(timezone.utc)
    return instant if instant.astimezone(ZoneInfo(zone)).replace(tzinfo=None) == local else None


# Time between two clinic-local moments, in three notations.
def passed(start, started, end, ended):
    if None in (start, started, end, ended):
        return None
    moments = []
    for day_of, clock in ((start, started), (end, ended)):
        local = datetime.combine(day_of, datetime.strptime(clock, "%H:%M").time())
        moments.append(moment(local, ZONE))
    if None in moments:
        return None
    minutes = int((moments[1] - moments[0]).total_seconds()) // 60
    return minutes if minutes >= 0 else None


def combined(start, end):
    try:
        moments = [datetime.strptime(text, "%d/%m/%Y %H:%M") for text in (start, end)]
    except (TypeError, ValueError):
        return None
    return passed(*[part for moment in moments for part in (moment.date(), moment.strftime("%H:%M"))])


def elapsed_times():
    moments = [(on(a), b, on(c), d) for a, b, c, d in
               (("2026-01-31", "22:15", "2026-02-01", "03:05"), ("2026-01-31", "22:15", "2026-01-31", "22:15"), ("2026-01-31", "22:15", "2026-01-31", "22:14"),
                ("2026-03-07", "23:00", "2026-03-08", "07:00"), ("2026-03-08", "02:30", "2026-03-08", "07:00"), ("2026-10-31", "23:00", "2026-11-01", "07:00"),
                ("2026-10-31", "23:00", "2026-11-01", "01:30"), ("2025-12-30", "00:00", "2026-01-04", "04:59"))]
    moments += [(None, "10:00", on("2026-01-01"), "11:00"), (on("2026-01-01"), "10:00", on("2026-01-01"), None)]
    total = op.elapsed(item("start"), item("started"), item("end"), item("ended"))
    for name, result, form in (("hours", op.idiv(total, 60), "{}"), ("minutes after the hours", op.mod(total, 60), "{1}"),
                               ("time as a clock", op.concat(op.text(op.idiv(total, 60)), ":", op.padLeft(op.text(op.mod(total, 60)), 2, "0")), "{}:{:02}")):
        yield calculation("elapsed " + name, {"start": DATE, "started": TEXT, "end": DATE, "ended": TEXT}, op.if_(op.ge(total, 0), result, None),
                          lambda form=form, **moment: None if passed(**moment) is None else form.format(*divmod(passed(**moment), 60)), moments)
    both = op.elapsed(*[part for name in ("start", "end") for part in (op.toDate(op.at(op.split(item(name), " "), 0), "day-first"), op.at(op.split(item(name), " "), 1))])
    yield calculation("elapsed minutes of combined texts", {"start": TEXT, "end": TEXT}, op.if_(op.ge(both, 0), both, None), combined,
                      [("31/01/2026 22:15", "01/02/2026 03:05"), ("31/01/2026", "01/02/2026 03:05"), ("31/02/2026 10:00", "01/03/2026 03:05"), (None, "01/02/2026 03:05"),
                       ("1/2/2026 09:00", "1/2/2026 09:01"), ("02/02/2026 09:00", "01/02/2026 09:00")])


def two_numbers(value):
    parts = (value or "").split("/")
    return len(parts) == 2 and all(part.isascii() and part.isdigit() and 2 <= len(part) <= 3 for part in parts)


def either(text):
    for pattern in ("%Y-%m-%d", "%Y/%m/%d", "%d/%m/%Y", "%d-%m-%Y"):
        try:
            return datetime.strptime(text or "", pattern).date()
        except ValueError:
            pass
    return None


def levels_and_texts():
    # Highest ticked level, and formats of a text.
    levels = [f"level{i}" for i in range(1, 5)]
    yield calculation("highest level", {name: YES for name in levels}, op.cases(*[[item(f"level{i}"), i] for i in (4, 3, 2, 1)], 0),
                      lambda **levels: max((i for i, value in enumerate(levels.values(), 1) if value), default=0),
                      [{}, {"level1": True}, {"level1": True, "level3": True}, {"level4": True, "level1": False}])
    parts = op.split(item("value"), "/")
    yield calculation("two whole numbers with a slash", {"value": TEXT},
                      op.and_(op.eq(item("value"), op.join("/", op.at(parts, 0), op.at(parts, 1))),
                              *[check for i in (0, 1) for check in (op.consistsOf(op.at(parts, i), "0123456789"), op.in_(op.length(op.at(parts, i)), [2, 3]))]),
                      two_numbers, ["120/80", "120/80/", "/80", "120/", "120", "1200/80", "12a/80", "120 / 80", None])
    yield calculation("area of a postal code", {"code": TEXT}, op.upper(op.slice(op.replace(item("code"), " ", ""), 0, 3)), lambda code: (code or "").replace(" ", "").upper()[:3] or None,
                      [None, "m5v 2t6", "M5", " k1a0b1"])
    yield calculation("name and address", {"last": TEXT, "first": TEXT, "street": TEXT, "city": TEXT},
                      op.join("\n", op.join(", ", op.upper(item("last")), item("first")), op.join(", ", item("street"), item("city"))),
                      lambda last, first, street, city: "\n".join(filter(None, (", ".join(filter(None, pair)) for pair in ((last and last.upper(), first), (street, city))))) or None,
                      [("FAKE-Smith", "Ann", "1 Main St", "Ottawa"), ("FAKE-Smith", None, None, "Ottawa"), (None, None, None, None), (None, "Ann", "1 Main St", None)])
    yield calculation("date in one of two orders", {"text": TEXT}, op.first(op.toDate(item("text"), "year-first"), op.toDate(item("text"), "day-first")), either,
                      ["2026-02-03", "03/02/2026", "03/13/2026", "2026/2/3", "Feb 3", None])
    yield calculation("printable basic letters only", {"text": TEXT}, op.or_(op.missing(item("text")), op.consistsOf(item("text"), "".join(map(chr, range(32, 127))))),
                      lambda text: all(32 <= ord(character) < 127 for character in text or ""), [None, "A~ z", "é", "a\tb", "\U0001F600"])


# One function for each subject: Semgrep follows the values through a whole function, and as statements of the module this took longer than its limit.
OPERATOR_SUBJECTS = (references_and_literals, logic_and_presence, comparisons, arithmetic, lists_and_selection, texts, days_and_times, rows)
CALCULATION_SUBJECTS = (weights_and_heights, growth_ages, questionnaires, categories_and_means, filtration, gestation_weeks, completed_ages, elapsed_times, levels_and_texts)


# ---- output

def before(release):
    return {"record": "savedBefore", "release": release}


def before_reference(first, release):
    """The earlier program is before every release. Part by part, so that 1.10.0 follows 1.9.12."""
    if first == "":
        return True
    parts = (first or "").split(".")
    return [int(part) for part in parts] < [int(part) for part in release.split(".")] if len(parts) == 3 else None


def saved_before():
    """For each context after the first: releases around the first one, and what a condition makes of it."""
    for context, first in enumerate(FIRST_RELEASES.values(), 1):
        for release in ("0.0.0", "1.9.12", "1.10.0", "1.10.1", "2.0.0"):
            yield {"expression": before(release), "context": context, "expected": canonical(before_reference(first, release))}
        yield {"expression": op.if_(before("1.10.0"), "1980", "today"), "context": context, "expected": "1980" if before_reference(first, "1.10.0") else "today"}


def clock_changes():
    """The nights of 2025 on which the clocks went forward and back, in two zones of Canada and in one that has no change."""
    pairs = [("2025-03-07 12:00", "2025-03-08 12:00"), ("2025-03-08 12:00", "2025-03-09 12:00"), ("2025-03-09 01:30", "2025-03-09 03:15"), ("2025-03-09 01:59", "2025-03-09 03:00"),
             ("2025-03-09 02:30", "2025-03-09 05:15"), ("2025-03-09 01:15", "2025-03-09 02:00"), ("2025-11-01 23:41", "2025-11-02 03:54"), ("2025-11-02 00:41", "2025-11-02 01:54"),
             ("2025-11-02 01:41", "2025-11-02 01:54"), ("2025-11-02 01:54", "2025-11-02 01:41"), ("2025-11-02 01:59", "2025-11-02 02:00"), ("2025-11-02 01:41", "2025-11-03 10:00"),
             ("1026-01-02 05:00", "2025-11-02 10:00"), ("2025-11-02 10:00", "1026-01-02 05:00")]
    for context, zone in enumerate(ZONES, 1 + len(FIRST_RELEASES)):
        for texts in pairs:
            start, end = (moment(datetime.strptime(text, "%Y-%m-%d %H:%M"), zone) for text in texts)
            passes = None if None in (start, end) else str(int((end - start).total_seconds() / 60))
            yield {"expression": op.elapsed(*[part for text in texts for part in (day(text[:10]), text[11:])]), "context": context, "expected": passes}
        # A complete time that its day does not have, as docs/native-forms/spec/expressions.md shows it.
        for on_day, clock in (("2025-03-09", "02:30"), ("2025-03-09", "03:00"), ("2025-11-02", "01:30"), ("2025-03-09", "2:"), ("2025-03-10", "02:30")):
            is_skipped = clock != "2:" and moment(datetime.strptime(f"{on_day} {clock}", "%Y-%m-%d %H:%M"), zone) is None
            yield {"expression": op.and_(op.answered(day(on_day)), op.answered(op.minutes(clock)), op.missing(op.elapsed(day(on_day), clock, day(on_day), "12:00"))),
                   "context": context, "expected": canonical(is_skipped)}


def fixtures():
    return {
        "about": "Generated by scripts/native-forms/expression-vectors.py. Values are canonical text, null is missing.",
        "operators": OPERATORS,
        "types": TYPES,
        "contexts": [CONTEXT, *({"record": {"firstRelease": first}} for first in FIRST_RELEASES.values()), *({"zone": zone} for zone in ZONES)],
        "vectors": [*({"expression": expression, "expected": expected} for subject in OPERATOR_SUBJECTS for expression, expected in subject()), *saved_before(), *clock_changes()],
        "months": [{"locale": locale, "pattern": pattern, "expected": expected} for locale, pattern, expected in MONTHS],
        "choices": [{"expression": expression, "position": position, "isCertain": certain} for expression, position, certain in CHOICES],
        "errors": [{"expression": expression, "code": code, "pointer": pointer} for expression, code, pointer in ERRORS],
        "calculations": [entry for subject in CALCULATION_SUBJECTS for entry in subject()],
    }


def line(value):
    return json.dumps(value, ensure_ascii=False)


def written(value):
    """One vector per line, so that a change shows up as a small difference."""
    parts = []
    for key, entry in value.items():
        if key == "calculations":
            entries = ['{"name": %s, "types": %s,\n     "expression": %s,\n     "vectors": [\n       %s]}'
                       % (line(c["name"]), line(c["types"]), line(c["expression"]), ",\n       ".join(map(line, c["vectors"]))) for c in entry]
        else:
            entries = list(map(line, entry)) if isinstance(entry, list) else None
        parts.append(f'  "{key}": ' + (line(entry) if entries is None else "[\n    " + ",\n    ".join(entries) + "\n  ]"))
    return "{\n" + ",\n".join(parts) + "\n}\n"


def compare_with_legacy():
    """Every tenth of a pound, and every half kilogram and half centimetre of a plausible size."""
    sweeps = (("weight from pounds", pounds_reference, pounds_legacy, ({"pounds": D(n) / 10} for n in range(51, 10000))),
              ("body mass index", bmi_reference, bmi_legacy, ({"weight": D(w) / 2, "height": D(h) / 2} for w in range(4, 500) for h in range(80, 440))))
    for name, reference, legacy, sweep in sweeps:
        count, different = 0, []
        for answers in sweep:
            count += 1
            if reference(**answers) != legacy(**answers):
                different.append(f"{'/'.join(map(str, answers.values()))}: {reference(**answers)}, the page gives {legacy(**answers)}")
        print(f"{name}: {len(different)} of {count} differ", *different[:12], sep="\n  ")


if __name__ == "__main__":
    if sys.argv[1:] == ["--legacy"]:
        compare_with_legacy()
    elif sys.argv[1:] != ["--check"]:
        FILE.write_text(written(fixtures()), encoding="utf-8")
    elif FILE.read_text(encoding="utf-8") != written(fixtures()):
        sys.exit(f"{FILE} is not up to date")
