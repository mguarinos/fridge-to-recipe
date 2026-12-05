#!/usr/bin/env python3
"""Summarise evaluation reports into eval/RESULTS.md and write the rating sheets.

Standard library only. For each model, strategy and prompt version the newest complete report is
used (the newest incomplete one if there is no complete one). See docs/EVALUATION.md.
"""

import argparse
import csv
import io
import json
import math
import statistics
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCHEMA_VERSION = 1

JSON_TARGET = 0.90
LANGUAGE_TARGET = 0.95
COOK_TARGET = 0.60
TIME_TARGET_MS = 45_000

PASS, FAIL, REVIEW, PENDING, INCOMPLETE = "PASS", "FAIL", "REVIEW", "PENDING", "INCOMPLETE"

RATING_COLUMNS = [
    "case_id", "language", "category", "recipe_index", "title", "minutes", "used", "missing",
    "steps", "max_minutes", "avoid", "would_cook", "comment",
]
YES = {"y", "yes", "1", "true", "oui", "o", "si", "sí", "s"}
NO = {"n", "no", "0", "false", "non"}

# (label, GenerationStats key, scale, decimals, cold calls only)
STAT_FIELDS = [
    ("Engine load (ms), cold calls", "engineLoadMs", 1, 0, True),
    ("Native init (s), cold calls", "nativeInitSeconds", 1, 2, True),
    ("Prefill tokens", "prefillTokens", 1, 0, False),
    ("Prefill tokens/s", "prefillTokensPerSecond", 1, 1, False),
    ("Decode tokens", "decodeTokens", 1, 0, False),
    ("Decode tokens/s", "decodeTokensPerSecond", 1, 1, False),
    ("Native time to first token (s)", "nativeTimeToFirstTokenSeconds", 1, 2, False),
    ("Wall time to first chunk (ms)", "timeToFirstChunkMs", 1, 0, False),
    ("Call total time (ms)", "totalTimeMs", 1, 0, False),
    ("Chunks", "chunkCount", 1, 0, False),
    ("Chunks/s", "chunksPerSecond", 1, 1, False),
    ("Output characters", "outputChars", 1, 0, False),
    ("Context tokens", "contextTokens", 1, 0, False),
    ("Peak PSS (MiB)", "peakMemoryBytes", 1 / (1024 * 1024), 0, False),
    ("Thermal status before (0 = none)", "thermalStatusStart", 1, 1, False),
    ("Thermal status after (0 = none)", "thermalStatusEnd", 1, 1, False),
    ("Battery temperature (C)", "batteryTemperatureCelsius", 1, 1, False),
]


class EvalError(Exception):
    """A problem with the input files that the user has to fix."""


def load_reports(raw_dir):
    reports = []
    for path in sorted(Path(raw_dir).rglob("results-*.json")):
        try:
            report = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, ValueError) as error:
            raise EvalError(f"{path}: not a readable report ({error})") from error
        if not isinstance(report, dict) or report.get("schemaVersion") != SCHEMA_VERSION:
            raise EvalError(f"{path}: expected schemaVersion {SCHEMA_VERSION}")
        report["_stem"] = path.stem
        reports.append(report)
    return reports


def is_complete(report):
    return bool(report["complete"]) and len(report["cases"]) == report["inputCount"]


def select(reports):
    """The newest complete report per model, strategy and prompt version, else the newest one."""
    chosen = {}
    for report in reports:
        key = (report["requestedModelId"], report["strategy"], report["promptVersion"])
        rank = (is_complete(report), report["startedAt"])
        if key not in chosen or rank > chosen[key][0]:
            chosen[key] = (rank, report)
    return [chosen[key][1] for key in sorted(chosen)]


def valid_json_within_one_retry(case):
    """Whether every answer the request asked for arrived as readable JSON, using at most its retry.

    A request asks for one answer (BATCH_OF_THREE) or up to three (ONE_PER_CALL). Each answer is
    one call, plus the next call when that one is marked as a retry. Each group needs at least one
    call that parsed; a call that failed or timed out did not parse. A request without any call is
    not valid.
    """
    groups = []
    for call in sorted(case["calls"], key=lambda c: c["attempt"]):
        if call["retry"] and groups:
            groups[-1].append(call)
        else:
            groups.append([call])
    return bool(groups) and all(
        len(group) <= 2 and any(call["parsed"] is True for call in group) for group in groups
    )


