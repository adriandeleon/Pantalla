#!/usr/bin/env python3
"""Reads one feature (read-only).   read.py BUS CODE...   e.g.  read.py 4 10   |   read.py 4 e0 02"""
import sys

import ddc

if len(sys.argv) < 3:
    sys.exit(__doc__)
bus = sys.argv[1]
parts = [int(p, 16) for p in sys.argv[2:]]
code = parts[0] << 8 | parts[1] if len(parts) == 2 else parts[0]
fd = ddc.open_bus(bus)
raw = ddc.get_raw(fd, code)
value = ddc.parse(code, raw)
print(f"reply {raw.hex(' ')}")
print(f"max={value[0]} current={value[1]}" if value else "no valid reply for this code (unsupported, or try again)")
