"""Fails when a SARIF file holds a finding whose rule has at least the given security-severity (REQ-34.10)."""

import json
import pathlib
import sys


def findings(sarif: dict, limit: float) -> list[str]:
    found = []
    for run in sarif["runs"]:
        tool = run["tool"]
        rules = {}
        for component in [tool["driver"], *tool.get("extensions", [])]:
            for rule in component.get("rules", []):
                rules[rule["id"]] = float(rule.get("properties", {}).get("security-severity", 0))
        for result in run.get("results", []):
            rule_id = result.get("ruleId") or result["rule"]["id"]
            if rule_id not in rules:
                raise SystemExit(f"Finding with an unknown rule: {rule_id}")
            if rules[rule_id] >= limit:
                place = result["locations"][0]["physicalLocation"]
                line = place.get("region", {}).get("startLine", 0)
                found.append(f"{place['artifactLocation']['uri']}:{line}: {rule_id} ({rules[rule_id]})")
    return found


def main(folder: str, limit: str) -> None:
    files = sorted(pathlib.Path(folder).glob("**/*.sarif"))
    if not files:
        raise SystemExit(f"No SARIF file in {folder}")
    found = [line for file in files for line in findings(json.loads(file.read_text("utf-8")), float(limit))]
    for line in found:
        print(f"::error::{line}")
    if found:
        raise SystemExit(1)
    print(f"No finding of severity {limit} or higher")


if __name__ == "__main__":
    main(*sys.argv[1:])
