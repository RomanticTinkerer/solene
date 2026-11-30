*Bluetooth or Local Network. Must setup and link a device beforehand for sharing.*
  
Use Syncthing's protocol for syncing data. Make two profiles on startup (first setup) for "Who are you?"

- Male (For Cycle sharing)
- Female (Cycle Tracking)

(gender data is only for application feature availability purposes, it is not stored. We are not trying to offend any gender groups, thank you.)

---

# Developed plan (October 2026, updated November 2026)

## What exists

The You tab has a "Partner Links" card that says "Coming soon" (`ui/you/YouScreen.kt`). Nothing behind it. There is no role choice at onboarding, no snapshot, no pairing, no scanner.

Constraints that shape the whole note: offline first, no accounts, no servers, no Google Play Services, FOSS dependencies only. The only new dependency v0 needs is a QR library.

## First-launch choice

The note above proposes Male / Female profiles, used only to decide which features appear. Suggestion: label the choice by **role** instead:

- **"I track my cycle"** → the full app.
- **"I follow a partner's cycle"** → partner mode.

The outcome is the same, and gender is still never stored. It also works for same-sex couples and for trans and non-binary users, so the disclaimer isn't needed. The choice can be changed later in Settings.

## Partner mode

A read-only view of whatever the tracker shares:

- cycle day and phase;
- next period estimate;
- fertile window (only if shared);
- selected symptoms, e.g. "cramps today" (only if shared);
- pregnancy week and summaries when pregnancy mode is on ([[Pregnancy Tracking (Detailed)]]).

Partner mode has no logging, predictions, or reminders of its own, except an optional "period expected in 3 days" notification from the shared estimate.

The snapshot is a photograph of one moment, not a live feed. Every partner screen carries "as of 3 days ago" and advances the cycle day from the snapshot date. The phase is shown as of that date, never guessed forward.

## Transport: borrow Syncthing's ideas, not its protocol

Syncthing's Block Exchange Protocol is built for syncing folders between many devices: block hashing, global discovery, relays, conflict resolution. Solene needs a one-way push of a snapshot of a few hundred bytes between two paired phones. Implementing the protocol would be most of the work for none of the need.

Take its two core ideas:

- **Device identity** = a key pair made on first use and kept on the device. The device ID is a hash of the public key.
- **Pairing**: both sides pin each other's ID. No accounts, no server.

### v0: QR snapshot (no networking at all)

1. The tracker taps "Share" and the phone shows a QR code containing the snapshot.
2. The partner scans it and partner mode updates.

This works anywhere, with no Wi-Fi, Bluetooth, or background service.

**v0 is plain, unencrypted JSON.** The data crosses screen to camera in the tracker's own hands, and the tracker chooses the moment. A key would have to come from a pairing step that v0 deliberately does not have. The honest cost: anyone who can see the screen can photograph the snapshot. Say so on the share sheet.

What v0 needs:

- **Encode:** ZXing core (`com.google.zxing:core:3.5.3`, Apache-2.0). `QRCodeWriter` returns a `BitMatrix`; draw the modules with Compose `Canvas`, about 10 lines. No bitmap step, no extra library.
- **Decode:** `com.journeyapps:zxing-android-embedded:4.3.0` (Apache-2.0), which wraps camera plus ZXing in one activity. Camera1 based, no Play Services, works on API 26. If it ages badly, swap to CameraX plus ZXing core; same decoder, more setup code.
- Avoid ML Kit. It is not FOSS and would block F-Droid.

Ship this first. Upgrade only when re-scanning gets annoying.

### v1: local network sync

- **Pairing:** scan a QR code once. It carries the device ID and the public key, and both sides store each other's key. Scanning is the authentication, so no separate one-time secret is needed.
- **Discovery:** Android's built-in NSD (mDNS) on the same Wi-Fi.
- **Connection:** mutual TLS with the pinned keys. The tracker pushes the latest snapshot, and the partner keeps only the latest one, encrypted at rest.
- **When:** whenever either app opens and the other is reachable, plus a "Sync now" button. No background service in v1.
- **Bluetooth:** only if local Wi-Fi proves unreliable in practice. BLE GATT is more code and flakier.

### v1 crypto, with platform APIs only

No Bouncy Castle, no Tink, no libsodium. `javax.crypto`, `java.security` and the Android Keystore cover it.

| Job | API |
|---|---|
| Key pair | `KeyPairGenerator.getInstance("EC")` with `ECGenParameterSpec("secp256r1")` (P-256) |
| Shared key | `KeyAgreement.getInstance("ECDH")`, then `MessageDigest.getInstance("SHA-256")` over the secret |
| Payload | `Cipher.getInstance("AES/GCM/NoPadding")`, random 12-byte IV, 128-bit tag |
| Key at rest | AES-GCM wrap key held in `AndroidKeyStore`, wraps the EC private key's PKCS#8 bytes |

