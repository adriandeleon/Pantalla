## Downloads

| System | Installer | Portable |
|---|---|---|
| Linux (x86-64) | `.deb` (Debian, Ubuntu) · `.rpm` (Fedora, openSUSE) | `linux-x86_64.zip` |
| Windows (x86-64) | `.msi` | `windows-x86_64.zip` |
| macOS (Apple Silicon) | `.dmg` | `macos-aarch64.zip` |

Every download bundles its own Java runtime. On Linux, Pantalla needs read/write access to
`/dev/i2c-*`: `sudo usermod -aG i2c $USER`, then log in again. The macOS build is notarized by
Apple; the Windows installer isn't signed yet, so SmartScreen may ask before running it.

## Verifying a download

Every file is signed with the release key (`pantalla-signing-key.asc`, fingerprint
`8486 A7AF 4FC8 FEE9 3D83  CDB4 EA5F A138 C2C0 9C4A`):

```bash
gpg --import pantalla-signing-key.asc
gpg --verify pantalla-<version>-<os>-<arch>.<ext>.asc pantalla-<version>-<os>-<arch>.<ext>
```

The `.rpm` also carries an embedded signature (`rpm -K`), the `.deb` an origin signature
(`debsig-verify`), and the macOS `.dmg` and app are Developer ID signed and notarized by Apple.

## Changes

{{changelogChanges}}
{{changelogContributors}}
