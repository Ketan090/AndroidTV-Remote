# Feature support & limits

Everything below is honest about what is implemented, what has been verified on
real hardware, and what the protocols simply do not support. Unavailable
controls explain why in the UI instead of pretending to work.

## Verification status

Test setup: debug APK on a **Pixel 6 Pro emulator (Android 13, API 33)** paired
over the LAN to a real **Acer R10G Google TV (Android 14, Remote Service
6.9.906821247, feature bitmask 639)**. Evidence came from the TV's own UI,
audio output, `dumpsys` output and `dumpsys adb` key list, not from the app's
own claims.

| Feature | Status | Notes |
| --- | --- | --- |
| mDNS / NSD discovery | Implemented, not verified against the real TV | The emulator's NAT does not carry mDNS to the LAN. |
| Subnet scan (6467) | Verified on emulator network | Scanned `10.0.2.0/24` and reported honestly that nothing answered. |
| Manual IP pairing | **Verified** | TV showed a 6-character code; entering it completed pairing and pinned the TV certificate. |
| Pairing persistence | **Verified** | Closing and relaunching the app kept the paired TV and reconnected. |
| Control TLS handshake + feature negotiation | **Verified** | Connected with features `ping, key, ime, voice, power, volume, app_link`. |
| Real-time TV state | **Verified** | Volume/mute matched the TV; device info `R10G / MOKA / Android 14 / 6.9.906821247`. |
| D-pad, OK, Back, Home | **Verified** | TV focus moved, OK activated, Back dismissed, Home returned to launcher. |
| Volume up / Mute / Unmute | **Verified** | TV volume stream and mute state changed and the app updated to match. |
| Brightness rocker (1% steps) | **TV-side verified on real Android 14 TV**; app flow not yet run on a phone | Replaces Channel in both layouts (left of D-pad in Exact, right of it in Standard). The TV's Remote Service ignores brightness key codes, so each tap reads `settings get system screen_brightness`, converts 0–255 to 0–100%, adds or subtracts exactly 1% (clamped 0–100) and writes `settings put system screen_brightness` over the approved ADB bridge, queuing rapid taps in order; if the write fails it falls back to the remote-service key. Earlier build (key events) changed the real TV 128 → 219 → 128, readout 50% → 86% → 50%. Probed the current command on the R10G: `screen_brightness` 10 → 13 (+1%, 4% → 5%) → 10 (−1%, restored), exit 0 with the value echoed. |
| Volume / Brightness percentages | **Verified on device** (earlier build) | Volume percent comes from `RemoteSetVolumeLevel` (with an ADB music-stream fallback when the TV hasn't pushed a level); brightness percent is read from `settings get system screen_brightness`. Both rockers show their percentage in the centre, or `--` when unavailable. In Standard mode no volume percentage or link-quality pill is shown beside the shortcut apps. |
| Volume / Brightness rocker haptics | **Verified on device** (earlier build); in-app haptics path strengthened | One detent tick per step. Haptics now use `performHapticFeedback` with `FLAG_IGNORE_GLOBAL_SETTING` on Android 13+ (so the app's Haptics switch still vibrates when the system touch-feedback switch is off), with a direct Vibrator one-shot fallback on older versions. |
| Touchpad swipe | **Verified** (earlier mapping); axes now inverted by request | Swipe moves TV focus. Current mapping inverts both axes: drag down = Up, drag up = Down, drag right = Left, drag left = Right; each step and tap ticks haptics. |
| TV screen live viewer (H.264 stream + raw `screencap` fallback) | Earlier PNG-capture build verified on real TV; raw TV output verified on Android 14 TV; **new H.264 stream path not yet run on a real TV** | Fast path streams the TV's `screenrecord --output-format=h264 --size 1280x720 --bit-rate 4000000 -` over an ADB `exec:` stream, splits Annex B access units (`H264AccessUnitParser`, unit tested), decodes with `MediaCodec` (`getOutputImage` YUV_420_888) and converts/resamples to ~640 px ARGB (`YuvFrameConverter`, unit tested). Live fps counts real decoded frames only. Stream restarts after the 180 s limit or a stall; the TV-side recorder is killed on close. If the hidden mode is unsupported or no frame decodes within 3.5 s, it falls back to the raw `screencap` loop (16-byte Android 10+ / 12-byte older headers, `RawScreencapTest`) and then `screencap -p` PNG. Honest black-frame notice for HDMI/AV/DRM. |
| TV screen record (`screenrecord` → Movies) | **TV-side verified on real Android 14 TV**; app flow not yet run on a phone | Media tab tile runs the TV's built-in `screenrecord` at 1280×720 4 Mbps (1080p failed on the R10G with encoder error `-38` while 720p produced a valid `ftypmp42` MP4), checks the process stays alive after start, stops with `kill -INT`, pulls the MP4 over ADB sync and saves it to `Movies/Smart TV Remote`; video only, max 3 min; leaving Media/backgrounding stops and saves. |
| TV file manager | **TV-side verified on real Android 14 TV**; app flow not yet run on a phone | Browses `/sdcard` with `stat`, edits UTF-8 text up to 256 KB, creates/renames/deletes with confirmation, sends phone files with sync progress, receives to `Downloads/Smart TV Remote`, and shares via FileProvider. Writes are confined to `/sdcard`. TV-side probes on the R10G: `stat` listing, `head -c` text read, `adb push`, `adb pull` (sync) and `rm` all succeeded on `/sdcard/Download`. |
| Real TV app icons | Legacy APK pull **TV-side verified on real Android 14 TV**; **new TV-side dex extractor not yet run on a real TV** | Cached PNGs are preseeded with the app list so names and icons paint in the same frame on revisit. Fast path pushes a 3.7 KB helper dex (`app/src/main/assets/tv_icon_extractor.dex`, source in `tools/tv-icon-extractor/TvIconExtractor.java`) to `/data/local/tmp/smarttvremote/` once per TV and runs it with `app_process` (nothing installed); the TV's `PackageManager` renders each launcher icon to a 96×96 PNG in one `STVI` bundle that the phone pulls in a single ADB sync transfer and parses with `TvIconBundle` (unit tested). Header shows real "Loading icons · n of m" progress. If the helper fails, the original path pulls each APK (`pm path` + sync RECV) and renders on the phone; monogram fallback when still unreadable. `pm path` and APK reads were verified on the R10G (world-readable base.apk, 51 MB product APK pulled as ZIP). |
| Touchpad tap / Back / Home | **Verified** | Tap sends OK; Back and Home buttons send their keys. The separate play/pause button was removed from this section. |
| Music media keys | **Verified** | Rewind, Previous, Play/Pause, Next, Forward and Stop send the standard Android TV media key codes. |
| Music player overlay (seek bar with white dot, title, constant controls) | **Verified on emulator + real TV media data** | Overlay layout, tap/drag/D-pad seek, live elapsed tick and press/focus animations work on the emulator. Controls stay visible at all times. With a known duration, tapping/dragging jumps the TV exactly by reading SmartTube's on-screen seek-bar bounds via `uiautomator dump` and tapping the matching spot; other players fall back to real left/right key steps. Without a duration the dot rests at the start (00:00), the bar stays unfilled and no fake progress is drawn. No TV-screen backdrop or thumbnail is shown. |
| ADB app list | **Verified** | Loaded 54 real launcher apps from the TV and launched apps from the list. |
| APK install on TV (ADB sync v1 + `pm install -r`) | Implemented (opt-in ADB) | Copies the picked APK to cache, pushes it to `/data/local/tmp`, runs `pm install -r`, reports TV result/errors, cleans up and reloads the list. Requires the TV's install confirmation. |
| App uninstall (`pm uninstall --user 0`) | Implemented (opt-in ADB) | Trash action with confirmation on non-protected rows; system/launcher/Settings/Remote Service/GMS packages are blocked. |
| Four custom app shortcuts beside Power | Implemented | Defaults SmartTube, Open Browser, VLC, NetMirror in order; picker chooses any installed TV app; launch uses `monkey` with LEANBACK then LAUNCHER fallback. |
| Wi-Fi / Bluetooth shortcuts | **Verified** | Opened the TV's `NetworkActivity` and Bluetooth settings. |
| One persistent ADB key + single shared connection | **Verified on real TV** | `AdbIdentityStore` (Keystore-sealed key) + `AdbConnectionManager` + `AdbAuthSigner`. After one approval with "Always allow from this computer", an app restart reconnected with the saved key (`BF:E8:C0:…`), `adbd` accepted the signature (`CNXN accepted, authPrompt=false`) with no TV dialog, and the app list reused the same socket (one connect for the whole process). |
| Keyboard text entry | Implemented, not verified end-to-end on the TV | Needs a focused TV text field. Frames match captured golden vectors and unit tests. |
| Voice hold-to-talk | Implemented, not verified end-to-end on the TV | Earlier `KEYCODE_SEARCH` probe did not trigger `remote_voice_begin` on the observed screen. Current build registers the session waiter before `KEYCODE_SEARCH`, replies with the TV's session id immediately, captures 40 ms non-blocking frames into 8 KB payloads (8 kHz/16-bit/mono, minimum chunk size accepted by Android TV voice services), zero-pads the final partial chunk and sends `remote_voice_end`; also handles `remote_voice_end` from the TV and shows specific permission, microphone, stall and 2.5 s timeout messages. Protocol frames are covered by golden-vector tests. |
| App deep links | Implemented, TV-dependent | The test TV returned `remote_error` for several tested links; the app shows the TV's error. |
| Power key | Implemented, not exercised | Deliberately not pressed during verification to avoid powering off the test TV; wire format covered by unit tests. |
| IR Remote (Tata Play / Tata Sky HD RC6) | Encoder verified; layout, channel list & blink verified with a preview emitter; real IR not yet tested | IR button sits beside Settings on Home and on the Remote top bar. Mode is chosen in Settings → IR remote (default **Normal**): the supplied remote photo keeps its original aspect ratio, is scaled so the visible remote's length fits the screen height below a top gap equal to the Redmi Note 11S bottom bezel (~6.5 mm) and runs flush to the bottom edge, centred horizontally (equal left/right margins), has Back/Settings in the top corners and a red indicator LED above AV that blinks on every successful send; **Keys** lists all 40 verified RC6 keys. A small pill-shaped tab at the bottom centre, below the Tata Sky logo, opens a locally stored, editable list of custom channel number + name entries (1–4 digits, duplicate numbers rejected, add/edit/delete with confirmation); tapping a channel name sends its digits in order 180 ms apart then OK so the set-top box opens that channel, and a phone without an IR emitter can still prepare the list but never claims to send. TV power and AV on the photo are not in the verified code set and show an honest message instead of guessing. On the emulator Android reports no IR emitter, so the real build shows the honest unavailable card plus a read-only **Preview remote** button to inspect the artwork. Normal mode uses the supplied photo (white background removed) as an 824 × 1464 HD cutout with its original canvas ratio, scaling the visible remote body (alpha bounds x 158..652, y 0..1462) so its length fits the screen height below a top gap equal to the Redmi Note 11S bottom bezel (~6.5 mm / 41 dp), runs flush to the bottom edge in the original aspect ratio and is centred horizontally; only the transparent side padding extends past narrow screens, and an ultra-narrow viewport clamps to width so buttons stay reachable. The 38 kHz RC6 mode 6A encoder matches public Tata Sky LIRC values and raw Tata Sky HD remote captures in unit tests. A real IR emission still needs testing on a Redmi Note 11S + Tata Play HD box. |
| Themes, Settings, Apps screens | **Verified on emulator** | Light/dark/system switch, switches, paired-TV management, ADB diagnostics and capabilities cards render and work. |

## Permission behaviour

### Microphone (`RECORD_AUDIO`)

- Requested only when the user first holds the voice button, never at launch.
- The OS permission prompt is triggered once through Android's launcher; the
  answer is remembered, so the app never shows an in-app microphone dialog or
  relaunches the system prompt automatically on later presses.
- If denied, the voice bar shows **"Microphone off. Tap to enable"** and a tap
  opens this app's system settings page.
- The microphone is recorded only while the voice button is held.

### TV debugging authorization (ADB)

- The TV's own "Allow USB debugging?" dialog is **not** hidden or bypassed.
  It is shown once when the phone's persistent ADB key is first used.
- Choose **"Always allow from this computer"** and **Allow** once. The same
  key and a valid challenge signature are then reused across app launches,
  reconnections and TV re-pairing, and a single authenticated connection is
  shared by every ADB feature.
- Earlier builds re-prompted on every reconnect because the `AUTH_TOKEN`
  challenge was signed with `SHA1withRSA` (hashing the token twice), so `adbd`
  rejected the signature and fell back to asking for the key again. That is
  fixed in `AdbAuthSigner`.
- If the dialog is declined, the app stops the attempt and asks you to try
  again; it does not keep re-sending the key and re-triggering the prompt.
- If the TV later forgets the key (factory reset, revoked debugging
  authorizations, or clearing the TV's adb keys), the dialog appears again —
  that is the TV's decision, not repeated prompting by the app.

### IR blaster (`TRANSMIT_IR`)

- A normal install-time permission; Android shows no runtime prompt.
- Used only when a key is tapped on the **IR Remote** screen. Patterns go
  straight from the phone's IR LED to the Tata Play / Tata Sky HD set-top box;
  no network, account or cloud service is involved.
- Android's `ConsumerIrManager.hasIrEmitter()` decides availability. When it
  reports no emitter (emulator, or a phone without an IR blaster) the screen
  says so and does not offer controls that cannot work; a read-only **Preview
  **Preview remote** button shows the same artwork full screen for layout
  checks, while every tap still reports the missing IR blaster instead of
  sending; the channel list can still be prepared and edited.

## IR Remote (Tata Play / Tata Sky HD)

- Scope: **Tata Play / Tata Sky HD** set-top boxes only (Philips RC6 mode 6A,
  38 kHz, 25-bit frame, half-bit T = 444 µs, fixed double-width trailer `0`).
- Two modes, persisted in Settings → IR remote:
  - **Normal** (default): the supplied Tata Play remote photograph keeps its
    original aspect ratio and is scaled so its visible remote body's length
    fits the display height below a top gap equal to the Redmi Note 11S bottom
    bezel (~6.5 mm), runs flush to the bottom edge and is centred horizontally
    (system bars hidden, no scrolling). Only the cutout's transparent side
    padding extends past narrow phones; an ultra-narrow viewport clamps to
    width so no button is cut off. **Back** and **Settings** float in the
    top-left and top-right corners. 35 buttons
    on the photo are mapped to verified keys at their real positions; the
    photo's TV power and AV keys have no verified code and show an honest
    notice instead of sending a guess. A flat red indicator LED at the
    physical LED spot above AV (top-centre) is dim when idle and blinks bright
    red with a pale core on every successful send, including repeated taps.
  - **Keys**: the grouped list of all 40 verified keys (also includes Plan,
    Rewind, Play/Pause, Forward and Record, which are not on the photo).
  - **Channel shortcuts**: a small pill-shaped tab at the bottom centre of
    Normal mode, just below the Tata Sky logo, opens a custom list of channel
    entries. Each entry stores a 1–4 digit channel number and a name (trimmed,
    up to 40 characters); entries are added, edited or removed (with
    confirmation) and persisted locally on the phone. Duplicate channel
    numbers are rejected. Tapping a channel name presses its digits one after
    another (180 ms apart) followed by OK (`TataPlayKey.OK`) automatically
    through the phone's IR LED, blinking the indicator on each key, so the
    set-top box opens that channel; tapping another entry replaces a sequence
    still in progress. On a phone with no IR emitter the list can still be
    prepared and edited, but entries cannot be sent.
- Keys: Power, Mute, Volume ±, Channel ±, Up/Down/Left/Right, OK, Back, Home,
  Guide, Info, Help, Favourite, On Demand, TV, Settings, Apps, Plan, Rewind,
  Play/Pause, Forward, Record, Red/Green/Yellow/Blue and digits 0–9.
- Code source: public Tata Sky LIRC code table cross-checked against raw
  waveform captures of a real Tata Sky HD remote; the encoder reproduces those
  captures to the half-bit unit in unit tests.
- No fake state: Keys mode only reports the last key that was actually
  transmitted; nothing invents TV volume, channel or power state.
- This is independent of Remote Service v2 and works without pairing, Wi-Fi or
  any ADB authorization on the set-top box.
- Not in scope: other set-top box brands, learning IR codes from another remote,
  or long-press repeat on IR keys.

## What the Remote Service v2 protocol does not offer

- **Installed app list, launching apps, or opening TV settings.** Not part of
  the protocol. These use the optional ADB bridge over port 5555 and require
  developer debugging enabled on the TV.
- **Now-playing metadata, position or duration.** Not part of the protocol.
  The Media tab reads the TV's media session over ADB and shows only fields
  the TV actually reports.
- **A pointer / mouse cursor.** There is no cursor API for third-party remote
  clients. The Touchpad tab translates swipes into D-pad presses and says so.
- **Waking a TV that is fully powered off**, or volume control while it is in
  deep standby.
- **Casting or screen mirroring.** The **Cast phone** tile tries the phone's `CAST_SETTINGS` then `WIFI_DISPLAY_SETTINGS` screens and only reports success when Android really opened one; otherwise it guides you to Quick Settings → Cast / Screen cast. Android has no public third-party API to start system mirroring without a system or cloud Cast SDK.
- **QR-code pairing** for third-party clients; the Remote Service only offers
  the 6-character code flow.
- **Client-initiated keep-alive pings.** Real TVs answer them with
  `remote_error` and close the socket, so the app never sends them.
- **True playback progress for apps that publish no duration.** Android 14 TV
  `dumpsys media_session` output had no `duration` field. For SmartTube the app
  reads the player's own time labels and seek-bar bounds from the TV UI over
  the approved debugging bridge to get the real total duration; when a player
  exposes no duration at all, the white dot rests at the start (00:00), the bar
  stays unfilled and the overlay says "Duration not reported" rather than
  inventing a percentage or a total time.
- **Absolute seeking.** Remote Service v2 only accepts key events. For
  SmartTube the app taps the TV's own on-screen seek bar at the matching spot
  (exact timestamp). Other players fall back to real left/right key taps
  (about 10 seconds each, with an `≈ ±Ns` readout); without a duration the dot
  rests at 00:00 and tapping left/right of centre seeks back/forward relatively.
- **Rendering TV video or a real video/audio thumbnail on the phone.** The
  Remote Service has no now-playing or artwork messages, `dumpsys media_session`
  exposes no artwork, and SmartTube's app-private cache is not readable without
  root. The phone therefore cannot generically obtain the actual video/audio
  cover; the rounded dark player card mirrors the TV's real media-session
  title, subtitle, state and timing with no TV-screen capture or fabricated
  thumbnail.
- **APK install, uninstall or app launching through Remote Service v2.** Not
  part of the protocol; these use the opt-in ADB bridge over port 5555.
- **Legacy v1 remotes** (`_androidtvremote._tcp.`) and cast-only devices
  (`_googlecast._tcp.`); discovery lists them as unsupported.

## Design constraints kept throughout

- Phone-only app; nothing is installed on the TV (the optional icon helper is
  a temporary dex run from `/data/local/tmp` with `app_process`, never installed).
- No cloud, account, ads, analytics or background services.
- Flat solid colours only — no gradients, radial glows or decorative shadows.
- Inter variable font with an Apple-inspired minimalist layout: soft white /
  true-black backgrounds, light-grey surfaces, pale-blue highlights, pill
  buttons, rounded cards and a dependency-free Lucide-style stroke icon set.
- Remote layout defaults to **Normal** (volume rocker left of the D-pad,
  brightness rocker right) and the Material theme is the default.
- Music controls are hidden from the main Remote tab; they live in the Music
  tab next to Trackpad.
- Custom app shortcuts (SmartTube, Open Browser, VLC, NetMirror by default) sit
  beside the Power button and can be reassigned to any installed TV app.
- Quick actions use 2 × 3 soft light-grey rounded tiles with a centred icon and
  label, matching the supplied reference arrangement.
- Adaptive launcher icon: white TV-and-remote with Wi-Fi arcs on the dark
  rounded square, built from the supplied artwork.
- Music overlay controls stay visible at all times; touch and D-pad/keyboard
  focus are supported.
- The IR Remote entry sits beside Settings in the Home header and on the Remote
  top bar, and the IR screen is flat, solid-colour and consistent with the rest
  of the app.
- The Remote controls are vertically centred in the space between the mode
  switch and the bottom bar on tall phones, and the same column scrolls when it
  is taller than the viewport.
- Settings is ordered for everyday use (Appearance, IR remote, Control, Paired
  TVs, This connection, TV debugging bridge, Security) with a flat **About**
  card at the end: app identity and version, a highlighted creator credit
  (**Built with ♥ by Ketan Kishor Mahajan**), description, phone support, connectivity,
  source link and local-only privacy chips (no cloud, accounts, ads or
  analytics). Connection diagnostics and ADB details expand on demand so the
  screen stays uncluttered.
- The Remote top bar shows Back, a two-line device/status card (device name +
  live status on line one so the status is never clipped; model • host on line
  two) and only the IR Remote and Settings buttons.
