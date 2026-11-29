## Downloads

| System | Installer | Portable |
|---|---|---|
| Linux (x86-64) | `.deb` (Debian, Ubuntu) · `.rpm` (Fedora, openSUSE) | `linux-x86_64.zip` |
| Windows (x86-64) | `.msi` | `windows-x86_64.zip` |
| macOS (Apple Silicon) | `.dmg` | `macos-aarch64.zip` |

Every download bundles its own Java runtime. On Linux, Pantalla needs read/write access to
`/dev/i2c-*`: `sudo usermod -aG i2c $USER`, then log in again. The macOS build isn't signed yet:
right-click the app and choose **Open** the first time.

## Changes

{{changelogChanges}}
{{changelogContributors}}
