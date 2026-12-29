# Unpaq

The community store for Unbolt design packs — a standalone app, separate from PolyQon's
community tab. Browse the suite catalogue, install packs, apply them to the apps that host them,
and keep your own drafts.

- Package: `com.unbolt.unpaq`
- Version: `0.1.40` (versionCode 141)
- Licence: GPL-3.0-or-later

## What a pack is

A `.ubpack` is a zip defined by `app/src/main/assets/UBPACK.md` (schema `ubpack/1`, frozen 2026-11-29):

```
manifest.json          identity, hosts, declared objects
tokens.json            colour / shape / motion tokens
objects/<object>.json  one file per designable object
assets/…               fonts, images, qmg
preview.png            optional store thumbnail
signature.json         optional ECDSA P-256 signature
```

It carries **decisions, never instructions** — there is no code path in the format. This app
enforces that on the device: executable extensions are refused, paths may not escape the
archive, entry names must be relative and unique, caps are enforced (16 MiB pack, 12 MiB assets,
64 assets, 8 MiB per entry, 120-byte names), every object must exist in `app/src/main/assets/objects.json` and
belong to a host the manifest declares, and a signed pack whose bytes changed is refused outright.
A pack signed by a revoked or expired key is refused as well.

## How a pack reaches an app

The store never writes into another app's storage. It stores the archive under
`filesDir/packs/<id>.ubpack`, then hands it to a host's own importer through a `content://` URI
with a one-shot read grant (`SuiteLink.HOSTS`):

| Host | Component | Host id in a manifest |
|---|---|---|
| PolyQon | `com.polyqon.app.PackImportActivity` | `polyqon-app` |
| Unbolt Hub | `com.unbolt.hub.PackImportActivity` | `unbolt-hub` |
| Unbolt Manager | `com.unbolt.manager.PackImportActivity` | `unbolt-manager` |
| Unbolt Home | `com.unbolt.home.design.PackImportActivity` | `unbolt-home` |

"Apply to all" only targets installed hosts that the pack declares and whose `minHost` floor the
installed version meets; every other host is shown disabled with the reason. A host that is not
installed is not offered.

After an install the app broadcasts `com.unbolt.unpaq.action.PACK_INSTALLED`. It does **not**
broadcast `PACK_APPLIED` or `PACK_REMOVED`: those receipts belong to the host, which is the only
party that knows the pack rendered or was dropped (`SuiteLink.HOSTS`).
Broadcasts are explicit (`setPackage`) and only sent to apps that are installed.

The editor is Unbolt Dev (`com.unbolt.dev`), reached with "Edit in Dev"; it is a receiver, not a
host.

## Catalogue

- Remote: `https://www.getyahrootback.com/packs/catalogue.json` (`ubpack-catalogue/1`)
- Offline fallback: `app/src/main/assets/catalogue.json` (snapshot of the same file, 8 packs)

A download is only kept when its SHA-256 and byte count match the catalogue row **and** the
archive validates. The catalogue is a claim; the bytes are the proof. A bundled copy that no
longer matches the catalogue row is skipped in favour of the remote file, so a stale snapshot
cannot block an install. An envelope catalogue (`ubpack-catalogue/1-envelope`) is verified against
the bundled keys before it is parsed; a plain legacy catalogue is accepted unsigned.

## Community

Posts are local drafts about installed packs (`CommunityStore`). There is no write endpoint on the
site yet, so the composer says so and nothing is uploaded. Publishing arrives with the community
endpoint; that class then gains a sync queue.

## Build

```bash
ANDROID_HOME=/usr/lib/android-sdk ./gradlew :app:assembleDebug
ANDROID_HOME=/usr/lib/android-sdk ./gradlew :app:testDebugUnitTest
ANDROID_HOME=/usr/lib/android-sdk ./gradlew :app:lintDebug
```

Gradle 9.8.2, AGP 9.4.1, Kotlin 2.4.21, JDK 17, compileSdk 37, minSdk 26 — the same
toolchain as Unbolt Manager and Hub.

## Tests

`app/src/test/java/com/unbolt/unpaq/data/PackArchiveTest.kt` holds all of them:

- `PackArchiveTest` — the negative cases the format exists to stop: unsigned pack, wrong schema,
  path traversal, executable payload, unknown token key, missing licence, declared-but-missing
  object, unknown object id, object from an undeclared host, broken signature, unknown catalogue
  schema, numeric version ordering.
- `LivePackTest` — the real signed pack the catalogue serves: valid against the bundled keys, and
  refused when one byte is flipped; revoked and expired keys are refused.
- `SharedFixtureTest` — the shared `ubpack` and `ubpack-fixtures` corpora under
  `app/src/test/resources`, tested by the same rules as the other Unbolt pack tools.

The bundled spec (`app/src/main/assets/UBPACK.md`) matches the shared pack contracts.

## Status

The APK is distributed from getyahrootback.com and is not yet listed on an app store. The
catalogue it reads is live; all eight bundled packs are on the site.