- **No separate signature.** AES-GCM already rejects a modified payload, and the key only exists between two phones that pinned each other. ECDSA on top would add code and prove nothing extra.
- **Why wrap instead of a Keystore EC key:** `KeyProperties.PURPOSE_AGREE_KEY` needs Android 12 (API 31). `minSdk` is 26. A software P-256 key, wrapped by a Keystore AES key, works on 26 and keeps the private key out of plain DataStore.
- **What is stored:** the public key is plain (X.509 bytes, base64). The private key is stored only wrapped. The partner's snapshot is a single JSON string.

### Snapshot format

v0, one QR, JSON with a fixed prefix so stray codes are rejected:

```
SLNE1.<base64url of the JSON below>
```

```json
{"v":1,"at":"2026-10-09T18:00:00+05:30","day":12,"phase":2,"period":"2026-10-25","fertile":["2026-10-18","2026-10-23"],"symptoms":["cramps"]}
```

| Field | Meaning |
|---|---|
| `v` | format version, must be 1 |
| `at` | when the tracker generated it, ISO offset date-time |
| `day` | cycle day on `at` |
| `phase` | 1, 2 or 3, straight from `FertilityRules`; null when fertility signs are off |
| `period` | predicted next period start |
| `fertile` | first and last day of the current fertile window, or absent |
| `symptoms` | short labels the tracker chose to share, or absent |

Fields the tracker didn't share are **absent**, never `null`.

v1 adds crypto around the same JSON:

```
SLNE2.<base64url of iv || ciphertext || tag>
```

**Size budget.** QR version 40 holds 2,953 bytes at error correction L, 2,331 at M, 1,663 at Q and 1,273 at H. Do not go near the top: dense codes are hard to scan off a phone screen. Keep the encoded string under about 1 KB and use correction level M.

- The example above is 141 bytes of JSON, so about 190 characters after base64.
- Toggles can push it to maybe 300 bytes of JSON, about 400 characters. Still one QR.
- v1 adds 12 bytes of IV and 16 of tag before base64.
- If a snapshot ever passes 1 KB, drop the symptom list first and say so in the share sheet. Do not chunk into multiple QR frames.

## Data model

One new DataStore block, either in `data/datastore/UserPreferences.kt` or a sibling `PartnerPreferences.kt` with its own `PreferencesKeys`. Reuse the existing `solene_prefs` store to avoid a second file on disk.

```kotlin
enum class PartnerRole { TRACKER, PARTNER }

data class PartnerSettings(
    val role: PartnerRole = PartnerRole.TRACKER,
    val sharingEnabled: Boolean = false,
    val sharePhase: Boolean = true,          // default on
    val shareNextPeriod: Boolean = true,     // default on
    val shareFertileWindow: Boolean = false, // default off
    val shareSymptoms: Boolean = false,      // default off
    val partnerName: String? = null,
    val peerPublicKey: String? = null,       // base64 X.509, null until paired
    val lastSnapshot: String? = null,        // partner side: raw JSON as received
)
```

Keys: `partner_role`, `partner_sharing_enabled`, `partner_share_phase`, `partner_share_next_period`, `partner_share_fertile_window`, `partner_share_symptoms`, `partner_name`, `partner_peer_public_key`, `partner_last_snapshot`.

The snapshot itself is a `@Serializable data class PartnerSnapshot` in `data/partner/`, mirroring the JSON above. `parse(raw)` returns null for a bad prefix, a bad base64, a bad date, or `v != 1`. Version 2 gets its own message ("update Solene"), not a guess.

On the tracker side the builder is a pure function over what the repository already has:

```kotlin
object PartnerSnapshotBuilder {
    fun build(
        now: ZonedDateTime,
        cycleDay: Int?,
        fertility: FertilityStatus?,
        settings: PartnerSettings,
        symptoms: List<String>,
    ): PartnerSnapshot?
}
```

`null` when `cycleDay` is null. No storage, no side effects, easy to test.

## Screens and flows

- **Onboarding:** one new first step, "I track my cycle" / "I follow a partner's cycle". The second one skips the cycle questions.
- **Settings:** a "Partner" section, tracker side: a switch, four per-field toggles, the partner's name, "Show QR", and "Stop sharing". Partner side: "Scan", "Sync now" (v1), and "Unpair".
- **Share sheet:** full-screen white card with the QR, the sentence "Anyone who sees this screen can read it", and a "Done" button.
- **Scan:** the ZXing activity, then a confirm screen showing what arrived ("Cycle day 12, period around 25 Oct. As of 9 Oct.").
- **Home, partner mode:** one card with cycle day, phase, next period and the "as of" line. No logging buttons, no day editing.
- **Home, tracker mode:** a small "Shared with {name}" row while sharing is on, tappable to the Partner settings.
- **You tab:** the "Coming soon" card is replaced by a real Partner Links row.

