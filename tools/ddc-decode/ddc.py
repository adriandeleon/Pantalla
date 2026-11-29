"""Minimal DDC/CI over Linux i2c-dev, with Gigabyte's two-byte (0xE0 + sub-code) feature codes.

A code above 0xFF, such as 0xE002, is a two-byte manufacturer code; anything else is a standard
one-byte MCCS code. See docs/fi32u-ddc-codes.md.
"""
import collections
import fcntl
import os
import time

I2C_SLAVE = 0x0703
DDC_ADDRESS = 0x37


def xor(seed, data):
    for b in data:
        seed ^= b
    return seed


def code_bytes(code):
    return [code >> 8, code & 0xFF] if code > 0xFF else [code]


def open_bus(bus):
    fd = os.open(f"/dev/i2c-{bus}", os.O_RDWR)
    fcntl.ioctl(fd, I2C_SLAVE, DDC_ADDRESS)
    return fd


def frame(body):
    packet = [0x51, 0x80 | len(body)] + body
    return bytes(packet + [xor(0x6E, packet)])


def get_raw(fd, code):
    """Sends Get VCP and returns the raw reply bytes."""
    os.write(fd, frame([0x01] + code_bytes(code)))
    time.sleep(0.06)
    return os.read(fd, 12)


def parse(code, reply):
    """(max, current) from a valid reply for this code, else None (wrong code = not supported)."""
    if len(reply) < 11 or reply[1] != 0x88 or reply[2] != 0x02 or xor(0x50, reply[:10]) != reply[10]:
        return None
    if reply[3] != 0:
        return None
    if code > 0xFF:
        if list(reply[4:6]) != code_bytes(code):
            return None  # the monitor repeats its previous reply for codes it doesn't know
    elif reply[4] != code:
        return None
    return (reply[6] << 8 | reply[7], reply[8] << 8 | reply[9])


def get(fd, code, tries=3):
    """(max, current), agreed on by at least two of three reads, or None."""
    seen = collections.Counter()
    for _ in range(tries):
        value = parse(code, get_raw(fd, code))
        if value is not None:
            seen[value] += 1
        time.sleep(0.04)
    if not seen:
        return None
    value, count = seen.most_common(1)[0]
    return value if count >= min(2, tries) else None


def set_value(fd, code, value):
    os.write(fd, frame([0x03] + code_bytes(code) + [value >> 8 & 0xFF, value & 0xFF]))
    time.sleep(0.2)