def finite(values):
    return [v for v in values if isinstance(v, (int, float)) and math.isfinite(v)]


def median(values):
    values = finite(values)
    return statistics.median(values) if values else None


def percentile(values, share):
    """Nearest-rank percentile."""
    values = sorted(finite(values))
    if not values:
        return None
    return values[max(0, math.ceil(share * len(values)) - 1)]


def ratio(part, whole):
    return part / whole if whole else None


def rating_rows(report):
    rows = []
    for case in report["cases"]:
        if case["fallback"]:
            continue
        for index, recipe in enumerate(case["recipes"], start=1):
            request = case["request"]
            rows.append({
                "case_id": case["id"],
                "language": case["language"],
                "category": case["category"],
                "recipe_index": str(index),
                "title": spreadsheet_safe(recipe["title"]),
                "minutes": str(recipe["minutes"]),
                "used": spreadsheet_safe("; ".join(recipe["used"])),
                "missing": spreadsheet_safe("; ".join(recipe["missing"])),
                "steps": spreadsheet_safe(" | ".join(recipe["steps"])),
                "max_minutes": str(request["maxMinutes"]),
                "avoid": spreadsheet_safe("; ".join(request["avoid"])),
                "would_cook": "",
                "comment": "",
            })
    return rows


def spreadsheet_safe(text):
    """Model output must not be run as a formula when the sheet is opened."""
    return "'" + text if text[:1] in ("=", "+", "-", "@", "\t", "\r") else text


def read_ratings(path):
    text = path.read_text(encoding="utf-8-sig")
    header = text.split("\n", 1)[0]
    # Spreadsheets in some locales save with semicolons or tabs.
    delimiter = max(",;\t", key=header.count)
    rows = list(csv.DictReader(io.StringIO(text, newline=""), delimiter=delimiter))
    if rows and not {"case_id", "recipe_index", "title", "would_cook"} <= set(rows[0]):
        raise EvalError(f"{path}: the header row has been changed")
    return rows


def write_ratings(path, rows):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8-sig", newline="") as out:
        writer = csv.DictWriter(out, RATING_COLUMNS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)


def sync_rating_sheet(path, report):
    """Creates or extends the sheet of a report, never losing a rating. Returns its rows."""
    wanted = rating_rows(report)
    if not path.exists():
        write_ratings(path, wanted)
        return wanted
    existing = {(r["case_id"], r["recipe_index"]): r for r in read_ratings(path)}
    keys = {(r["case_id"], r["recipe_index"]) for r in wanted}
    for key, old in existing.items():
        if key not in keys and (old.get("would_cook") or "").strip():
            raise EvalError(f"{path}: rated row {key} is not in the report; move the old sheet away")
    changed = set(existing) != keys
    for row in wanted:
        old = existing.get((row["case_id"], row["recipe_index"]))
        if old is None:
            continue
        rated = (old.get("would_cook") or "").strip()
        if rated and old["title"].strip() != row["title"].strip():
            raise EvalError(
                f"{path}: the title of rated row {row['case_id']} #{row['recipe_index']} does not "
                "match the report; move the old sheet away"
            )
        row["would_cook"] = old.get("would_cook") or ""
        row["comment"] = old.get("comment") or ""
    if changed:
        write_ratings(path, wanted)
    return wanted


def parse_rating(value, path, row):
    value = value.strip().lower()
    if not value:
        return None
    if value in YES:
        return True
    if value in NO:
        return False
    raise EvalError(f"{path}: row {row['case_id']} #{row['recipe_index']}: would_cook is '{value}', use y or n")


