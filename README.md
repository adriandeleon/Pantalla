# Pantalla

*Pantalla* (Spanish for "screen") is a small JavaFX + [AtlantaFX](https://github.com/mkpaz/atlantafx)
desktop app that controls a monitor's settings over **DDC/CI**, the protocol monitors speak over the
video cable:

![Pantalla's Gaming page](docs/screenshot-gaming.png)

### Works with any DDC/CI monitor

These use the standard VESA MCCS feature codes. Monitors implement different subsets, and anything a
monitor doesn't answer is greyed out.

- **Picture:** brightness, contrast, sharpness
- **Color:** color preset, color temperature (read-only on some monitors), RGB gain, RGB black level
- **Input** source and **audio** volume
- **System:** refresh rate, scaling, firmware and controller info; factory resets; standby
- **Auto-refresh:** changes made with the monitor's own buttons show up within ~3 s, using the
  monitor's "new control value" flag (`0x02`)

### Gigabyte / AORUS only

These use Gigabyte's own two-byte codes (`0xE0` plus a sub-code; see
[Notes on the AORUS FI32U](#notes-on-the-aorus-fi32u)) and are marked **Gigabyte / AORUS only** in the
app. They were decoded on an AORUS FI32U; other Gigabyte models from the same family (M27Q, M32U,
...) use the same scheme, but their code lists may differ. Not available on Windows (see below).

- **Picture mode:** Standard, Arcade, FPS, RTS/RPG, Movie, Reader, sRGB, Custom 1–3
- **Gaming:** Black Equalizer, overdrive, Aim Stabilizer, Super Resolution, Low Blue Light, crosshair
- **Color:** color temperature with user R/G/B levels, gamma, color vibrance, 6 axis color

![Pantalla's Color page](docs/screenshot-color.png)

### App features (any monitor)

- **Sliders you can type into:** click the number beside any slider, type a value and press Enter

- **Profiles:** save the current settings under a name ("Night", "Gaming") and apply them in one click
- **History:** your settings are snapshotted when the app opens, before a profile is applied, before
  a factory reset and before a restore, so you can experiment freely and go back. "Back to when the
  app opened" undoes everything from this session; any snapshot can be restored or saved by hand.
- **Tray icon:** brightness presets, picture mode, profiles and "Back to when Pantalla opened" from
  the system tray / menu bar; closing the window keeps Pantalla running there (both optional, under
  System). Linux uses the StatusNotifierItem D-Bus protocol (KDE, and GNOME with the
  [AppIndicator extension](https://extensions.gnome.org/extension/615/appindicator-support/)); Windows
  and macOS use the standard Java tray.
- **Start at login** (installed app): an XDG autostart entry on Linux, a LaunchAgent on macOS, the
  `HKCU\…\Run` value on Windows, optionally starting behind the tray icon (`--minimized`). Turning it
  off in your desktop's own startup settings is respected.

Profiles (`profiles.properties`) and history (`history.tsv`, newest 100 snapshots) are stored in
`~/.config/pantalla/` (Linux), `~/Library/Application Support/pantalla/` (macOS) or
`%APPDATA%\pantalla\` (Windows).

It talks to the monitor directly on every OS, with no ddcutil or other helper installed, through
Java's FFM API (`java.lang.foreign`):

| OS | How | Status |
|---|---|---|
| Linux | DDC/CI packets over `/dev/i2c-N` (`i2c-dev`), monitors found by reading EDID on each GPU I2C bus | Tested (AORUS FI32U, NVIDIA driver) |
| Windows | Monitor Configuration API (`dxva2.dll`) | Written, not yet run |
| macOS (Apple Silicon) | IOKit `IOAVService` I2C, as used by MonitorControl / m1ddc | Written, not yet run |

Intel Macs aren't supported. On M1 and base M2 Macs, the built-in HDMI port doesn't pass DDC/CI
through; USB-C / Thunderbolt / DisplayPort connections do.

## Download

[Releases](https://github.com/adriandeleon/Pantalla/releases) have installers that bundle their own
Java runtime: `.deb` and `.rpm` for Linux, `.msi` for Windows, `.dmg` for macOS (Apple Silicon), and
a portable `.zip` for each.

## Requirements

- JDK 25 or newer
- Maven 3.9+
- Linux only: the `i2c-dev` module loaded (`sudo modprobe i2c-dev`) and read/write access to
  `/dev/i2c-*`. Installing `ddcutil` sets that up, or add yourself to the `i2c` group:
  `sudo usermod -aG i2c $USER`, then log in again.

## Run

```bash
mvn javafx:run
```

or, after `mvn package`:

```bash
java --enable-native-access=javafx.graphics,pantalla -p target/classes:target/lib -m pantalla/pantalla.App
```

(On Windows, use `;` instead of `:` in the module path.)

A command-line check that skips the UI, listing monitors and reading every feature:

```bash
java --enable-native-access=pantalla -p target/classes:target/lib -m pantalla/pantalla.Probe
java --enable-native-access=pantalla -p target/classes:target/lib -m pantalla/pantalla.Probe set 10 50   # brightness 50
```

`scripts/mon` is a small Bash shortcut for the same monitor through `ddcutil`
(`mon`, `mon b 40`, `mon b +10`, `mon preset 6500`, `mon in hdmi1`); copy it to `~/.local/bin`.

On Linux, `scripts/install-desktop-entry.sh` adds Pantalla to your app menu and gives its windows
the Pantalla icon in the dock when you run it from source or the portable zip (the `.deb` and `.rpm`
do this themselves).

Build on each OS you run it on: Maven pulls the JavaFX native jars for the OS doing the build.

## Tests

```bash
mvn test
```

They cover DDC/CI framing and parsing (with replies captured from an AORUS FI32U), EDID, the
feature codes, profiles, history, settings, the tray menu model and the start-at-login entries;
CI runs them on Linux, Windows and macOS.

## Packaging and releases

`scripts/package.sh` builds the installers for the OS it runs on with `jpackage`, into `dist/`:
`.deb` + `.rpm` on Linux (`.rpm` needs `rpmbuild`), `.dmg` on macOS, `.msi` on Windows (needs the
[WiX Toolset](https://wixtoolset.org); run it from Git Bash), and a portable `.zip` everywhere.

GitHub Actions:

- **CI** (`.github/workflows/ci.yml`) builds on Linux, Windows and macOS for every push and pull request.
- **Release** (`.github/workflows/release.yml`) runs `scripts/package.sh` on all three, then
  [JReleaser](https://jreleaser.org) (`jreleaser.yml`) publishes a GitHub release with every file,
  checksums and a changelog. To release, set the version in `pom.xml`, commit, and push a matching
  tag: `git tag v0.2.0 && git push origin v0.2.0`. Running the workflow by hand does a dry run.

## Layout

```
pantalla/App.java              UI (AtlantaFX Primer light/dark)
pantalla/DdcWorker.java        single background thread for DDC traffic; coalesces slider writes
pantalla/Probe.java            headless check
pantalla/ddc/DdcPacket.java    DDC/CI framing and checksums (Linux + macOS)
pantalla/ddc/Vcp.java          MCCS feature codes and option values
pantalla/ddc/linux/            /dev/i2c via libc open/ioctl/read/write
pantalla/ddc/windows/          dxva2.dll
pantalla/ddc/mac/              IOKit IOAVService
```

## Notes on the AORUS FI32U

- It reports RGB gains of ~120 with a maximum of 100, so the real range is probably 0–255. The
  slider widens to 255 when the current value is above the reported maximum.
- It ignores writes to color temperature (`0x0C`) and scaling (`0x86`), so the app shows those
  read-only. Color temperature changes through the presets.
- Its own writes and button presses both raise the `0x02` "changed" flag; the app treats a raised
  flag as its own if it wrote anything since the previous check.
- Gaming features live behind VCP `0xE0` plus a **sub-code byte**: ordinary Get/Set VCP frames
  with one extra code byte (`51 84 01 E0 02 chk` to read Black Equalizer). ddcutil only sends
  one-byte codes, so it can't reach them. The app writes these codes as 16-bit numbers
  (`0xE002`). Gigabyte's OSD Sidekick sends the same frames over the monitor's USB HID device
  (`0bda:1100`); here they go over the video cable like any other DDC/CI request. Decoded by
  changing each setting in the monitor's menu and diffing all 256 sub-codes:

  | Code | Setting | Values |
  |---|---|---|
  | `E0 02` | Black Equalizer | 0–20 (default 10) |
  | `E0 09` | Overdrive | 0 Off, 1 Smart OD, 2 Picture Quality, 3 Balance, 4 Speed |
  | `E0 0A` | Aim Stabilizer | 0 off, 1 on |
  | `E0 0B` | Low Blue Light | 0–10 |
  | `E0 0D` | Super Resolution | 0 off, 1–4 |
  | `E0 2C` | Picture mode | 0 Standard, 1 Arcade, 2 FPS, 3 RTS/RPG, 4 Movie, 5 Reader, 6 sRGB, 7–9 Custom 1–3 |
  | `E0 03` | Color Temp. | 1 Normal, 2 Warm (confirmed); 0 Cool, 3 User Define (from gbmonctl) |
  | `E0 04`–`06` | User Define R/G/B levels | 0–100 |
  | `E0 07` | Gamma | 0 Off, 1 = 1.8 (confirmed); 2–5 presumably 2.0–2.6 |
  | `E0 08` | Color Vibrance | 0–20 (default 10) |
  | `E0 37` | Game Assist crosshair | 0 off, 1–4 styles |
  | `E0 73`–`7E` | 6 axis Color | saturation, hue for R, G, B, C, M, Y; 0–100 as in the menu; saturation is written in menu units but **read back doubled** (menu 50 reads 100) |

  Each picture mode keeps its own brightness, color and gaming values, so the app re-reads
  everything after switching modes. A sub-code the monitor doesn't know is answered with a copy
  of its previous reply, which is how unsupported codes are detected. Vendor codes are only
  written to a monitor that answered them. Windows can't send them: dxva2 only takes one-byte
  codes.
- Its capability string lists VGA/DVI inputs it doesn't have. HDMI 2 (`0x12`) and USB-C (`0x1B`)
  are standard / common values that haven't been confirmed on this monitor yet.

## Credits

Pantalla stands on documentation and reverse-engineering work by others: the VESA DDC/CI and MCCS
standards; kelvie's [Gigabyte OSD Sidekick notes](https://gist.github.com/kelvie/fa562c4643c4abc8d91bb192b325995b)
and [gbmonctl](https://github.com/kelvie/gbmonctl), which first documented the two-byte `0xE0xx`
codes; [wadimw](https://gist.github.com/wadimw/4ac972d07ed1f3b6f22a101375ecac41) and
[P403n1x87/m27q](https://github.com/P403n1x87/m27q); Gigabyte's AORUS FI32U manual;
[ddcutil](https://www.ddcutil.com); and [MonitorControl](https://github.com/MonitorControl/MonitorControl)
and [m1ddc](https://github.com/waydabber/m1ddc) for DDC/CI on Apple Silicon. Details are in
[NOTICE](NOTICE), and on the app's About page.

## License

[MIT](LICENSE) © 2026 [Adrián De León](https://www.adeleon.dev)

Pantalla is not affiliated with any monitor maker. Gigabyte and AORUS are trademarks of their owners.
