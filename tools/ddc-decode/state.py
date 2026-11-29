#!/usr/bin/env python3
"""Reads every Gigabyte E0xx code plus the standard display scaling (0x86) and saves them (read-only).

    state.py BUS OUT.json [PREVIOUS.json]

With PREVIOUS, prints what changed: change one setting in the monitor's menu between two runs.
Close the monitor's menu and any other DDC/CI program (Pantalla, ddcutil) while it runs.
"""
import json
import sys

import ddc

if len(sys.argv) < 3:
    sys.exit(__doc__)
fd = ddc.open_bus(sys.argv[1])
codes = [0xE000 + sub for sub in range(0x7F)] + [0x86]
state = {}
for code in codes:
    value = ddc.get(fd, code)
    if value is not None:
        state[f"{code:04x}"] = {"max": value[0], "current": value[1]}
with open(sys.argv[2], "w") as f:
    json.dump(state, f, indent=1)
print(f"{len(state)} codes answered")
if len(sys.argv) > 3:
    with open(sys.argv[3]) as f:
        before = json.load(f)
    for key in sorted(set(before) & set(state)):
        if before[key]["current"] != state[key]["current"]:
            print(f"  {key}: {before[key]['current']} -> {state[key]['current']}  (max {state[key]['max']})")
