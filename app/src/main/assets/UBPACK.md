# Unbolt Design Pack — spec v1

Status: **frozen for schema 1** (2026-11-29). A change that cannot be expressed in v1 needs a
`schema: "ubpack/2"`, not a silent widening.

A `.ubpack` is the community's unit of exchange: one zip a person builds in Unbolt Dev, publishes
on Hub, and installs into PolyQon, PolyQon's module, Hub, Manager or Home. It carries **decisions,
never instructions** — colours, geometry, fonts, gradients, asset files. There is no code path in
this format, by design: a pack is data a hostile author can at worst make ugly, not a remote hook
into SystemUI.

## 1. Archive layout

```
manifest.json            required — identity, hosts, declared objects, asset hashes
tokens.json              required — colour/shape/motion tokens
objects/<object>.json    required, 1..n — one file per designable object
assets/…                 optional — fonts, svg, png/webp, qmg
preview.png              optional — store thumbnail (only this filename)
```

Hard rules enforced by the pack validator:

| Rule | Why |
|---|---|
| No `.so/.dex/.apk/.jar/.class/.elf/.bin/.exe/.sh/.py/.js/.lua/.xml/.html/…` anywhere | the format is data; the extension list is a deny-list *and* assets are allow-listed |
| No absolute paths, no `..`, no backslashes, no duplicate entries, no encrypted entries | zip-slip and confusion attacks |
| Exactly one declared hash per asset, matching the bytes | a pack cannot lie about its contents |
| Every object id must exist in `objects.json`, every prop must belong to that object | a renderer never meets an unknown key |
| Object's host must be declared in the manifest | a Home-only icon pack cannot silently claim SystemUI |
| Caps: 16 MiB pack, 12 MiB assets, 64 asset files, 8 MiB per entry, 120-byte entry names | unbounded input is a denial of service |

## 2. `manifest.json`

```json
{
  "schema": "ubpack/1",
  "id": "com.unbolt.pack.orbit-glass",
  "name": "Orbit Glass",
  "version": "1.0.0",
  "author": "Unbolt Inc.",
  "description": "",
  "license": "GPL-3.0-or-later",
  "created": "2026-11-29T00:00:00Z",
  "mode": "dark",
  "hosts": [{ "id": "polyqon-app" }, { "id": "polyqon-module", "minHost": "0.9.78" }],
  "objects": ["polyqon.app.card", "polyqon.sysui.statusbar.clock"],
  "assets": { "files": [
    { "path": "assets/fonts/JetBrainsMono.ttf", "sha256": "<64 hex>", "bytes": 123456 }
  ]},
  "preview": "preview.png",
  "tags": ["orbit"],
  "homepage": "https://…"
}
```

- `id` — lowercase dotted, 3–64 chars. Signed community packs use reverse-DNS; local packs may use
  a plain slug and are badged **Local** in Hub.
- `version` — MAJOR.MINOR.PATCH. A pack id may not change identity across versions; a fork gets a
  new id.
- `mode` — `dark`, `light` or `both`. v1 has no per-mode token blocks: `both` means the same numbers
  are applied in both appearances, so it is honest for shape/motion/typography packs and for colour
  packs whose author has checked contrast in both. A pack that needs different colour values per
  appearance ships as two packs (`mode: dark` and `mode: light`).
- `hosts[].minHost` — the host compares its own version against this before applying; a pack never
  forces an update.
- `objects` — must equal the set of files under `objects/`, both directions checked.

## 3. `tokens.json`

Semantic names, not literals scattered through objects:

| group | keys |
|---|---|
| colour | `bg bg_alt surface surface_alt surface_high line text dim muted primary on_primary secondary tertiary accent_1…accent_6` |
| shape | `radius` (0–48 dp) |
| motion | `spring_stiffness` (50–2000), `spring_damping` (0.2–1.0), `duration_ms` (0–2000) |

