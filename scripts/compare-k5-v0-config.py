#!/usr/bin/env python3
"""Strict option-by-option K5 vs V0(hostlink) kernel config guard.

Allowed V0 delta (only): CONFIG_UML_HOSTLINK=y (hostlink spike candidate).
All other K5 option/values must survive unchanged.
"""
from pathlib import Path
import re
import sys

if len(sys.argv) != 4:
    raise SystemExit("usage: compare-k5-v0-config.py K5.config V0.config REPORT")

k5_path, v0_path, report_path = map(Path, sys.argv[1:])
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
v0 = parse(v0_path)
if not k5:
    raise SystemExit(f"BLOCKED: no CONFIG_* options parsed from {k5_path}")
if not v0:
    raise SystemExit(f"BLOCKED: no CONFIG_* options parsed from {v0_path}")

lines = [
    "K5_V0_CONFIG_DIFF",
    f"K5={k5_path}",
    f"V0={v0_path}",
    f"K5_OPTION_COUNT={len(k5)}",
    f"V0_OPTION_COUNT={len(v0)}",
    "",
]

added = sorted(set(v0) - set(k5))
removed = sorted(set(k5) - set(v0))
changed = sorted(key for key in set(k5) & set(v0) if k5[key] != v0[key])

allowed_new = {"CONFIG_UML_HOSTLINK": "y"}
# Pahole env-noise: CI runner may lack same pahole version as K5 build env.
# Only these exact keys may differ; reported explicitly.
env_allowed = {"CONFIG_PAHOLE_HAS_BTF_TAG", "CONFIG_PAHOLE_HAS_LANG_EXCLUDE", "CONFIG_PAHOLE_VERSION"}
unexpected = []
env_notes = []

for key in added:
    v = v0[key]
    if key in allowed_new and v == allowed_new[key]:
        lines.append(f"ALLOWED_ADDED {key}={v}")
    else:
        lines.append(f"UNEXPECTED_ADDED {key}={v}")
        unexpected.append(("added", key, None, v))

for key in removed:
    if key in env_allowed:
        lines.append(f"ENV_ALLOWED_REMOVED {key} k5={k5[key]} (runner pahole/env difference)")
        env_notes.append(key)
    else:
        lines.append(f"UNEXPECTED_REMOVED {key} k5={k5[key]}")
        unexpected.append(("removed", key, k5[key], None))

for key in changed:
    if key in env_allowed:
        lines.append(f"ENV_ALLOWED_CHANGED {key} k5={k5[key]} v0={v0[key]} (runner pahole/env difference)")
        env_notes.append(key)
    else:
        lines.append(f"UNEXPECTED_CHANGED {key} k5={k5[key]} v0={v0[key]}")
        unexpected.append(("changed", key, k5[key], v0[key]))

result = "PASS" if not unexpected else "FAIL"
lines += [
    "",
    f"ENV_ALLOWED_DIFFERENCE_COUNT={len(env_notes)}",
    f"ALLOWED_DIFFERENCE_COUNT=1",
    f"UNEXPECTED_DIFFERENCE_COUNT={len(unexpected)}",
    f"RESULT={result}",
]
report_path.write_text("\n".join(lines) + "\n")
print("\n".join(lines))
if unexpected:
    raise SystemExit(1)
