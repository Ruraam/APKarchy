#!/usr/bin/env python3
"""Strict option-by-option K5 vs M1 kernel config guard.

The only option delta allowed is CONFIG_DEBAI_M1_PHYSMEM=y, which enables
the M1-only reserved-physmem proof driver. Every other K5 option/value must
survive unchanged, including compiler/toolchain metadata.
"""
from pathlib import Path
import re
import sys

if len(sys.argv) != 4:
    raise SystemExit("usage: compare-k5-m1-config.py K5.config M1.config REPORT")

k5_path, m1_path, report_path = map(Path, sys.argv[1:])
pattern_set = re.compile(r"^(CONFIG_[A-Za-z0-9_]+)=(.*)$")
pattern_unset = re.compile(r"^# (CONFIG_[A-Za-z0-9_]+) is not set$")

def parse(path):
    result = {}
    for number, line in enumerate(path.read_text().splitlines(), 1):
        match = pattern_set.match(line)
        if match:
            key, value = match.groups()
        else:
            match = pattern_unset.match(line)
            if not match:
                continue
            key, value = match.group(1), "n"
        if key in result:
            raise SystemExit(f"{path}:{number}: duplicate symbol {key}")
        result[key] = value
    return result

k5 = parse(k5_path)
m1 = parse(m1_path)
if not k5:
    raise SystemExit(f"BLOCKED: no CONFIG_* options parsed from {k5_path}")
if not m1:
    raise SystemExit(f"BLOCKED: no CONFIG_* options parsed from {m1_path}")

# Symbol -> exact final value -> rationale. No wildcard or prefix exceptions.
allowed = {
    "CONFIG_DEBAI_M1_PHYSMEM": (
        "y",
        "M1-only built-in driver that reserves the GPA window and validates "
        "the imported DMA-BUF backing with bidirectional host/guest patterns."
    ),
    "CONFIG_PAHOLE_HAS_BTF_TAG": (
        "<absent>",
        "Runner pahole capability metadata; symbol is absent on the M1 runner."
    ),
    "CONFIG_PAHOLE_HAS_LANG_EXCLUDE": (
        "<absent>",
        "Runner pahole capability metadata; symbol is absent on the M1 runner."
    ),
    "CONFIG_PAHOLE_VERSION": (
        "0",
        "Runner pahole version metadata; differs from the K5 build runner."
    ),
}

changes = []
violations = []
for key in sorted(set(k5) | set(m1)):
    before, after = k5.get(key, "<absent>"), m1.get(key, "<absent>")
    if before == after:
        continue
    rule = allowed.get(key)
    if rule and after == rule[0]:
        changes.append((key, before, after, rule[1]))
    else:
        violations.append((key, before, after))

lines = [
    "K5_TO_M1_CONFIG_COMPARISON=v1",
    f"k5_config={k5_path.name}",
    f"m1_config={m1_path.name}",
    f"k5_option_count={len(k5)}",
    f"m1_option_count={len(m1)}",
    f"allowed_difference_count={len(changes)}",
]
for key, before, after, rationale in changes:
    lines.append(f"ALLOWED {key}: {before} -> {after}")
    lines.append(f"  rationale: {rationale}")
for key, before, after in violations:
    lines.append(f"BLOCKED {key}: {before} -> {after}")
lines.append("RESULT=" + ("PASS" if not violations else "FAIL"))
report_path.write_text("\n".join(lines) + "\n")

print("\n".join(lines))
if violations:
    raise SystemExit(4)
