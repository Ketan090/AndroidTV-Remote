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
| Channel rocker | Implemented | Sends `CHANNEL_UP`/`CHANNEL_DOWN` key codes with the same press/release model as volume. |
| Volume / Channel rocker haptics | **Verified on device** | One detent tick per step; a single Volume Up tap changed TV volume 20 → 21. |
| Touchpad swipe | **Verified** | Swipe right moved TV focus from card 1 to card 2. |
| Touchpad tap / Back / Home / Play-Pause | **Verified** | Tap sends OK; dedicated buttons send their keys. |
| Music media keys | **Verified** | Rewind, Previous, Play/Pause, Next, Forward and Stop send the standard Android TV media key codes. |
| Music player overlay (seek bar with white dot, title, constant controls) | **Verified on emulator + real TV media data** | Overlay layout, tap/drag/D-pad seek steps with the always-visible white dot, live elapsed tick, `≈ ±Ns` readout and press/focus animations work on the emulator. Controls stay visible at all times. Seeking sends real left/right keys; absolute seek is not in the protocol. Filled bar/dot percentage appear only when the TV reports a duration (the test TV did not publish one for SmartTube/VLC/HDMI, so the dot rested at the centre with no fake fill). |
| ADB app list | **Verified** | Loaded 54 real launcher apps from the TV and launched apps from the list. |
| APK install on TV (ADB sync v1 + `pm install -r`) | Implemented (opt-in ADB) | Copies the picked APK to cache, pushes it to `/data/local/tmp`, runs `pm install -r`, reports TV result/errors, cleans up and reloads the list. Requires the TV's install confirmation. |
| App uninstall (`pm uninstall --user 0`) | Implemented (opt-in ADB) | Trash action with confirmation on non-protected rows; system/launcher/Settings/Remote Service/GMS packages are blocked. |
| Four custom app shortcuts beside Power | Implemented | Defaults SmartTube, Open Browser, VLC, NetMirror in order; picker chooses any installed TV app; launch uses `monkey` with LEANBACK then LAUNCHER fallback. |
| Wi-Fi / Bluetooth shortcuts | **Verified** | Opened the TV's `NetworkActivity` and Bluetooth settings. |
| One persistent ADB key + single shared connection | **Verified on real TV** | `AdbIdentityStore` (Keystore-sealed key) + `AdbConnectionManager` + `AdbAuthSigner`. After one approval with "Always allow from this computer", an app restart reconnected with the saved key (`BF:E8:C0:…`), `adbd` accepted the signature (`CNXN accepted, authPrompt=false`) with no TV dialog, and the app list reused the same socket (one connect for the whole process). |
| Keyboard text entry | Implemented, not verified end-to-end on the TV | Needs a focused TV text field. Frames match captured golden vectors and unit tests. |
| Voice hold-to-talk | Implemented, not verified end-to-end on the TV | An earlier `KEYCODE_SEARCH` probe did not trigger `remote_voice_begin` on the observed screen; the app times out with a message. |
| App deep links | Implemented, TV-dependent | The test TV returned `remote_error` for several tested links; the app shows the TV's error. |
| Power key | Implemented, not exercised | Deliberately not pressed during verification to avoid powering off the test TV; wire format covered by unit tests. |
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

## What the Remote Service v2 protocol does not offer

- **Installed app list, launching apps, or opening TV settings.** Not part of
  the protocol. These use the optional ADB bridge over port 5555 and require
  developer debugging enabled on the TV.
- **Now-playing metadata, position or duration.** Not part of the protocol.
  The Music tab reads the TV's media session over ADB and shows only fields
  the TV actually reports.
- **A pointer / mouse cursor.** There is no cursor API for third-party remote
  clients. The Touchpad tab translates swipes into D-pad presses and says so.
- **Waking a TV that is fully powered off**, or volume control while it is in
  deep standby.
- **Casting or screen mirroring.**
- **QR-code pairing** for third-party clients; the Remote Service only offers
  the 6-character code flow.
- **Client-initiated keep-alive pings.** Real TVs answer them with
  `remote_error` and close the socket, so the app never sends them.
- **True playback progress for apps that publish no duration.** Android 14 TV
  `dumpsys media_session` output on the test TV had no `duration` field; the
  player overlay shows an always-visible white dot as a relative tap/drag seek
  handle resting in the middle, keeps the bar unfilled, and shows "Duration not
  reported" rather than inventing a percentage or a total time.
- **Absolute seeking.** Remote Service v2 only accepts key events. Clicking or
  dragging the overlay seek bar is translated into real left/right key taps
  (about 10 seconds each for common TV players), with an `≈ ±Ns` readout.
  Click-to-seek uses the TV-reported duration to pick the number of steps;
  without a duration, tapping left/right of centre seeks back/forward.
- **Rendering TV video on the phone.** The phone app cannot capture the TV's
  HDMI/app video, so the rounded dark translucent player card mirrors the TV's
  real media-session title, subtitle, state and timing rather than showing a
  video feed or a thumbnail.
- **APK install, uninstall or app launching through Remote Service v2.** Not
  part of the protocol; these use the opt-in ADB bridge over port 5555.
- **Legacy v1 remotes** (`_androidtvremote._tcp.`) and cast-only devices
  (`_googlecast._tcp.`); discovery lists them as unsupported.

## Design constraints kept throughout

- Phone-only app; nothing is installed on the TV.
- No cloud, account, ads, analytics or background services.
- Flat solid colours only — no gradients, radial glows or decorative shadows.
- Inter variable font with an Apple-inspired minimalist layout: soft white /
  true-black backgrounds, light-grey surfaces, pale-blue highlights, pill
  buttons, rounded cards and a dependency-free Lucide-style stroke icon set.
- Remote layout defaults to **Exact** (volume rocker left of the D-pad, channel
  rocker right) and the Material theme is the default.
- Music controls are hidden from the main Remote tab; they live in the Music
  tab next to Trackpad.
- Custom app shortcuts (SmartTube, Open Browser, VLC, NetMirror by default) sit
  beside the Power button and can be reassigned to any installed TV app.
- Quick actions use 2 × 3 soft light-grey rounded tiles with a centred icon and
  label, matching the supplied reference arrangement.
- Monochrome adaptive launcher icon built from the supplied logo artwork.
- Music overlay controls stay visible at all times; touch and D-pad/keyboard
  focus are supported.
