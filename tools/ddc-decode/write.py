#!/usr/bin/env python3
"""Writes one feature and reads it back.   write.py BUS CODE... VALUE   e.g.  write.py 4 e0 02 10

Only write values the monitor itself reported for that code (its current value, or one you saw
it take when you changed the setting in its menu). Undocumented codes may do anything.
"""
import sys

import ddc

if len(sys.argv) < 4:
    sys.exit(__doc__)
bus = sys.argv[1]
parts = [int(p, 16) for p in sys.argv[2:-1]]
code = parts[0] << 8 | parts[1] if len(parts) == 2 else parts[0]
value = int(sys.argv[-1])
fd = ddc.open_bus(bus)
ddc.set_value(fd, code, value)
print("read back:", ddc.get(fd, code))