## Privacy and safety

- Sharing is set up and revoked **only on the tracker's phone**. The partner can't request data, change what's shared, or see history beyond the latest snapshot.
- **Per-field toggles.** The default shares only the next period estimate and the phase.
- Notes are never shared.
- A visible "Shared with {name}" indicator sits on the tracker's Home while sharing is on.
- **Revoking** deletes the pairing keys, so no further syncs happen. The UI says honestly that what was already shared stays on the partner's phone until replaced or removed.
- **Coercion risk:** partner tracking can be abused in controlling relationships. Keep it easy to turn off, never hidden, and never something the partner can switch on remotely.

## Milestones

One PR each. M1 and M2 ship the whole v0 value.

**M1: role choice and partner shell.**
- First onboarding step, `PartnerRole` and its DataStore keys, partner-mode Home card with an empty state, Settings row.
- Checks: (a) "I follow a partner's cycle" hides logging, calendar and Stats; (b) switching back in Settings restores them; (c) the tracker flow is unchanged when the first option is picked; (d) gender is never written anywhere.
- Test: `PartnerRole.fromSetting("PARTNER")` round trip plus an unknown value falling back to `TRACKER`, in `android/app/src/test/java/com/solene/app/data/partner/PartnerRoleTest.kt`.

**M2: snapshot builder and the share screen.**
- `PartnerSnapshot`, `PartnerSnapshotBuilder`, the QR sheet, ZXing core for encoding.
- Checks: (a) toggles off remove fields rather than writing null; (b) the encoded string stays under 1 KB with every toggle on; (c) the QR fills a 300 dp card and scans from another phone; (d) with no cycle day, the share button is disabled with an explanation.
- Test: `PartnerSnapshotTest` builds a snapshot with everything on, asserts the encoded length, and round-trips `build` then `parse`.

**M3: scanner and partner view.**
- ZXing embedded activity, `parse`, `lastSnapshot`, the partner Home card with the "as of" line.
- Checks: (a) a valid code updates the view; (b) `v:2` shows "update Solene"; (c) a random QR shows "not a Solene code" and changes nothing; (d) cycle day advances by one each day, phase does not.
- Test: `PartnerSnapshotTest` rejects a wrong prefix, bad base64, a bad date and `v:2`.

**M4: pairing keys and local network sync.**
- EC key pair wrapped by a Keystore AES key, pairing QR, NSD discovery, mutual TLS, AES-GCM payloads, "Sync now".
- Checks: (a) both phones derive the same key and the partner decrypts; (b) one flipped byte fails and the old snapshot stays; (c) an unpaired phone finds nothing; (d) unpair stops all traffic.
- Test: `PartnerCryptoTest` on the JVM derives a key on both sides of an ECDH exchange, round-trips AES-GCM, and asserts a tampered ciphertext throws. Keystore wrapping is device-only, so it stays out of the JUnit test.

**M5: per-field toggles, revoke, and pregnancy fields.**
- Wire the remaining toggles, the "Shared with" row, revoke, and the pregnancy fields once [[Pregnancy Tracking (Detailed)]] lands.
- Checks: (a) each toggle changes the next snapshot only; (b) revoke clears `peerPublicKey` and the indicator; (c) the partner phone keeps the last snapshot and says it is no longer updating.

## Edge cases and risks

- **Multicast blocked:** many routers and guest networks block multicast, so NSD finds nothing. Keep the QR path as the fallback.
- **Reinstall:** reinstalling loses the Keystore key, so the devices must re-pair. Say so in the UI.
- **Version skew:** the snapshot carries `v`. A partner app that sees an unknown version shows "update Solene" instead of guessing.
- **Stale snapshot:** the partner phone can show week-old data. The "as of" line is the only defence; never show a phase without it.
- **Screen brightness:** a QR on a dim screen fails to scan. Force the share sheet to full brightness while it is open and restore it on close.
- **Plain v0 QR:** anyone in the room can photograph it. The share sheet says so. Encryption arrives with pairing in v1.
- **Clock skew:** two phones with different clocks make "as of" wrong. Use the tracker's `at` for the label, the reader's clock for "days ago", and never mix them.

# Ideas, not planned

- Share a "period started today" ping as a second, tiny QR, so the partner's estimate corrects early.
- An animated multi-frame QR for large snapshots. Only if the 1 KB budget ever fails.
- A "last synced" widget on the tracker's Home, so they know the partner is up to date.

# Open questions for the owner

1. Is a plain v0 QR acceptable, or must even the on-screen code be encrypted with a passphrase the couple types once?
2. Partner app: the same APK in partner mode (this plan), or a separate smaller APK?
3. How long should an old snapshot stay visible on the partner's phone before it says "too old, ask them to share again"?
4. The "period expected in 3 days" notification: on by default, or opt-in?
