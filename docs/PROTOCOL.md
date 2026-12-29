# Protocol notes

This app implements the **Android TV Remote Service v2** protocol directly. No
Google SDK, protoc-generated classes or BouncyCastle are used; the wire codec
and X.509 certificate generator are hand-rolled and covered by unit tests.

## Ports and transports

| Port | Purpose | Security |
| --- | --- | --- |
| 6467/tcp | Pairing | TLS 1.2/1.3, mutual auth with the phone's self-signed client certificate |
| 6466/tcp | Remote control | TLS 1.2/1.3, same client certificate, TV certificate pinned after pairing |
| 5555/tcp | Optional ADB debugging bridge | ADB protocol, authenticated with a dedicated persistent RSA-2048 key |

Every message on 6466 and 6467 is a protobuf message prefixed by its **varint
byte length** (the same framing as AOSP's `google-tv-pairing-protocol`). Frames
larger than 2 MiB are rejected.

### Certificates and trust

- The phone generates one RSA-2048 key pair and a self-signed X.509 certificate
  per paired TV (`ClientIdentity`). The TV identifies the phone by the public
  key in this certificate.
- The TV presents a self-signed certificate. During pairing it is accepted and
  its SHA-256 fingerprint is recorded. Every later connection (6466 and 6467)
  must present that exact certificate, otherwise the app refuses with
  *"The TV's certificate changed"*.
- Hostname verification is disabled because Android TV certificates carry no
  matching hostname; certificate pinning replaces it.
- Client identities are encrypted at rest with AES-256-GCM under a
  non-exportable Android Keystore key (`KeystoreSealer`).

## Pairing (port 6467)

`PairingClient` runs the AOSP pairing state machine:

1. Client → TV: `pairing_request` (`service_name = "atvremote"`, `client_name`).
2. TV → Client: `pairing_request_ack` (`server_name`).
3. Client → TV: `pairing_options` (input/output encodings).
4. TV → Client: `pairing_options` (chosen encoding, e.g. alphanumeric, 6 symbols).
5. Client → TV: `pairing_configuration` (encoding + client role).
6. TV → Client: `pairing_configuration_ack`. **The TV now shows the 6-character code.**
7. Client → TV: `pairing_secret`, computed as the SHA-256 pairing proof over the
   client and server RSA moduli/exponents and the code. The first byte is a
   check byte that is validated locally before sending, so an obvious typo is
   rejected without bothering the TV.
8. TV → Client: `pairing_secret_ack` (status 200) on success, or
   `status = 402 (BAD_SECRET)` when the code is wrong.

A wrong code does not require restarting pairing: the app keeps the session open
and lets the user correct the code while the TV dialog is still visible. The
TV may close the socket after a bad secret; the app then reports that pairing
expired and offers to start again.

## Remote control (port 6466)

After TLS, the client sends `remote_configure` with its version and requested
feature bitmask, and the TV answers with `remote_configure` containing the
features it supports. The client then sends `remote_set_active` with the
intersection.

### Feature bitmask

| Bit | Feature | Requested by app |
| --- | --- | --- |
| 0 | `PING` | yes |
| 1 | `KEY` | yes |
| 2 | `IME` | yes |
| 3 | `VOICE` | yes |
| 5 | `POWER` | yes |
| 6 | `VOLUME` | yes |
| 9 | `APP_LINK` | yes |

A control is only enabled when the TV advertises the corresponding feature.
The real Acer R10G test TV reported bitmask `639`
(`ping, key, ime, voice, power, volume, app_link`).

### Message field map

Outer `RemoteMessage` oneof field numbers:

| Field | Message | Direction |
| --- | --- | --- |
| 1 | `remote_configure` (code1, device_info, protocol_version) | both |
| 2 | `remote_set_active` (active) | client → TV |
| 3 | `remote_error` | TV → client |
| 8 | `remote_ping_request` (val1) | TV → client only |
| 9 | `remote_ping_response` (val1) | client → TV |
| 10 | `remote_key_inject` (key_code, direction) | client → TV |
| 20 | `remote_ime_key_inject` (app_info, text_field_status, ime_counter, field_counter) | TV → client |
| 21 | `remote_ime_batch_edit` (text_field_status, ime_counter, field_counter, text) | client → TV |
| 22 | `remote_ime_show_request` (show) | TV → client |
| 30 | `remote_voice_begin` (session_id) | both |
| 31 | `remote_voice_payload` (session_id, samples) | client → TV |
| 32 | `remote_voice_end` (session_id) | client → TV |
| 40 | `remote_start` (started) | TV → client |
| 50 | `remote_volume_level` (volume_level, volume_max, volume_muted) | TV → client |
| 90 | `remote_app_link` (app_link) | client → TV |

Unknown fields are skipped by wire type, so newer TV firmware does not break
decoding.

### Key direction model

The `direction` field was mapped by observing a real TV:

| Value | Name | Meaning |
| --- | --- | --- |
| 1 | `START_LONG` | Key down; held until the matching `END_LONG`. The TV treats a quick press + release as a click and a long hold as a long-press / native auto-repeat. |
| 2 | `END_LONG` | Key up for a `START_LONG` press. |
| 3 | `SHORT` | A complete tap. Used for media, power, mute and extra keys. |

Remote buttons therefore send `START_LONG` on finger-down and `END_LONG` on
finger-up. Volume/Channel rocker taps and drags are translated into discrete
key taps (one per step) so the scroll-wheel detent haptic matches exactly one
volume or channel adjustment.

### Quirks discovered on real hardware

- **Never send a client-initiated `remote_ping_request`.** The real TV answers
  it with `remote_error` and closes the socket. The client only responds to
  server pings (`remote_ping_response`), and link quality is derived from
  measured handshake time, server ping count and reconnect/failure counters
  instead of an invented ping.
- The TV sends `remote_start` when the remote session becomes active; the app
  waits for the configuration reply before enabling controls.
- `remote_ime_show_request` (field 22) is sent when the TV focuses a text field;
  the app opens its keyboard dialog automatically.
- App links (`remote_app_link`) work only for links the TV's own handler
  accepts; several tested links returned `remote_error`, which the app shows
  instead of pretending they opened.
- Volume and mute state arrive unsolicited in `remote_volume_level` and are
  reflected in the UI immediately.

## Text input

Text goes through the TV's IME service. The TV sends `remote_ime_key_inject`
with the current `ime_counter` and `field_counter`; the client answers with
`remote_ime_batch_edit` using the same counters and the new text. Backspace is
key code 67 (`DEL`) and Enter is key code 66 (`ENTER`), sent via
`remote_key_inject`.

## Voice search

1. The app registers its session waiter **before** sending `KEYCODE_SEARCH`
   (84) to focus the TV's voice entry point, because the TV can answer on the
   reader coroutine before `sendKey()` returns.
2. On `remote_voice_begin` (field 30) the app immediately replies with the same
   session id and starts recording. A stale `remote_voice_begin` that arrives
   when no session is being opened is closed with `remote_voice_end`.
3. Audio is 16-bit mono PCM at 8 kHz. Android TV voice services require
   payloads of at least 8 KB (smaller chunks were rejected on Shield TV), so
   the phone reads non-blocking 640-byte (40 ms) frames and accumulates them
   into 8 KB `remote_voice_payload` (field 31) messages; the final partial
   payload on release is zero-padded to 8 KB.
4. `remote_voice_end` (field 32) closes the session; the microphone is released
   immediately. A `remote_voice_end` received from the TV also stops the audio
   stream (and the app does not echo it back).

If the TV does not start a voice session within 2.5 s, the app stops and shows
a timeout message rather than pretending to listen. Microphone permission,
initialisation, read errors and a 2 s no-audio stall each surface a specific
message.

## Link quality

There is no safe client-initiated ping, so quality is a score (0-100) computed
from real measurements:

- TLS + protocol handshake time: `> 650 ms` −10, `> 1200 ms` −20, `> 2500 ms` −35.
- Reconnects: −12 each, capped at 4.
- Failures: −8 each, capped at 3.

Grades: ≥ 85 Excellent, ≥ 65 Good, ≥ 40 Fair, otherwise Poor. The Settings
screen shows the raw handshake time, server ping count, reconnect count and
failure count so the grade is explainable.

## Discovery

- NSD/mDNS browses `_androidtvremote2._tcp.` for Remote Service v2 TVs.
- `_googlecast._tcp.` (cast-only) and `_androidtvremote._tcp.` (legacy v1) are
  listed honestly as unsupported and can be hidden in Settings.
- When mDNS finds nothing, the app probes TCP 6467 across the phone's local
  subnet (clamped to a /24) using `LinkProperties`.
- Manual IP entry (IPv4 or host name, optional port) works on networks that
  block multicast.

## Optional ADB debugging bridge (port 5555)

Android TV's Remote Service has no installed-app list, no settings-launch
message and no now-playing message. Those features use the TV's own ADB daemon
when the user has enabled developer debugging on the TV.

- **Dedicated persistent key.** `AdbIdentityStore` generates one RSA-2048 key
  pair on the phone and stores it AES-256-GCM encrypted under Android Keystore.
  It is separate from the per-TV TLS identities, so re-pairing a TV does not
  change the ADB key.
- **Public key format.** `AUTH_RSAPUBLICKEY` carries the base64 of Android's
  524-byte `RSAPublicKey` struct (modulus words, `n0inv`, `rr`, exponent) plus a
  comment and trailing NUL. The MD5 of that struct is the fingerprint the TV
  shows as `last_key_received` and in the app's Settings screen.
- **Handshake and signature.** `CNXN` → TV sends `AUTH TOKEN` (20 random bytes) → client replies
  `AUTH_SIGNATURE` → TV accepts with `CNXN`, or sends another `AUTH TOKEN` if the
  key is unknown → client sends `AUTH_RSAPUBLICKEY` → TV shows "Allow USB
  debugging?" → on approval the TV sends `CNXN`. The signature is PKCS#1 v1.5
  (`RSA/ECB/PKCS1Padding`) over `DigestInfo(SHA-1)` where the **token itself is
  the digest** (`30 21 30 09 06 05 2b 0e 03 02 1a 05 00 04 14 || token`). It must
  not be hashed again: `SHA1withRSA` over the token produces
  `DigestInfo(SHA1(SHA1(token)))`, which `adbd` rejects, so the TV falls back to
  showing the approval dialog on every reconnect. `AdbAuthSigner` implements the
  correct scheme and is covered by a golden-vector test from a real Google `adb`
  handshake. The public key is sent once per connection; a second token after
  the key means the prompt was declined, so the client stops instead of
  re-sending the key and re-triggering the dialog.
- **One shared connection.** `AdbConnectionManager` owns a single authenticated
  socket per TV, serialises commands with a mutex and reuses it for the app
  list, app launch, Wi-Fi/Bluetooth shortcuts and now-playing polling. On a
  dropped socket it reconnects with the saved key and retries once.
- **Shell commands.** A shell command opens a stream with `A_OPEN`
  `shell:<command>\0`, receives `OKAY`/`WRTE` packets, sends `OKAY` acks and
  reads until `CLSE`. Checksums are validated when non-zero. `exec:` is used
  instead of `shell:` when stdout is binary (no PTY line-ending translation);
  `shellBytes` collects a bounded output and `streamExec` delivers chunks to a
  callback for long-lived streams, polling the shared socket in 250 ms steps so
  a stop request or idle timeout can close the remote stream cleanly at a
  packet boundary without corrupting the socket.
- **TV screen streaming.** Fast path runs
  `screenrecord --output-format=h264 --size 1280x720 --bit-rate 4000000 --time-limit 180 -`
  over `exec:`. `screenrecord`'s hidden raw-output mode writes Annex B H.264
  (SPS/PPS then frames) to stdout and exits at the time limit (restarted by the
  app). 720p/4 Mbps is used because 1080p failed on the R10G with an encoder
  error (`-38`). A shell pidfile records the recorder's PID for `kill -INT`
  cleanup when the viewer closes. On the phone `H264AccessUnitParser` splits
  access units (AUD/SPS/PPS/SEI or VCL with `first_mb_in_slice == 0` starting a
  new picture), `MediaCodec` decodes AVC to YUV_420_888 images, and
  `YuvFrameConverter` converts/resamples to ~640 px ARGB frames. If no frame
  decodes within 3.5 s or the codec rejects the stream, the viewer falls back to
  the raw `exec:screencap` loop (`RawScreencap` handles the 12-/16-byte header)
  and `screencap -p` PNG.
- **TV-side icon helper.** Rendering icons in one go avoids pulling every app's
  APK (tens to hundreds of MB). The phone pushes `assets/tv_icon_extractor.dex`
  (3,748 bytes, source in `tools/tv-icon-extractor/TvIconExtractor.java`) to
  `/data/local/tmp/smarttvremote/` once per TV and runs
  `CLASSPATH=<dex> app_process /system/bin com.smarttvremote.iconx.TvIconExtractor <out> 96 <pkg>...`
  (`app_process` is the standard shell-side loader used by tools such as
  scrcpy; nothing is installed). The helper gets the TV's system `PackageManager`
  via `ActivityThread.systemMain()` reflection, resolves each package's launcher
  icon, draws it to a 96×96 PNG and writes one bundle: big-endian magic `STVI`
  followed by repeated `int32 nameLen, UTF-8 name, int32 pngLen, PNG bytes`.
  The phone pulls that single file over ADB sync and parses it (`TvIconBundle`).
  Any failure falls back to the legacy path (`pm path` + pull APK + phone
  `PackageManager` icon extraction).
- **App list.** `cmd package query-activities --brief -a
  android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER` plus
  the same query for `android.intent.category.LAUNCHER`; results are merged by
  package (leanback wins) and launched with `am start -n <pkg>/<activity>`
  falling back to `monkey -p <pkg> -c <category> 1`.
- **Wi-Fi / Bluetooth shortcuts.** The manager tries the standard AOSP intents
  (`android.settings.WIFI_SETTINGS`, `android.settings.panel.action.INTERNET_CONNECTIVITY`,
  `com.android.tv.settings/.connectivity.NetworkActivity`, and the Bluetooth
  equivalents); success is reported only when the shell output contains
  `Starting: Intent` without an error.
- **Now-playing.** `dumpsys media_session` is parsed for the active session,
  playback state, position, speed, update time and metadata. The UI shows only
  what is actually present: if the dump has no duration, no progress bar is
  drawn; if the app does not advance position, elapsed time is not invented.
- **Diagnostics.** State transitions, key fingerprint and failures are logged
  to logcat under `SmartTvRemoteAdb` and kept in memory for Settings → TV
  debugging bridge.

## Message codecs and tests

All pairing and remote frames are encoded and decoded by `ProtoWire` and
`ProtoWriter` in `protocol/`. Golden vectors in `ProtocolVectorsTest` cover
pairing frames, the pairing hash, configure/set-active/ping/key/text/app-link/
voice frames, and decoding of real TV messages. `FrameReaderTest` covers varint
framing across arbitrary chunk boundaries.