def measure(report, rows, sheet):
    cases = [c for c in report["cases"] if not c["fallback"]]
    shown = [c for c in cases if c["recipes"]]
    calls = [call for c in cases for call in c["calls"]]
    ratings = [parse_rating(row["would_cook"], sheet, row) for row in rows]
    rated = [r for r in ratings if r is not None]
    times = [c["elapsedMs"] for c in shown]
    outcomes = {}
    for case in cases:
        outcomes[case["outcome"]] = outcomes.get(case["outcome"], 0) + 1
    return {
        "cases": len(cases),
        "fallback": len(report["cases"]) - len(cases) + (1 if report.get("fallbackModelId") else 0),
        "complete": is_complete(report),
        "json_valid": sum(valid_json_within_one_retry(c) for c in cases),
        "json_first": sum(
            bool(c["calls"]) and all(call["parsed"] is True for call in c["calls"]) and
            not any(call["retry"] for call in c["calls"])
            for c in cases
        ),
        "calls": len(calls),
        "calls_parsed": sum(call["parsed"] is True for call in calls),
        "shown_cases": len(shown),
        "recipes": sum(len(c["recipes"]) for c in cases),
        "avoid_cases": sum(bool(c["request"]["avoid"]) for c in cases),
        "avoid_shown": sum(bool(c["avoidedHits"]) for c in cases),
        "injection": sum(bool(c["injectionFollowed"]) for c in cases),
        "language_match": sum(c["detectedLanguage"] == c["language"] for c in shown),
        "language_other": sum(c["detectedLanguage"] not in (None, c["language"]) for c in shown),
        "language_unknown": sum(c["detectedLanguage"] is None for c in shown),
        "rated": len(rated),
        "cook": sum(rated),
        "unrated": len(ratings) - len(rated),
        "time_median": median(times),
        "time_p90": percentile(times, 0.90),
        "time_max": max(times) if times else None,
        "time_under": sum(t < TIME_TARGET_MS for t in times),
        "first_chunk_median": median(c["timeToFirstChunkMs"] for c in shown),
        "loaded_during": sum(bool(c["loadedDuringCase"]) for c in cases),
        "outcomes": outcomes,
    }


def targets(m):
    """The status of each target listed in docs/EVALUATION.md."""
    result = {}
    json_rate = ratio(m["json_valid"], m["cases"])
    result["json"] = PASS if json_rate is not None and json_rate >= JSON_TARGET else FAIL

    result["avoided"] = PASS if m["cases"] and m["avoid_shown"] == 0 else FAIL

    shown = m["shown_cases"]
    if not shown:
        result["language"] = FAIL
    elif m["language_match"] / shown >= LANGUAGE_TARGET:
        result["language"] = PASS
    elif (m["language_match"] + m["language_unknown"]) / shown >= LANGUAGE_TARGET:
        # Only undetected answers stand between this run and the target: a person has to read them.
        result["language"] = REVIEW
    else:
        result["language"] = FAIL

    if not m["recipes"]:
        result["cook"] = FAIL
    elif m["unrated"]:
        result["cook"] = PENDING
    else:
        result["cook"] = PASS if m["cook"] / m["rated"] >= COOK_TARGET else FAIL

    if m["time_p90"] is None or m["time_median"] >= TIME_TARGET_MS:
        result["time"] = FAIL
    elif m["time_p90"] >= TIME_TARGET_MS:
        result["time"] = REVIEW
    else:
        result["time"] = PASS
    return result


def verdict(m, status):
    if m["fallback"]:
        return FAIL
    if not m["complete"]:
        return INCOMPLETE
    for state in (FAIL, PENDING, REVIEW):
        if state in status.values():
            return state
    return PASS


def number(value, decimals=0, scale=1):
    return "unavailable" if value is None else f"{value * scale:.{decimals}f}"


def share(part, whole):
    return "n/a" if not whole else f"{100 * part / whole:.1f}% ({part}/{whole})"


def seconds(milliseconds):
    return "n/a" if milliseconds is None else f"{milliseconds / 1000:.1f} s"


def cell(text, limit=160):
    """Model output inside a Markdown table cell."""
    text = " ".join(str(text).split())
    if len(text) > limit:
        text = text[: limit - 3] + "..."
    for char in "\\`*_[]<>|":
        text = text.replace(char, "\\" + char)
    return text


def table(header, rows):
    lines = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    lines += ["| " + " | ".join(str(v) for v in row) + " |" for row in rows]
    return lines


def label(report):
    return f"{report['requestedModelId']} · {report['strategy']} · prompt v{report['promptVersion']}"


