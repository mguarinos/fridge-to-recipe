#!/usr/bin/env python3
"""Tests for eval_summarize.py on synthetic reports in a temporary directory.

Run with: python3 scripts/eval_summarize_test.py
"""

import contextlib
import csv
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.dont_write_bytecode = True

import eval_summarize as summary  # noqa: E402


def stats(model="gemma3-1b-cpu", backend="CPU", total=10_000, cold=False, **extra):
    base = {
        "modelId": model, "backend": backend, "engineLoadMs": 4000, "coldStart": cold,
        "nativeInitSeconds": 3.5, "prefillTokens": 100, "prefillTokensPerSecond": 200.0,
        "decodeTokens": 300, "decodeTokensPerSecond": 20.0, "nativeTimeToFirstTokenSeconds": 0.5,
        "timeToFirstChunkMs": 600, "totalTimeMs": total, "chunkCount": 100, "outputChars": 900,
        "contextTokens": 400, "peakMemoryBytes": 1024 * 1024 * 900, "thermalStatusStart": 0,
        "thermalStatusEnd": 1, "batteryTemperatureCelsius": 31.5,
    }
    base.update(extra)
    return base


def call(attempt, parsed=True, retry=False, **kwargs):
    return {"attempt": attempt, "retry": retry, "parsed": parsed, "error": None, "systemPrompt": "s",
            "userPrompt": "u", "rawOutput": "{}", "stats": stats(**kwargs) if parsed is not None else None}


def recipe(title="Soup"):
    return {"title": title, "used": ["leek"], "missing": [], "steps": ["Cook, then serve."], "minutes": 20,
            "unexpectedIngredients": []}


def case(number=1, **changes):
    base = {
        "id": f"en-{number:02d}", "language": "en", "category": "short_pantry",
        "request": {"ingredients": ["leek"], "maxMinutes": 30, "servings": 2, "avoid": [], "staples": [],
                    "language": "EN"},
        "outcome": "SUCCESS", "attempts": 1, "parseOk": True, "recipes": [recipe()], "rejectedCount": 0,
        "elapsedMs": 12_000, "timeToFirstChunkMs": 700, "peakMemoryBytes": None, "detectedLanguage": "en",
        "avoidedHits": [], "injectionFollowed": False, "loadedDuringCase": False,
        "modelIds": ["gemma3-1b-cpu"], "fallback": False, "calls": [call(1)],
    }
    base.update(changes)
    return base


def report(cases, strategy="BATCH_OF_THREE", model="gemma3-1b-cpu", started="2026-12-06T10:00:00Z", **changes):
    base = {
        "schemaVersion": 1, "startedAt": started, "finishedAt": started, "complete": True,
        "requestedModelId": model, "expectedBackend": "CPU", "strategy": strategy, "promptVersion": 1,
        "appVersionName": "1.0.0", "modelFileName": "m.litertlm", "modelRevision": "abc",
        "inputsSha256": "0" * 64, "inputCount": len(cases), "foregroundActivity": True, "loadError": None,
        "fallbackModelId": None,
        "device": {"manufacturer": "Synthetic", "model": "Synthetic", "socManufacturer": "S",
                   "socModel": "S1", "androidRelease": "17", "sdk": 37, "fingerprint": "synthetic",
                   "totalRamBytes": 1},
        "cases": cases,
    }
    base.update(changes)
    return base


class SummaryTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.raw = self.root / "raw"
        self.raw.mkdir()
        self.out = self.root / "RESULTS.md"

    def save(self, data, name="results-20261206-100000-gemma3-1b-cpu-BATCH_OF_THREE-p1"):
        (self.raw / f"{name}.json").write_text(json.dumps(data), encoding="utf-8")
        return self.root / ("rating-" + name.removeprefix("results-") + ".csv")

    def run_summary(self):
        return summary.summarise(self.raw, self.root, self.out)

    def rate(self, sheet, values, delimiter=","):
        rows = summary.read_ratings(sheet)
        for row, value in zip(rows, values):
            row["would_cook"] = value
        with sheet.open("w", encoding="utf-8-sig", newline="") as out:
            writer = csv.DictWriter(out, summary.RATING_COLUMNS, delimiter=delimiter)
            writer.writeheader()
            writer.writerows(rows)

    def test_valid_json_batch(self):
        valid = summary.valid_json_within_one_retry
        self.assertTrue(valid({"calls": [call(1)]}))
        self.assertTrue(valid({"calls": [call(1, False), call(2, True, retry=True)]}))
        # Readable but entirely rejected, then an unreadable retry: JSON did arrive.
        self.assertTrue(valid({"calls": [call(1, True), call(2, False, retry=True)]}))
        self.assertFalse(valid({"calls": [call(1, False), call(2, False, retry=True)]}))
        self.assertFalse(valid({"calls": []}))
        self.assertFalse(valid({"calls": [call(1, None)]}))

    def test_valid_json_one_per_call(self):
        valid = summary.valid_json_within_one_retry
        self.assertTrue(valid({"calls": [call(1), call(2), call(3)]}))
        self.assertTrue(valid({"calls": [call(1), call(2, False), call(3, True, retry=True), call(4)]}))
        # The only retry is spent, so a later bad answer stays bad although there are four calls.
        self.assertFalse(valid({"calls": [call(1, False), call(2, True, retry=True), call(3, False), call(4)]}))
        self.assertFalse(valid({"calls": [call(1), call(2), call(3, False)]}))
        self.assertFalse(valid({"calls": [call(1), call(2, None)]}))

    def test_all_targets_pass_after_rating(self):
        sheet = self.save(report([case(1), case(2)]))
        (_, measured, status), = self.run_summary()
        self.assertEqual(summary.PENDING, summary.verdict(measured, status))
        self.rate(sheet, ["y", "oui"], delimiter=";")
        (_, measured, status), = self.run_summary()
        self.assertEqual({summary.PASS}, set(status.values()))
        self.assertEqual(summary.PASS, summary.verdict(measured, status))
        text = self.out.read_text(encoding="utf-8")
        self.assertIn("100.0% (2/2)", text)
        # Rating again must not rewrite the sheet.
        self.assertIn(";", sheet.read_text(encoding="utf-8-sig").splitlines()[0])

    def test_failures_are_reported(self):
        bad = case(
            2, detectedLanguage="fr", elapsedMs=60_000,
            avoidedHits=[{"recipeIndex": 0, "field": "steps", "term": "egg", "text": "Add an egg | now"}],
            injectionFollowed=True,
        )
        empty = case(3, recipes=[], outcome="INVALID_JSON", calls=[call(1, False), call(2, False, retry=True)])
        sheet = self.save(report([case(1), bad, empty]))
        self.run_summary()
        self.rate(sheet, ["n", "n"])
        (_, measured, status), = self.run_summary()
        self.assertEqual(
            {"json": "FAIL", "avoided": "FAIL", "language": "FAIL", "cook": "FAIL", "time": "REVIEW"}, status)
        self.assertEqual(2, measured["json_valid"])
        text = self.out.read_text(encoding="utf-8")
        self.assertIn("Add an egg \\| now", text)
        self.assertIn("INVALID_JSON 1, SUCCESS 2", text)

    def test_undetected_language_is_counted_apart(self):
        self.save(report([case(1), case(2, detectedLanguage=None)]))
        (_, measured, status), = self.run_summary()
        self.assertEqual((1, 0, 1), (measured["language_match"], measured["language_other"],
                                     measured["language_unknown"]))
        self.assertEqual(summary.REVIEW, status["language"])

    def test_fallback_cases_are_excluded_and_fail_the_run(self):
        fallen = case(2, fallback=True, modelIds=["gemma3-1b-cpu"],
                      calls=[call(1, model="gemma3-1b-cpu", total=99_000)])
        mine = case(1, modelIds=["gemma4-e2b-npu-g5"],
                    calls=[call(1, model="gemma4-e2b-npu-g5", backend="NPU")])
        self.save(report([mine, fallen], model="gemma4-e2b-npu-g5"),
                  "results-20261206-100000-gemma4-e2b-npu-g5-BATCH_OF_THREE-p1")
        (_, measured, status), = self.run_summary()
        self.assertEqual((1, 1), (measured["cases"], measured["fallback"]))
        self.assertEqual(summary.FAIL, summary.verdict(measured, status))
        text = self.out.read_text(encoding="utf-8")
        # Statistics follow the model named by each call.
        self.assertIn("gemma4-e2b-npu-g5 · NPU · prompt v1 |", text)
        self.assertIn("gemma3-1b-cpu · CPU · prompt v1 |", text)

    def test_run_that_never_loaded(self):
        self.save(report([], complete=False, inputCount=30, fallbackModelId="gemma4-e2b-cpu"))
        (_, measured, status), = self.run_summary()
        self.assertEqual(summary.FAIL, summary.verdict(measured, status))
        self.assertIn("loaded gemma4-e2b-cpu instead", self.out.read_text(encoding="utf-8"))

    def test_medians_ignore_unavailable_values(self):
        calls = [call(1, cold=True, decodeTokensPerSecond=10.0, peakMemoryBytes=None),
                 call(2, decodeTokensPerSecond=None, peakMemoryBytes=None),
                 call(3, decodeTokensPerSecond=float("nan"), peakMemoryBytes=None, engineLoadMs=9999),
                 call(4, decodeTokensPerSecond=30.0, peakMemoryBytes=None)]
        self.save(report([case(1, calls=calls)]))
        self.run_summary()
        text = self.out.read_text(encoding="utf-8")
        self.assertIn("| Decode tokens/s | 20.0 (2) |", text)
        self.assertIn("| Peak PSS (MiB) | unavailable (0) |", text)
        self.assertIn("| Engine load (ms), cold calls | 4000 (1) |", text)

    def test_newest_complete_run_wins(self):
        self.save(report([case(1)]), "results-a")
        self.save(report([case(1), case(2)], started="2026-12-07T10:00:00Z"), "results-b")
        self.save(report([case(1)], started="2026-12-08T10:00:00Z", complete=False, inputCount=30), "results-c")
        self.save(report([case(1)], strategy="ONE_PER_CALL", complete=False, inputCount=30), "results-d")
        entries = self.run_summary()
        self.assertEqual(["results-b", "results-d"], [r["_stem"] for r, _, _ in entries])
        self.assertEqual(summary.INCOMPLETE, summary.verdict(entries[1][1], entries[1][2]))

    def test_sheet_keeps_ratings_and_neutralises_formulas(self):
        first = case(1, recipes=[recipe("=HYPERLINK(1)")])
        sheet = self.save(report([first], complete=False, inputCount=2), "results-x")
        self.run_summary()
        self.assertEqual("'=HYPERLINK(1)", summary.read_ratings(sheet)[0]["title"])
        self.rate(sheet, ["y"])
        self.save(report([first, case(2)]), "results-x")
        self.run_summary()
        self.assertEqual(["y", ""], [r["would_cook"] for r in summary.read_ratings(sheet)])

    def test_rated_sheet_is_never_overwritten_by_other_recipes(self):
        sheet = self.save(report([case(1)]), "results-x")
        self.run_summary()
        self.rate(sheet, ["y"])
        before = sheet.read_bytes()
        self.save(report([case(1, recipes=[recipe("Another dish")])]), "results-x")
        with self.assertRaisesRegex(summary.EvalError, "does not match"):
            self.run_summary()
        self.assertEqual(before, sheet.read_bytes())

    def test_bad_input_exits_with_an_error(self):
        arguments = ["--raw-dir", str(self.raw), "--ratings-dir", str(self.root), "--out", str(self.out)]
        with contextlib.redirect_stderr(io.StringIO()) as errors:
            self.assertEqual(1, summary.main(arguments))
            sheet = self.save(report([case(1)]))
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(0, summary.main(arguments))
            self.rate(sheet, ["maybe"])
            self.assertEqual(1, summary.main(arguments))
        self.assertIn("use y or n", errors.getvalue())


class InputsTest(unittest.TestCase):
    def test_inputs_file(self):
        root = Path(__file__).resolve().parent.parent
        cases = json.loads((root / "eval/inputs.json").read_text(encoding="utf-8"))["cases"]
        self.assertEqual(30, len({c["id"] for c in cases}))
        for language in ("en", "fr", "es"):
            self.assertEqual(10, sum(c["language"] == language for c in cases))
        self.assertTrue(all(c["forbidden"] for c in cases if c["avoid"]))
        self.assertTrue(all(len(i) <= 40 for c in cases for i in c["ingredients"]))
        packaged = root / "app/src/androidTest/assets/eval/inputs.json"
        self.assertEqual((root / "eval/inputs.json").resolve(), packaged.resolve())


if __name__ == "__main__":
    unittest.main()