Values are `#RRGGBB` / `#AARRGGBB`. **These are the same semantic slots the shipped family already
renders** (`~/polyqon-web/shared/design_tokens.json`, `presetPalette()` in Manager's `Theme.kt`), so a
pack maps onto existing code paths instead of inventing a parallel palette. Unknown keys are a hard
error: forward-compatibility is a schema bump, not a typo trap.

## 4. Objects and props

Every object file is `{ "object": "<id>", "props": { … } }`. The registry
(`spec/objects.json`) defines each object: its host, its fallback, its slots and the exact prop
subset it accepts. Two examples of the vocabulary:

| prop | type | bounds |
|---|---|---|
| `fill`, `borderColor`, `tint` | colour | `#RRGGBB`, `#AARRGGBB`, or `@token` |
| `gradient`, `textGradient` | gradient | 2–6 stops, each `{color, position 0..1}`, non-decreasing |
| `gradientAngle` | number | 0–360 |
| `corner` | number | 0–48 dp, host multiplies by the user's shape scale |
| `borderAlpha`, `fillAlpha`, `opacity` | number | 0–1 |
| `borderWidth`, `shadow`, `padding`, `gap`, `iconSize`, `fontSize`, `blur` | number | capped per prop |
| `labelAlign`, `animate`, `shape`, `order` | enum / slots | closed lists — never free text |
| `font` | font | family id (`system sans serif mono rounded condensed display`) or `assets/fonts/*.ttf|otf` |
| `glyph`, `background`, `qmgLoop` | asset | must be declared, extension checked per kind |

**Deliberately absent from v1:** expressions, formulas, scripts, network references, remote images,
arbitrary paths, per-device overrides. Each of those has been the failure mode of every
"community theme" system before this one.

## 5. Host contract

1. Read `manifest.json`; refuse if `schema` is not understood.
2. Refuse if this host id is absent, or `minHost` is newer than the host.
3. Validate again on the device with the same rules (the validator is the reference; hosts may not
   be more permissive).
4. Apply object by object; an object whose props fail is skipped and the object falls back to
   stock — never a half-applied surface.
5. Keep the previous pack until the new one has rendered one frame successfully.
6. SystemUI objects are additionally gated by the module's existing three-strike boot guard, 15 s
   dead-man switch and one-tap restore.

## 6. Trust

### 6.1 Signature format

A pack may carry `signature.json` at the archive root. It is optional; without it a pack is
**Local** and only applies while Developer mode is on.

```json
{
  "alg": "ecdsa-p256-sha256",
  "keyId": "unbolt-2026",
  "sig": "<base64 DER signature>",
  "files": { "manifest.json": "<sha256 hex>", "tokens.json": "..." }
}
```

Signed bytes are ASCII, one line per entry, sorted by name — reproducible in any language:

```
ubpack-signature/1
<keyId>
<sha256>  <entry name>
```

Every archive entry except `signature.json` itself must appear exactly once, so deleting or adding
a file invalidates the signature rather than slipping past it. The signature is ECDSA P-256 over
SHA-256, DER-encoded — `SHA256withECDSA` in Java/Android, `ec.ECDSA(hashes.SHA256())` in Python.

Trusted keys live in `pack-keys.json` (`keyId` → base64 DER SubjectPublicKeyInfo) and ship in
each host. The private half is never in this repository.

Reference implementation: `ubpack.py` in Unbolt Dev (`new`, `from-json`, `sign`, `verify`,
`selftest`). Verification reports `signature: signed by <keyId>`, `signature: none (local
pack)`, `signature: unverified - <reason>`, or `E_SIG` when a signed pack has been altered.
`selftest` covers all four outcomes.

### 6.2 Badge rules

| source | signed | badge | allowed by default |
|---|---|---|---|
| Hub download | family cert or author key | **Verified** | yes |
| Hub download | none | **Unverified** | yes, with a one-line warning |
| Local file / Dev export | none | **Local** | only while Developer mode is on |

Developer mode is a visible toggle with a one-line risk statement and a "restore stock" action next
to it. Turning it off does not delete packs; it stops them being applied.

## 7. Gate results (schema 1)

```
$ python3 tools/ubpack.py selftest
ok      selftest passed: build -> verify -> tamper -> reject
```

The 15 negative cases cover: unknown prop, out-of-range number, object from an undeclared host,
unknown object id, decreasing gradient stops, unknown colour token, malformed hex, unknown token
key, executable payload, path traversal, asset hash mismatch, missing object file, wrong schema,
undeclared asset, unknown host.

## 8. Versioning

`schema` is the only axis. Both the validator and every host reject props an object does not list,
so **adding a prop to an existing object is a schema 2 change** — the alternative (silently ignoring
unknown props) would let a pack ship a card it believes is styled and get a stock one on an older
host. Adding a whole new object, or a new host, is a registry addition and stays schema 1: existing
packs simply do not name it.

## 9. Shared suite settings

These keys are deliberately identical in every app so a preference means the same thing across the
family. They are local app preferences, not pack data — a pack never changes them directly.

| Preference key | Type | Default | Meaning |
|---|---|---|---|
| `unbolt_haptics` | boolean | `true` | Family haptics master switch, with a control in every More/settings surface. |
| `unbolt_haptics_intensity` | int 0–100 | `70` | Amplitude scale for tick (9 ms), click (16 ms) and success (16/34/22 ms). 0 disables feedback without hiding the switch. |

Android hosts scale true vibration amplitude; PolyQon's WebView scales pulse length because
`navigator.vibrate` exposes no amplitude. Both read the same 0–100 value.

## 10. Badge vocabulary

Every surface that shows a pack uses the same three states and wording:

| State | Badge | Meaning |
|---|---|---|
| signature verified by a trusted key | `signed · <keyId>` | Integrity and identity both proven. |
| unsigned, or signed by an unknown key | `unverified` | Structurally valid; nobody we trust has vouched for it. |
| signature present but broken | `signature invalid` | Archive changed after signing — never installed. |

A broken signature is refused by the installer itself, not merely hidden in the UI.