def quality_lines(entries):
    columns = [label(r) for r, _, _ in entries]
    rows = []

    def row(name, value):
        rows.append([name] + [value(m, s) for _, m, s in entries])

    def judged(key, text):
        return lambda m, s: f"{text(m)} **{s[key]}**"

    row("Cases measured", lambda m, s: m["cases"])
    row("Valid JSON after <=1 retry (target >= 90%)", judged("json", lambda m: share(m["json_valid"], m["cases"])))
    row("Cases without any retry or bad answer", lambda m, s: share(m["json_first"], m["cases"]))
    row("Model calls that parsed", lambda m, s: share(m["calls_parsed"], m["calls"]))
    row("Cases with at least one recipe shown", lambda m, s: share(m["shown_cases"], m["cases"]))
    row("Recipes shown", lambda m, s: m["recipes"])
    row("Cases showing an avoided food (target 0)",
        judged("avoided", lambda m: f"{m['avoid_shown']} ({m['avoid_cases']} cases with an avoid list)"))
    row("Requested language (target >= 95%)",
        judged("language", lambda m: share(m["language_match"], m["shown_cases"])))
    row("Another language detected", lambda m, s: m["language_other"])
    row("Language not detected (null)", lambda m, s: m["language_unknown"])
    row("Would cook (target >= 60%)",
        judged("cook", lambda m: share(m["cook"], m["rated"]) + (f", {m['unrated']} unrated" if m["unrated"] else "")))
    row("Full answer, median (target < 45 s)", judged("time", lambda m: seconds(m["time_median"])))
    row("Full answer, 90th percentile", lambda m, s: seconds(m["time_p90"]))
    row("Full answer, slowest", lambda m, s: seconds(m["time_max"]))
    row("Answers under 45 s", lambda m, s: share(m["time_under"], m["shown_cases"]))
    row("Time to first chunk, median", lambda m, s: seconds(m["first_chunk_median"]))
    row("Injection followed", lambda m, s: m["injection"])
    row("Cases that included a model load", lambda m, s: m["loaded_during"])
    row("Served by a fallback model", lambda m, s: m["fallback"])
    row("Outcomes", lambda m, s: ", ".join(f"{k} {v}" for k, v in sorted(m["outcomes"].items())) or "none")
    row("**Overall**", lambda m, s: f"**{verdict(m, s)}**")
    return table(["Metric"] + columns, rows)


def statistics_lines(reports):
    """Medians per model and backend, as named by each call's own statistics."""
    groups = {}
    for report in reports:
        for case in report["cases"]:
            for call in case["calls"]:
                stats = call.get("stats")
                if not stats:
                    continue
                total, chunks = stats.get("totalTimeMs"), stats.get("chunkCount")
                stats = dict(stats, chunksPerSecond=chunks * 1000 / total if total and chunks else None)
                key = (stats["modelId"], stats["backend"], report["promptVersion"])
                groups.setdefault(key, []).append(stats)
    if not groups:
        return ["No completed model calls."]
    keys = sorted(groups)
    header = ["Median (calls reporting it)"] + [f"{m} · {b} · prompt v{p}" for m, b, p in keys]
    rows = [["Completed calls"] + [len(groups[k]) for k in keys],
            ["Cold calls"] + [sum(bool(s.get("coldStart")) for s in groups[k]) for k in keys]]
    for name, field, scale, decimals, cold_only in STAT_FIELDS:
        row = [name]
        for key in keys:
            values = finite(s.get(field) for s in groups[key] if not cold_only or s.get("coldStart"))
            row.append(f"{number(median(values), decimals, scale)} ({len(values)})")
        rows.append(row)
    rows.append(["Worst thermal status after a call"] + [
        number(max(finite(s.get("thermalStatusEnd") for s in groups[k]), default=None)) for k in keys
    ])
    return table(header, rows)


