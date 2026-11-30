# Releasing

A release is a tag. Set the version in `pom.xml`, commit, then:

```bash
git tag v0.2.0 && git push origin v0.2.0
```

[`release.yml`](../.github/workflows/release.yml) then:

1. **package**: builds on Linux, Windows and macOS with `scripts/package.sh`: `.deb`, `.rpm`,
   `.msi`, `.dmg` and a portable `.zip` per platform. On macOS the app and the dmg are Developer ID
   signed (`scripts/sign-mac-app.sh`, hardened runtime, `packaging/macos/Pantalla.entitlements`),
   notarized by Apple and stapled; the zip is rebuilt from the stapled app.
2. **sign**: in a job of its own, so the key never sits on a build machine, `scripts/sign-release.sh`
   gives every file a detached OpenPGP signature (`.asc`), the `.rpm` an embedded one (`rpm -K`) and
   the `.deb` an origin signature (`debsig-verify`). `scripts/check-signatures.sh` then checks all of
   them against the committed public key alone.
3. **release**: [JReleaser](https://jreleaser.org) ([`jreleaser.yml`](../jreleaser.yml)) publishes
   the GitHub release: the files, their `.asc` signatures, `pantalla-signing-key.asc` and checksums.

A tag (or a manual run with **publish** ticked) refuses to publish anything unsigned: missing
secrets fail the run. A manual run without **publish** is a dry run: everything is built, the
macOS leg is ad-hoc signed and not notarized if the Apple secrets are missing, the files are signed
with a throw-away key if the release key is missing, and JReleaser only checks what it would do.

The Windows `.msi` isn't code-signed (it gets the `.asc` like everything else).

## Secrets

The same names, and the same keys, as Torrenta, Termina and Editora. Repository secrets are per
repository, so set them on Pantalla too (Settings → Secrets and variables → Actions, or `gh`):

| Secret | What |
|---|---|
| `LINUX_GPG_KEY` | the release key's ASCII-armoured **secret** key |
| `LINUX_GPG_PASSPHRASE` | its passphrase (leave unset if it has none) |
| `MACOS_CERT_P12` | base64 of a `.p12` with the Developer ID Application certificate, its private key and Apple's Developer ID G2 intermediate, exported with `openssl pkcs12 -export -legacy` |
| `MACOS_CERT_PASSWORD` | the `.p12`'s password |
| `APPLE_API_KEY_P8` | base64 of the App Store Connect API key `AuthKey_<id>.p8` (Developer role) |
| `APPLE_API_KEY_ID` | the key's 10-character ID |
| `APPLE_API_ISSUER` | the issuer UUID (team keys only) |

### The release key (OpenPGP)

The public key is committed as [`packaging/linux/signing-key.asc`](../packaging/linux/signing-key.asc)
(fingerprint `8486 A7AF 4FC8 FEE9 3D83  CDB4 EA5F A138 C2C0 9C4A`, expires 2031-10-31), and the
sign job refuses any other key. From a computer that holds the secret key:

```bash
gpg --armor --export-secret-keys 8486A7AF4FC8FEE93D83CDB4EA5FA138C2C09C4A \
    | gh secret set LINUX_GPG_KEY --repo adriandeleon/Pantalla
gh secret set LINUX_GPG_PASSPHRASE --repo adriandeleon/Pantalla   # prompts; skip if none
```

### Apple

With the same `.p12` and `.p8` files used for Torrenta:

```bash
test -s DeveloperID.p12 && base64 < DeveloperID.p12 | gh secret set MACOS_CERT_P12 --repo adriandeleon/Pantalla
gh secret set MACOS_CERT_PASSWORD --repo adriandeleon/Pantalla            # prompts
test -s AuthKey_XXXXXXXXXX.p8 && base64 < AuthKey_XXXXXXXXXX.p8 | gh secret set APPLE_API_KEY_P8 --repo adriandeleon/Pantalla
gh secret set APPLE_API_KEY_ID --repo adriandeleon/Pantalla               # prompts
gh secret set APPLE_API_ISSUER --repo adriandeleon/Pantalla               # prompts
```

Type the passwords at the prompt rather than piping `echo`, which adds a newline. The `test -s`
keeps a mistyped file name from storing an empty secret (a pipe from a missing file sets one). Torrenta's
`docs/release.md` describes how the certificate and the API key were made.

## Verifying a download

```bash
gpg --import pantalla-signing-key.asc
gpg --verify pantalla-0.2.0-linux-x86_64.deb.asc pantalla-0.2.0-linux-x86_64.deb
rpm -K pantalla-0.2.0-linux-x86_64.rpm            # after: sudo rpm --import pantalla-signing-key.asc
spctl --assess --type open --context context:primary-signature pantalla-0.2.0-macos-aarch64.dmg
```
