# SPDX-License-Identifier: AGPL-3.0-or-later
"""Validate a complete replay CSV and print medians for the report."""
import csv
import statistics
import sys


def summarize(source):
    days = {}
    for raw in csv.DictReader(source):
        arm = raw.pop("arm")
        day = {key: int(value) for key, value in raw.items()}
        key = day["size"], arm, day["run"]
        if key in days or day["errors"] or day["sql"] != 37 + day["opens"] + day["unused"]:
            raise ValueError(f"Duplicate, failed or inconsistent day {key}")
        if day["unused"] != day["loads"] - day["hits"] or not (
            0 <= day["invalidated"] <= day["unused"]
            and 0 <= day["pm_hits"] <= day["hits"] <= day["opens"]
        ):
            raise ValueError(f"Inconsistent hit accounting {key}")
        days[key] = day
    for size in (16, 64):
        for arm in ("A", "B", "C", "D15", "D5", "E"):
            cold, *steady = (days.pop((size, arm, run)) for run in range(6))
            fields = "loads hits pm_hits unused sql cpu_ms p50_us p95_us probe95_us"
            values = [statistics.median(d[k] for d in steady) for k in fields.split()]
            print(size, arm, *values, cold["prime_us"], cold["am_us"])
    if days:
        raise ValueError("Unexpected configurations")


if __name__ == "__main__":
    summarize(sys.stdin)