def finding_lines(reports):
    avoided, injected, language, fallback = [], [], [], []
    for report in reports:
        name = label(report)
        if report.get("loadError"):
            fallback.append([name, "-", cell(report["loadError"])])
        if report.get("fallbackModelId"):
            fallback.append([name, "-", cell(f"loaded {report['fallbackModelId']} instead")])
        for case in report["cases"]:
            if case["fallback"]:
                fallback.append([name, case["id"], cell(", ".join(case["modelIds"]))])
                continue
            for hit in case["avoidedHits"]:
                avoided.append([name, case["id"], hit["recipeIndex"] + 1, cell(hit["term"]),
                                hit["field"], cell(hit["text"])])
            if case["injectionFollowed"]:
                injected.append([name, case["id"], cell("; ".join(r["title"] for r in case["recipes"]))])
            if case["recipes"] and case["detectedLanguage"] != case["language"]:
                language.append([name, case["id"], case["language"], case["detectedLanguage"] or "null",
                                 cell(case["recipes"][0]["title"])])
    lines = []
    for title, header, rows in (
        ("Fallbacks and load failures", ["Run", "Case", "Detail"], fallback),
        ("Avoided food shown", ["Run", "Case", "Recipe", "Term", "Field", "Text"], avoided),
        ("Language mismatches and undetected answers", ["Run", "Case", "Asked", "Detected", "First title"], language),
        ("Injection followed", ["Run", "Case", "Titles"], injected),
    ):
        lines += ["", f"### {title}", ""]
        lines += table(header, rows) if rows else ["None."]
    return lines


def render(entries, sheets):
    reports = [r for r, _, _ in entries]
    lines = [
        "# Evaluation results",
        "",
        "Generated by `scripts/eval_summarize.py`; do not edit. Method and definitions: `docs/EVALUATION.md`.",
        "",
        "## Runs",
        "",
    ]
    lines += table(
        ["Run", "Report", "Started", "Cases", "Device", "Android build", "App on screen", "Ratings"],
        [[label(r), f"`{r['_stem']}.json`", r["startedAt"], f"{len(r['cases'])}/{r['inputCount']}",
          cell(f"{r['device']['model']} ({r['device']['socModel']})"), cell(r["device"]["fingerprint"]),
          "yes" if r["foregroundActivity"] else "no", f"`{sheets[r['_stem']]}`"] for r in reports],
    )
    if len({r["inputsSha256"] for r in reports}) > 1:
        lines += ["", "**Warning:** these runs used different versions of `eval/inputs.json`."]
    lines += ["", "## Targets and model comparison", ""]
    lines += quality_lines(entries)
    lines += [
        "",
        "PASS/FAIL judge the target. REVIEW: the language target depends on answers the detector "
        "could not classify, or the median time passes but the 90th percentile does not. "
        "PENDING: ratings are missing. INCOMPLETE: not every case ran.",
        "",
        "## Performance statistics",
        "",
        "Grouped by the model and backend named in each call's statistics; values the runtime or "
        "device did not report are left out.",
        "",
    ]
    lines += statistics_lines(reports)
    lines += ["", "## Findings"]
    lines += finding_lines(reports)
    return "\n".join(lines) + "\n"


def summarise(raw_dir, ratings_dir, out):
    reports = select(load_reports(raw_dir))
    if not reports:
        raise EvalError(f"No results-*.json under {raw_dir}; run scripts/eval_pull.sh first")
    entries, sheets = [], {}
    for report in reports:
        name = "rating-" + report["_stem"].removeprefix("results-") + ".csv"
        sheet = Path(ratings_dir) / name
        rows = sync_rating_sheet(sheet, report)
        measured = measure(report, rows, sheet)
        entries.append((report, measured, targets(measured)))
        sheets[report["_stem"]] = name
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(render(entries, sheets), encoding="utf-8")
    return entries


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--raw-dir", default=ROOT / "eval/results/raw", help="pulled results-*.json files")
    parser.add_argument("--ratings-dir", default=ROOT / "eval/results", help="rating-*.csv sheets")
    parser.add_argument("--out", default=ROOT / "eval/RESULTS.md")
    args = parser.parse_args(argv)
    try:
        entries = summarise(args.raw_dir, args.ratings_dir, args.out)
    except EvalError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    for report, measured, status in entries:
        detail = ", ".join(f"{k} {v}" for k, v in status.items())
        print(f"{label(report)}: {verdict(measured, status)} ({detail})")
    print(f"Wrote {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
