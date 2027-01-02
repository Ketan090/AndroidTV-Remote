# Smart TV Remote

A phone-only Android remote for **Android TV / Google TV** that speaks the real Android TV Remote Service v2 protocol (pairing on **6467**, control on **6466**). It discovers TVs on your Wi-Fi, pairs the way the official Google TV app does (6-character code shown on the TV), and then controls the TV directly over mutually authenticated TLS.

Nothing is installed on the TV, there is no cloud, no account, no analytics and no ads. All traffic stays on your local network.

| Home | Remote | Trackpad | Media | TV screen | Settings |
| --- | --- | --- | --- | --- | --- |
| ![Home](docs/screenshots/01-home.png) | ![Remote](docs/screenshots/03-remote.png) | ![Trackpad](docs/screenshots/04-touchpad.png) | ![Media](docs/screenshots/05-media.png) | ![TV screen](docs/screenshots/07-tv-screen.png) | ![Settings](docs/screenshots/06-settings.png) |

> Screenshots were taken on a Pixel 6 Pro emulator (Android 13) running the debug build, paired to a real MOKA R10G Google TV (Android 14, Remote Service 6.9.906821247) on the local network. The Remote, Media and Settings screens show live state reported by that TV.

## Features

- **Discovery**
  - mDNS / NSD browsing for `_androidtvremote2._tcp.` (the modern Remote Service v2).
  - Other services are listed honestly as unsupported (`_googlecast._tcp.` = cast-only, `_androidtvremote._tcp.` = legacy v1 remote) and can be hidden in Settings.
  - Manual IP entry (IPv4, optional port) for networks that block multicast.
  - Local subnet probe of TCP port 6467 (using the phone's `LinkProperties`, clamped to a /24) when mDNS finds nothing.
- **Secure pairing**
  - Generates a per-TV RSA-2048 client key and self-signed X.509 certificate **on the phone** (hand-rolled DER encoder + `SHA256withRSA`, no BouncyCastle).
  - Implements the full pairing state machine (request → options → configuration → secret) with the SHA-256 pairing-code proof.
  - Wrong codes can be retried on the same pairing session; the TV shows the code.
  - The client private key is encrypted with **AES-256-GCM** using a key held in **Android Keystore** and stored in app-private storage. One identity per paired TV.
  - The TV's certificate is pinned (SHA-256 of DER) after pairing. If the certificate changes later, the app refuses to connect and explains why instead of trusting a different device.
- **Connection**
  - Persistent paired-TV list (DataStore), one-tap connect, automatic reconnect with exponential backoff while the app is in the foreground, manual disconnect.
  - Handshake negotiates the feature bitmask the TV advertises and only enables features the TV actually offers.
  - Real-time TV state: volume level / max / muted, current app label reported by the TV, device info (model, vendor, Android version, Remote Service version).
  - Link quality score computed from measured TLS + protocol handshake time, reconnects and failures (see [Protocol notes](docs/PROTOCOL.md#link-quality) for why it is not a ping).
- **Remote control**
  - Segmented **Remote / Trackpad / Media** layout with a clean wedge D-pad (hold to auto-repeat), OK, Back, Home, Mute and a Power button.
  - The Remote top bar keeps only Back, the device card, IR Remote and Settings. The card shows a live status dot (green when connected, amber while connecting/reconnecting, red on failure), the device name on a clear first line and `model · IP` underneath, so the name and IP stay readable without a "Connected" text label.
  - Volume rocker on the left and Brightness rocker on the right of the D-pad in the default **Normal** layout (Standard keeps both rockers on the right). Both rockers show their live percentage in the centre (`--` when the TV hasn't reported it): volume from the TV's `RemoteSetVolumeLevel` message (with an ADB fallback on the music stream), brightness by reading the TV's `screen_brightness` over the approved debugging bridge.
  - Brightness changes in real **1% steps** over the approved ADB bridge: each tap reads `settings get system screen_brightness`, converts it to a 0–100% level, adds or subtracts exactly 1%, clamps at 0/100 and writes `settings put system screen_brightness` back, returning the new value for the readout. Steps are queued in order so rapid taps never race; if the write fails it falls back to the remote-service brightness key. The Standard layout shows the brightness rocker on the right without a volume percentage or link-quality pill beside the shortcut apps.
  - Volume and Brightness rockers use scroll-wheel-style haptic detent ticks synchronised with every adjustment step (taps and drags), with no extra sliders or wheels. Haptics honour the app's own Haptics switch: on Android 13+ they call `performHapticFeedback` with `FLAG_IGNORE_GLOBAL_SETTING`, so they still vibrate when the phone's system touch-feedback setting is off; older versions use a direct Vibrator one-shot as the honest fallback.
  - 3 × 2 quick-action grid styled as soft light-grey tiles with a centred icon over its label: **Input menu**, **App list**, **Menu** on the first row; **Wi-Fi**, **Bluetooth**, **Settings** on the second.
  - Four customizable app shortcuts beside the Power button (defaults: **SmartTube**, **Open Browser**, **VLC**, **NetMirror** in that order). Tap to launch the app on the TV over ADB; edit via the picker to choose any installed TV app, or reset to defaults.
  - Press-and-hold behaviour: every press sends `START_LONG` on finger-down and `END_LONG` on finger-up, which the real TV interprets as a click for quick taps and as long-press / native auto-repeat when held. Media/power/mute/extra keys use `SHORT`.
  - Haptic tick (can be disabled in Settings).
- **Trackpad**
  - Swipe to send D-pad direction presses (directional swipes with repeat for long swipes; both axes are inverted: vertical drag down = Up, drag up = Down, and horizontal drag right = Left, drag left = Right), tap to select, and dedicated Back/Home buttons. Every swipe step and tap ticks haptics.
- **Keyboard / text entry**
  - Type on the phone keyboard and send text to the focused TV text field through the TV's IME service (`remote_ime_batch_edit`), with Backspace, Enter and Clear keys.
  - The keyboard dialog opens automatically when the TV sends `remote_ime_show_request` (field 22).
- **Voice search**
  - Hold-to-talk bar streams 16-bit mono 8 kHz PCM to the TV using the protocol's voice session (`KEYCODE_SEARCH` → `remote_voice_begin` → `remote_voice_payload` → `remote_voice_end`). The waiter for `remote_voice_begin` is registered before `KEYCODE_SEARCH` is sent, so a fast TV reply is never missed; the app replies with the same session id immediately, then starts recording.
  - Microphone audio is read non-blocking in 40 ms frames, accumulated into 8 KB payloads (the minimum chunk size Android TV voice services accept) and sent with `remote_voice_payload`. On release the final partial payload is zero-padded to 8 KB and `remote_voice_end` is sent. `remote_voice_end` from the TV also stops the stream.
  - Requests `RECORD_AUDIO` at runtime only when you first hold the button. If you decline, the voice bar itself shows "Microphone off. Tap to enable" and opens Android's app settings on tap instead of asking again. If the TV does not start a voice session within 2.5 s, or the microphone is denied/unavailable/stalls, the bar returns to idle and a specific error message is shown instead of failing silently.
- **Media & now-playing (truthful, opt-in)**
  - Standard Android TV media keys (**Previous**, **Play/Pause**, **Next**, **Stop**). **Rewind** and **Forward** send the real D-pad left/right seek keys (10 s back/forward) because SmartTube ignores `MEDIA_REWIND`/`MEDIA_FAST_FORWARD`.
  - **Previous** on SmartTube: its player restarts the current video on `MEDIA_PREVIOUS` when the position is past 10 s and only moves to the previous video on a second press near the start. When the app sees that the same video restarted, it sends the confirming second tap; at earlier positions and in other players one press already goes to the previous item.
  - The Media tab is a professional, flat dark controller card: a live status line (state dot + player name), the real video/artist title and channel line, a full-width seek bar with elapsed/total times and an always-visible white dot, a centred transport row (**Previous**, **−10 s**, **Play/Pause**, **+10 s**, **Next**) and **Mute**/**Stop** pills. Works with touch and with D-pad / keyboard focus (left/right on the focused bar seeks; Centre activates the focused button).
  - No fake TV-screen backdrop or video/audio thumbnail is shown: Android TV's media-session dump exposes no artwork and the Remote Service has no thumbnail message, so the card shows the real title, subtitle, state and timing on a flat dark surface.
  - Controls stay visible at all times (no auto-hide), with smooth press, focus and thumb-size animations.
  - Real-time sync: the title, subtitle, state, elapsed time and filled bar come from the TV's real media session over the optional debugging bridge (ADB). The TV's `PlaybackState` position is advanced to now using the TV's own uptime clock (SmartTube only rewrites it on events), so the elapsed time and dot keep moving during playback instead of freezing on the last key press. A determinate fill and duration appear **only** when the TV reports or exposes a real duration (SmartTube's own on-screen time labels are read through the debugging bridge whenever its controls are visible - the app never pauses or nudges playback on its own just to scrape them); when no duration is known the dot rests at the very start **00:00**, keeps the bar unfilled and the overlay says "No duration" rather than inventing progress.
  - Seeking: with a known duration, tapping or dragging the white dot jumps the TV to that exact timestamp — for SmartTube the app reads the TV's own on-screen seek-bar bounds via `uiautomator dump` (cached afterwards, so repeat jumps skip the slow dump) and taps the matching spot on the TV seek bar, so the jump is exact (verified on the test TV: dragging the dot moved SmartTube from ~7:02 to ~8:00 and the phone re-synced to the TV's new position; a second jump landed within ~1 s). While the TV buffers the new position the app keeps the chosen target under the dot instead of snapping back to the stale one, and drops it after a short timeout if the TV never lands. Players whose seek bar cannot be read fall back to real left/right key taps (about 10 s per step) with an `≈ ±Ns` readout; no fake percentage is ever drawn.
  - When there is no real session, or the TV hasn't approved debugging, the overlay says so and shows nothing invented. Nothing is polled when the Media tab is closed or the app is in the background.
  - **TV screen** opens an immersive full-screen live view of the TV: the real frame fills the screen, with a D-pad cluster (Up/Left/OK/Right/Down), display tools (fit/fill, rotate, TV mute, play/pause, picture save) and Settings/Home/Back/Close, all hideable from a chevron handle so only the picture remains. The picture itself is a touch surface: tap = OK, and dragging/swiping scrolls through repeated D-pad steps as the finger moves (no waiting for lift; both axes are inverted, drag down = Up, drag up = Down, drag right = Left, drag left = Right), ticking haptics on each step. The camera button saves the current real TV frame as a PNG to Pictures/Smart TV Remote (MediaStore, no storage permission; the app's Pictures folder on Android 8–9).
  - **Fast path for 20–30+ fps:** the app streams the TV's own display with `screenrecord --output-format=h264 --size 1280x720 --bit-rate 4000000 -` over a long-lived ADB `exec:` stream. The phone splits the Annex B stream into access units (pure-Kotlin `H264AccessUnitParser`, unit tested), decodes them with `MediaCodec` into YUV frames (`getOutputImage`) and converts/downsamples them to ~640 px frames (`YuvFrameConverter`, unit tested). That delivers the encoder's real frame rate instead of one slow screenshot per round-trip. The small live **fps** readout counts real decoded output frames (never synthesised values). The stream restarts automatically after `screenrecord`'s 180 s limit or a transient stall, and the TV-side recorder is stopped/cleaned up when the viewer closes.
  - **Honest fallback:** if `--output-format=h264` is not supported by the TV or no frame decodes within the 3.5 s probe, the viewer falls back to the original raw `screencap` read over `exec:`, then to `screencap -p` PNG. That path works on every TV tested but is slower. The now-playing poll pauses while the viewer is open so the bridge is free. HDMI / AV inputs and DRM-protected video are not part of the TV's own display composition, so the TV returns black frames; the viewer shows an honest black-frame notice explaining that instead of a blank picture. Streaming H.264 and the new decoder have not yet been exercised on a real TV because the test TV was unreachable during this build.
  - **Cast phone** tries the phone's own Cast settings screen (`android.settings.CAST_SETTINGS`, then `android.settings.WIFI_DISPLAY_SETTINGS`) and reports success only when Android really launched one; otherwise it tells you to open Quick Settings and tap Cast / Screen cast. Android exposes no public API for a third-party app to start system mirroring (that needs a system or cloud Cast SDK), so the app never pretends to cast.
- **TV screen record & file manager (opt-in ADB)**
  - Two more tiles sit directly under **TV screen** and **Cast phone** in the Media tab: **Record screen** and **File manager**.
  - **Record screen** runs the TV's built-in `screenrecord` at **1280×720, 4 Mbps** (H.264 MP4, video only, up to 3 minutes) to `/data/local/tmp`, confirms the recorder process is still alive after starting, stops it with `kill -INT`, waits for the MP4 to finalise, pulls it over the ADB sync protocol (`sync:` RECV/DATA/DONE) and saves it to `Movies/Smart TV Remote` via MediaStore (or the app's Movies folder on Android 8). 720p is deliberate: on the verified Android 14 Google TV, 1080p failed with an encoder error (`err=-38`) while 720p produced a valid MP4. The tile shows **Starting… / Stop recording / Saving…**; a refused encoder is reported honestly instead of pretending to record. Leaving the Media tab or backgrounding the app stops and saves a running capture. It never claims a file was saved unless a non-empty MP4 really arrived. Like the live view, it captures only Android's display, so HDMI/AV inputs stay black. (Recording uses the TV's `screenrecord` binary; nothing is installed on the TV.)
  - **File manager** browses the TV's shared storage (`/sdcard`) over the same debugging bridge: folders first with real sizes from `stat`, open folders (Up / Refresh), create folders, rename, delete with confirmation, read and edit UTF-8 text files up to 256 KB, send files from the phone with real sync progress, receive files to `Downloads/Smart TV Remote` (MediaStore on Android 10+, app Downloads folder on 8–9) and share a pulled copy through Android's share sheet via FileProvider. Binary or oversized files are refused for editing honestly and can still be downloaded or shared. All writes are confined to `/sdcard`.
- **IR Remote (Tata Play / Tata Sky HD)**
  - An **IR Remote** button sits directly beside the **Settings** button in the Home header and beside Settings on the Remote top bar.
  - Sends the real **Tata Play / Tata Sky HD** RC6 mode 6A code set at **38 kHz** (half-bit T = 444 µs, 25-bit frame, fixed trailer `0`) straight through the phone's own IR LED using Android's `ConsumerIrManager`. No network, account, cloud service or TV-side install is involved.
  - Two modes, chosen in **Settings → IR remote** (default **Normal**):
    - **Normal** shows the supplied Tata Play remote photograph in its original aspect ratio, scaled so the visible remote's length fits the screen height below a top gap equal to the Redmi Note 11S bottom bezel (~6.5 mm) and runs flush to the bottom edge, centred horizontally (equal left/right margins; nothing stretches and nothing scrolls; only the cutout's transparent side padding extends past the edge). System bars are hidden, and **Back** and **Settings** float in the top-left and top-right corners. Every button that exists on the photograph (35 keys) is tappable at its real position through scaled hit regions. The photo's TV power and AV keys are not in the verified Tata Play code set, so tapping them shows an honest explanation instead of sending a guessed code. A flat red indicator LED sits at the physical LED spot above AV (top-centre): it is dim when idle and blinks bright red with a pale core on every successful send, including repeated taps of the same key.
    - **Keys** shows the grouped list of all 40 verified RC6 keys, including Plan, Rewind, Play/Pause, Forward and Record which are not on the supplied photograph.
  - Keys: Power, Mute, Volume ±, Channel ±, D-pad, OK, Back, Home, Guide, Info, Help, Favourite, On Demand, TV, Settings, Apps, Plan, Rewind, Play/Pause, Forward, Record, Red/Green/Yellow/Blue and digits 0–9. The Keys screen shows the last key that was actually transmitted together with its function code.
  - **Channel shortcuts:** a small pill-shaped tab at the bottom centre of Normal mode, just below the Tata Sky logo, opens a custom list of channel entries, each a 1–4 digit channel number plus a channel name. Entries can be added, edited and removed (with confirmation), are stored locally on the phone, and reject duplicate numbers. Tapping a channel name presses its digits one after another over the IR LED (180 ms apart, each blinking the indicator LED) and then OK automatically, so the set-top box opens that channel; a newer tap replaces a sequence still in progress. On a phone without an IR emitter the list can still be prepared and edited, but taps never pretend to send.
  - Encoder verified against the public Tata Sky LIRC code table and raw waveform captures of a real Tata Sky HD remote (power, guide, volume, D-pad and select patterns match to the half-bit). If Android reports no IR emitter (for example on an emulator or a phone without an IR blaster), the screen says so honestly, offers no fake controls, and includes a read-only **Preview remote** button so the layout and channel list can still be inspected (taps report the missing emitter instead of sending). Not yet exercised on a physical Redmi Note 11S + Tata Play HD box.
- **Apps & TV settings (opt-in ADB over Wi-Fi)**
  - Android TV's Remote Service has no installed-app list, APK install or settings-launch message. With developer debugging enabled on the TV (port 5555), the app can read the TV's real launcher list, start apps, install APKs, uninstall apps, and open the TV's **Wi-Fi** and **Bluetooth** settings panels directly.
  - **Install apps:** an **Install apps** pill sits at the top-right of the Apps screen. Pick an `.apk` with the system file picker; the app copies it into private cache, pushes it in 64 KB chunks with the ADB sync v1 protocol to `/data/local/tmp/stvr_install_<ts>.apk`, runs `pm install -r`, reports real progress/stage and the TV's own result/error message, then removes the temporary file and refreshes the app list. TV-side approval prompts are awaited, and cancelling is guarded so a pending install doesn't restart itself.
  - **Fast real app icons:** cached icons for the current TV's apps are applied with the list in the same frame, so revisiting Apps shows names and icons immediately. For missing icons the phone pushes a 3.7 KB helper dex (`tv_icon_extractor.dex`, compiled from `tools/tv-icon-extractor/TvIconExtractor.java`) to `/data/local/tmp/smarttvremote/` once per TV and runs it with `app_process` (nothing is installed on the TV). The TV's own `PackageManager` renders each launcher icon to a 96×96 PNG and writes one `STVI` bundle; the phone pulls that single small file over ADB sync and decodes the PNGs (`TvIconBundle`, unit tested). The list header shows "Loading icons · n of m" while icons arrive. If the helper can't run on a TV build, the app falls back to the original per-APK pull (`pm path` + sync RECV + phone `PackageManager`); apps whose icon still can't be read keep an honest monogram instead of a fake icon. The TV-side helper and bundle path were unit tested but not yet run on the real TV (it was unreachable during this build).
  - **Uninstall apps:** every non-protected app row has a trash button that opens a confirmation dialog ("Uninstall <app>? This removes <app> (<package>) from the TV.") before anything happens; confirming uninstalls via `pm uninstall --user 0 <package>`. System/launcher/settings/Remote Service/GMS packages are blocked from uninstall so the TV can't be left without a way to control it.
  - **Protected packages:** launcher, system UI, Settings, Remote Service and Google Play services can't be uninstalled from the app.
  - **One authorization per TV:** the phone generates one dedicated RSA-2048 ADB key pair, stores it encrypted with AES-256-GCM under Android Keystore, and reuses it across app launches, reconnections and TV re-pairing. Approve the TV's "Allow USB debugging?" dialog once with **"Always allow from this computer"**.
  - **Correct challenge signature:** the 20-byte `AUTH_TOKEN` is signed as the SHA-1 `DigestInfo` digest itself (PKCS#1 v1.5), matching what `adbd` verifies. Verified on a real TV: after one approval, reconnects and app restarts are accepted by signature with no dialog.
  - **One shared connection:** a central `AdbConnectionManager` keeps a single authenticated ADB connection while the app is in the foreground and serialises all commands (app list, launch, Wi-Fi/Bluetooth shortcuts, now-playing). Opening screens or pressing buttons does not create new authentication sessions.
  - **Automatic reconnect:** if the TV drops the connection, the manager reconnects with the saved key and retries the command once. A new TV dialog only appears if the TV itself lost its approval.
  - **Diagnostics:** connection state, the persistent key's MD5 fingerprint and recent log lines are shown in **Settings → TV debugging bridge** and written to logcat with tag `SmartTvRemoteAdb`.
- **Design & UX**
  - Jetpack Compose + Material 3, **Inter** variable font (SF Pro isn't redistributable on Android), Apple-inspired premium minimalist look: soft white / true-black backgrounds, light-grey surfaces, pale-blue highlights, pill buttons, rounded cards and a dependency-free Lucide-style stroke icon set.
  - Flat solid colors only (no gradients, radial glows, shadows or decorative noise), light/dark/system themes, edge-to-edge layout, animated navigation, and short status messages only for important events (connected/reconnected, TV or ADB errors).
  - Adaptive launcher icon built from the supplied artwork: the white TV-and-remote with Wi-Fi arcs on the dark rounded square (density-specific PNG foregrounds on a matching dark background, no vector duplicate).
  - Clean, minimal UI: only primary values and controls are shown on each screen (IP address, TV certificate SHA-256, capabilities, ADB key fingerprint in Settings) with explanatory paragraphs removed; microphone permission is requested at most once via the system prompt and the in-app bar simply shows "Microphone off. Tap to enable" if denied, so no permission dialog repeats on every press.
  - Modern minimalist video-player overlay in the Media tab and soft light-grey reference-style quick-action tiles on the Remote tab, both with shared flat colours, rounded corners and haptic press feedback.
  - **About** card at the end of Settings: app identity and version, a highlighted creator credit (**Built with ♥ by Ketan Kishor Mahajan**), a short description, phone support, connectivity, source link and local-only privacy chips (no cloud, accounts, ads or analytics).
- **Privacy**
  - Local network only; no backend, no SDKs for ads/analytics, `allowBackup=false`, no background services, microphone only while the voice button is held.

## ADB authorization: why it used to ask again and again

Three bugs combined to make the TV's "Allow USB debugging?" dialog appear over and over:

1. **Fresh connections for every operation.** Earlier builds opened a new ADB connection for the app list, each Wi-Fi/Bluetooth tap, each app launch and every now-playing poll.
2. **Unstable key.** The ADB key was the per-TV TLS pairing identity, so re-pairing a TV (or a different paired entry) generated a new RSA key that the TV had never seen.
3. **Wrong signature on reconnect.** The handshake signed the TV's 20-byte `AUTH_TOKEN` with `SHA1withRSA`, which hashes the token a second time. Android's `adbd` treats the token as the digest itself and expects `DigestInfo(SHA-1) || token` signed with PKCS#1 v1.5. Because the signature never verified, every reconnect was rejected even though the key was already authorised, so the client sent the public key again and the TV showed the approval dialog again.

The current build fixes the root cause:

1. A **dedicated persistent ADB RSA-2048 key** (`AdbIdentityStore`) is generated once, encrypted with AES-256-GCM under Android Keystore and reused for every ADB connection across launches and re-pairing.
2. **`AdbAuthSigner`** builds the exact SHA-1 `DigestInfo` with the raw token as the digest and signs it with `RSA/ECB/PKCS1Padding`. A golden-vector unit test checks a signature captured from a real Google `adb` handshake, and the app's own key was verified against the real TV: after one approval, reconnects (including after an app restart) are accepted by signature with no dialog.
3. **`AdbConnectionManager`** owns one authenticated socket per TV, serialises commands with a mutex and reuses the connection for every feature.
4. The handshake sends the public key once and waits for the TV's answer; it never re-sends the key to re-trigger the dialog. If the TV genuinely declines, the client stops and asks you to try again.
5. On a dropped connection the manager reconnects with the saved key and retries the command once.
6. State transitions, key fingerprint and errors are logged (`SmartTvRemoteAdb`) and surfaced in Settings → TV debugging bridge.

The TV still shows its normal debugging approval dialog the first time you use an ADB feature; the app does not hide or bypass it. After you choose **Always allow from this computer**, later connections present the same key and a valid signature, so the TV does not prompt again.

## Verified on a real TV

Test setup: the debug APK installed on a **Pixel 6 Pro emulator (Android 13, API 33)** paired over the LAN to a real **MOKA R10G Google TV (Android 14, Remote Service 6.9.906821247, features bitmask 639)**. Verification used the TV's own UI/audio state and `dumpsys` output via read-only adb inspection, not the app's own claims.

| Feature | Status | Evidence |
| --- | --- | --- |
| Pairing with real TV code | **Verified** | TV displayed a 6-character code; entering it in the app completed pairing, pinned the cert and connected. |
| Control TLS handshake + feature negotiation | **Verified** | Connected; Settings showed features `ping, key, ime, voice, power, volume, app_link`, handshake ~455 ms. |
| Real-time TV state | **Verified** | App showed volume matching the TV audio stream and device info `R10G / MOKA / Android 14 / 6.9.906821247`. |
| Volume up / Mute / Unmute | **Verified** | Presses in the app changed the TV's stream volume and mute state; app updated to match. |
| D-pad, OK, Back, Home | **Verified** | TV focus moved with D-pad presses, OK activated the focused item, Back dismissed a chooser, Home returned to the launcher. |
| Trackpad swipe | **Verified** | Swipe right moved TV focus from card 1 to card 2. |
| Persistence & reconnect | **Verified** | Closing/relaunching the app kept the paired TV and reconnected to the live TV. |
| ADB app list | **Verified** | Loaded 54 real launcher apps from the TV over port 5555 and launched apps from the list. |
| One persistent ADB key + shared connection | **Verified on real TV** | After one approval with "Always allow from this computer", an app restart reconnected using the saved key (`BF:E8:C0:…`), `adbd` accepted the signature (`CNXN accepted, authPrompt=false`) with no TV dialog, and the app list reused the same socket (one connect for the whole process). |
| Wi-Fi / Bluetooth shortcuts | **Verified** | Opened the TV's `NetworkActivity` and Bluetooth settings via ADB shell intents. |
| Brightness rocker + 1% steps | **TV command verified on real Android 14 TV** (app flow not yet run on a phone) | Earlier build: one Brightness Up tap changed the TV's `screen_brightness` 149 → 255 (58% → 100%). Current path runs `settings get/put system screen_brightness` over ADB; probed on the R10G: `screen_brightness` 10 → 13 (+1%, 4% → 5%) → 10 (−1%, restored), with exit 0 and the new value echoed. Steps are clamped 0–100% and queued; readout shows `--` until a real value is available. |
| Media now-playing overlay + exact seek | **Verified on emulator + real TV media data** | Shows the real title/state (`Playing · SmartTube`, `5:33 / 17:55`); the white dot rests at 00:00 with "No duration" until a real duration exists, SmartTube's duration/seek-bar bounds are read over ADB, and dragging the dot moved the TV position and re-synced the phone. No TV-screen backdrop or thumbnail is shown. |
| TV screen live view + controls | Earlier PNG-capture build **verified on real TV**; raw-capture pipeline TV side verified; new H.264 stream path **not yet verified on a real TV** | Earlier build rendered live SmartTube frames full screen, D-pad Right seeked the TV +10 s twice (64 s → 84 s), Play/Pause toggled, a swipe seeked +10 s, controls collapsed, and an HDMI input showed the honest error. Raw `exec:screencap` on the R10G returns 1920×1080 RGBA_8888 with a **16-byte header** (width, height, format, dataspace; older Android uses 12) — the parser handles both and samples straight to 960 px (unit tested); PNG fallback and black-frame notice for HDMI/AV/DRM. New fast path: `screenrecord --output-format=h264 --size 1280x720 --bit-rate 4000000 -` streamed over `exec:`, split into access units and decoded on the phone with `MediaCodec` (YUV → ARGB, ~640 px). Access-unit boundary rules and YUV conversion are unit tested; the live stream and its 3.5 s probe/fallback still need a run on the real TV. |
| Screen record (TV `screenrecord` → Movies) | **TV-side command verified on real Android 14 TV** (app flow not yet run on a phone) | 1080p failed with encoder error `-38`; `screenrecord --size 1280x720 --bit-rate 4000000` started in the background (`echo $!`), stayed alive across shell calls, exited on `kill -INT` and produced a valid `ftypmp42` MP4 (34 KB for ~3 s). App now uses 720p, checks liveness after start, pulls the MP4 over ADB sync and saves to `Movies/Smart TV Remote`; leaving Media/backgrounding stops and saves. |
| TV file manager (browse/edit/send/receive/share) | **TV-side commands verified on real Android 14 TV** (app flow not yet run on a phone) | Probe on the R10G: `stat` listing of `/sdcard` and `/sdcard/Download` parsed correctly (folders/files with sizes), a text file pushed, read with `head -c`, pulled back with `adb pull` and removed; `adb push`/`pull` exercised ADB sync. App provides listing, UTF-8 text edit (≤ 256 KB), new folder, rename, delete, phone → TV push, TV → phone pull to Downloads and FileProvider share. |
| Real TV app icons | Legacy APK pull **TV-side verified on real Android 14 TV**; new TV-side dex extractor **not yet run on a real TV** | `pm path` returned APK paths for system and updated apps (`/product/app/...`, `/data/app/.../base.apk` with world-readable permissions); the 51 MB YouTube TV APK was pulled successfully and started with a ZIP `PK` header. New fast path pushes the 3.7 KB `tv_icon_extractor.dex` helper and runs it with `app_process` so the TV renders icons into one `STVI` bundle pulled once; cached PNGs are preseeded with the app list. Bundle parser and bounds handling are unit tested. If the helper fails, the app falls back to pulling each APK and rendering on the phone; monogram fallback. |
| Media tab opening never disturbs playback | **Verified on real TV** | After a fresh app start, opening Media left the TV `PlaybackState` untouched (no pause, no ±10 s nudge); player UI is only read passively after a key press. |
| Volume/Brightness rocker haptics | **Verified on device** | Press-time send and haptic tick per step; volume changed on the real TV and each rocker step triggers a detent tick. |
| Keyboard text entry | Implemented, not yet verified end-to-end on the test TV | Needs a focused TV text field; protocol frames match captured golden vectors and unit tests. |
| Voice hold-to-talk | Implemented, not verified end-to-end on the test TV | Earlier `KEYCODE_SEARCH` probe did not trigger `remote_voice_begin` on the observed screen. Current build registers the session waiter before sending `KEYCODE_SEARCH`, replies with the TV's session id immediately, streams 8 kHz/16-bit/mono PCM in 8 KB payloads (40 ms non-blocking reads, zero-padded final payload), handles `remote_voice_end` from the TV and reports specific permission/microphone/timeout errors. Protocol frames are covered by golden-vector tests. |
| App deep links | Implemented, TV-dependent | The test TV returned `remote_error` for several tested links; the app shows the TV's error. Store fallback links and custom links are available. |
| Power key | Implemented, not exercised | Deliberately not pressed during verification to avoid powering off the test TV; wire format covered by unit tests. |
| mDNS discovery | Implemented, not verified against the real TV | The emulator's NAT does not carry mDNS to the LAN; the app's subnet scan ran and reported `10.0.2.0/24` with no TV. Manual IP was used for the real pairing. |
| Subnet scan | Verified on emulator network | Scanned `10.0.2.0/24` on port 6467 and reported the honest "nothing answered" result. |
| Cast phone | **Verified on emulator** (earlier build); new settings-resolution fallback implemented | Tries `CAST_SETTINGS` then `WIFI_DISPLAY_SETTINGS` and only reports success when a real screen opened; otherwise guides to Quick Settings → Cast / Screen cast. The app never fakes casting. |
| IR Remote (Tata Play / Tata Sky HD) | Encoder verified; layout & blink verified with a preview emitter; real IR hardware not yet tested | Exact mode shows the supplied remote photo, with its white background removed and its original 824 × 1464 canvas ratio kept, scaled so the visible remote's length fits the screen height below a top gap equal to the Redmi Note 11S bottom bezel (~6.5 mm) and runs flush to the bottom edge, centred horizontally, with corner Back/Settings buttons, verified 35-key hit map, honest unavailable TV power/AV notice, LED blink, Keys list, Settings mode switch and honest no-emitter fallback. Waveforms match public Tata Sky LIRC values and raw Tata Sky HD remote captures (unit tests); a real emission on a Redmi Note 11S + Tata Play HD box still has to be tested. |
| Themes, Settings, Apps screens | Verified on emulator | Light/dark/system switch, switches, paired-TV management, diagnostics and capabilities cards render and work. |

Unsupported or limited (and surfaced honestly in the UI/Settings):

- Waking a TV that is fully powered off, or volume control while it is in deep standby.
- Now-playing title/position/duration in the Remote Service protocol itself (the Media strip relies on opt-in ADB and shows only fields the TV actually reports; a progress bar appears only when both position and duration are published).
- In-app casting/mirroring or a real pointer/cursor: the Remote Service has no screen-sharing message. **Cast phone** hands mirroring to the phone's own cast picker, and **TV screen** can only show what the TV lets `screenrecord`/`screencap` read (protected video and HDMI inputs stay hidden).
- Video or audio cover thumbnails for the TV's playing media: the Remote Service has no now-playing or artwork messages, Android TV's media-session dump exposes no artwork, and SmartTube's app-private cache is unreadable without root, so the Media tab deliberately shows no thumbnail instead of a fabricated image (the separate, explicitly opened TV screen preview is a real capture, not a thumbnail).
- QR-code pairing for third-party clients (the Remote Service only offers the 6-character code flow).
- Client-initiated keep-alive pings (real TVs answer them with `remote_error` and close the socket - the app never sends them).
- Listing installed apps or opening TV settings without enabling developer debugging (ADB) on the TV.

## Build

Requirements:

- JDK 17 (the build fails on JDK 8; set `JAVA_HOME` to JDK 17)
- Android SDK with Platform 34 and Build-Tools (set `ANDROID_HOME` or `local.properties` `sdk.dir`)
- Gradle wrapper included (Gradle 8.4, AGP 8.1.4, Kotlin 1.9.22, Compose compiler 1.5.8)

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat :app:testDebugUnitTest    # 180 JVM unit tests
.\gradlew.bat :app:assembleRelease      # app/build/outputs/apk/release/app-release-unsigned.apk
```

- `minSdk 26` (Android 8.0), `targetSdk 34`, `compileSdk 34`.
- The debug build uses application id `com.smarttvremote.app.debug`; release uses `com.smarttvremote.app`.
- The release build enables R8 minification and resource shrinking and is unsigned; sign it with your own keystore before installing. For personal sideloading, the debug APK is ready to install as-is.
- A ready-to-install debug APK is included at [`dist/smart-tv-remote-debug.apk`](dist/smart-tv-remote-debug.apk).

Install on a phone:

```bash
adb install -r dist/smart-tv-remote-debug.apk
```

## Tests

`.\gradlew.bat :app:testDebugUnitTest` runs 180 JVM tests (24 suites):

- **Wire codec** (`ProtoWireTest`): varints across boundaries, canonical field encodings, unknown fields (fixed32/fixed64), malformed/truncated payload rejection, framing.
- **Protocol golden vectors** (`ProtocolVectorsTest`): pairing request/options/configuration/secret frames, pairing hash vector (including check-byte validation), remote configure/set-active/ping/key/text/app-link/voice frames captured from a real TV, and decoding of real TV messages (configure, set-active, start, ping, volume level, IME key inject, IME show/batch edit, voice begin, remote error, unknown fields).
- **Client identity** (`ClientIdentityTest`): RSA-2048 self-signed certificate parses/verifies, subject/SAN sanitisation, key/cert codec round-trip and corruption handling.
- **ADB public key** (`AdbPublicKeyTest`): 524-byte `RSAPublicKey` struct layout, Montgomery values, comment sanitisation, MD5 fingerprint matching the TV's `last_key_received`.
- **ADB challenge signature** (`AdbAuthSignerTest`): the token goes into the SHA-1 `DigestInfo` unhashed (not double-hashed), a signature captured from a real Google `adb` handshake decrypts to the expected block, and freshly signed tokens verify with the public key.
- **Transport** (`FrameReaderTest`): varint-length framing across arbitrary read chunk sizes, truncation, oversized frames.
- **Subnet scan math** (`SubnetMathTest`): /24, wider-than-/24 clamping, /25, /30, /31, /32, network-address input.
- **Persistence & catalog** (`DeviceJsonTest`, `AppCatalogTest`): JSON round-trip, corrupt/missing field handling, list cap, theme wire values, catalog completeness and link formats.
- **TV apps & now-playing parsers** (`TvAppsTest`, `TvNowPlayingTest`): launcher query parsing, label heuristics, media-session dump parsing (VLC/SmartTube samples, playing/paused/stopped, multi-session preference, missing duration, unicode/commas in titles).
- **Quality score** (`QualityScoreTest`): handshake thresholds, reconnect/failure penalties, caps, grade labels.
- **Tata Play IR** (`TataPlayRc6Test`): all 40 keys' function codes, RC6 mode 6A 25-bit frame layout, LIRC wire-value inversion, waveform round-trip for every key, trailing idle gap, and exact half-bit matches against raw Tata Sky HD remote captures.
- **Raw screencap parsing** (`RawScreencapTest`): 12-byte (Android 9−) and 16-byte (Android 10+, dataspace word) headers decode from the correct pixel offset, RGBA/RGBX/RGB565 channel expansion, nearest-neighbour down-scaling to preview width, and rejection of truncated/unsupported frames.
- **H.264 stream parsing** (`H264AccessUnitParserTest`): Annex B start codes split across chunks, 3- and 4-byte start codes, access-unit boundaries on AUD/SPS/PPS and on a first-macroblock slice, multi-slice pictures, flush behaviour and trailing-zero trimming.
- **YUV → ARGB preview conversion** (`YuvFrameConverterTest`): limited-range white/black, red/blue chroma, row strides, semi-planar `pixelStride = 2`, aspect-preserving downscale to 640 px and invalid-input rejection.
- **TV icon bundle** (`TvIconBundleTest`): multi-record `STVI` bundle parsing, wrong-magic rejection, PNG-signature validation, skipping bad records and stopping cleanly at a truncated tail.
- **TV file manager rules** (`TvFilesTest`): shell quoting, `/sdcard` path normalisation and traversal rejection, name validation, folder/delete guards, `stat` listing parser (folders first, markers for missing/denied folders), UTF-8 text decoding rejects binary/invalid/oversized files, size formatting, `pm path` APK path parsing and file-name sanitising.
- **Exact IR remote** (`TataPlayExactRemoteTest`, `IrRemoteModeTest`): unique non-overlapping hit regions inside the supplied 824 × 1464 HD photo cutout (white background removed, original canvas ratio kept), every button mapped either to a verified key (35) or an honest explanation (TV power, AV), LED position above AV clear of all keys, original-aspect placement where the visible remote's length fits the screen height below a top bezel clearance and stays flush to the bottom and centred horizontally (drawn at its exact placement so the wider photo is not clamped or re-centred by layout), width clamp on ultra-narrow viewports, and persisted Exact/Keys mode defaults.
- **IR channel shortcuts** (`IrChannelsTest`): 1–4 digit number and name validation, digit-only/whitespace sanitising, ordered digit-to-Tata-Play-key mapping (including digits 0–9), tuning sequence ending in OK, JSON round-trip and corrupt-storage fallback, duplicate/invalid entry filtering, name truncation and list cap.

## Project structure

```
app/src/main/java/com/smarttvremote/app/
  protocol/    Hand-rolled protobuf wire codec + pairing/remote message codecs
  security/    Client RSA key + X.509 cert generation, codec, Keystore AES-GCM sealing,
               per-TV TLS identity vault, persistent dedicated ADB identity store
  network/     Framed TLS sockets, cert pinning, pairing client, remote client, NSD discovery,
               subnet scanner, ADB client + AdbAuthSigner, shared AdbConnectionManager, diagnostics logging
  data/        Paired device model + DataStore repository + JSON codec + app catalog
               + TV app/now-playing parsers + TV file helpers + raw screencap parser
               + H.264 access-unit parser + YUV frame converter + icon bundle parser
  connection/  ConnectionManager (lifecycle, reconnect, commands, voice, metrics), models,
               quality score, TvAppsManager (+ icon cache + TV-side icon helper), TvNowPlayingManager,
               TvBrightnessManager, TvScreenViewer (+ H.264 MediaCodec decoder), TvScreenRecorder, TvFileManager
  ir/          Tata Play / Tata Sky HD RC6 encoder, key codes, ConsumerIrManager
               transmitter, local IR remote controller, exact remote photo
               hotspot map + full-length centred placement, and the supplied remote photo
  di/          AppContainer wiring
  ui/          Compose screens (Home, Pairing, Remote/Trackpad/Media, IR remote,
               Apps, TV files, Settings), keyboard dialog, Lucide stroke icons,
               ViewModel, theme
  MainActivity.kt / RemoteApp.kt
app/src/test/  JVM unit tests (see above)
docs/          Protocol notes, feature-support matrix, screenshots
tools/         tv-icon-extractor/TvIconExtractor.java (source for app/src/main/assets/tv_icon_extractor.dex)
dist/          Ready-to-install debug APK
licenses/      SIL OFL 1.1 texts for the bundled Inter and Manrope fonts
```

## Documentation

- [Protocol notes](docs/PROTOCOL.md) - ports, pairing, remote handshake, message field map, key direction model, voice, ADB bridge, quirks discovered on real hardware.
- [Feature support & limits](docs/FEATURE_SUPPORT.md) - per-feature behaviour, verification status and protocol limits.

## Privacy & security summary

- Keys: per-TV RSA-2048 keypair generated on the phone for TLS pairing; a separate persistent RSA-2048 keypair for the ADB debugging bridge. Private keys are encrypted at rest with AES-256-GCM under an Android Keystore key; stored only in app-private storage; never leave the phone except as TLS client authentication or the ADB public key/signature.
- TV trust: first pairing accepts the TV's self-signed certificate (that is how the protocol works), then pins its SHA-256 fingerprint for every later connection. A changed certificate is reported as `Certificate changed` and the connection is refused.
- Transport: TLS 1.2/1.3 with the client certificate; hostname verification is disabled because Android TV presents a self-signed certificate without a matching hostname, and pinning replaces it.
- Network: local network only; no cleartext traffic (`usesCleartextTraffic=false`), no analytics, no ads, no accounts, backup disabled.
- Microphone: opened only while the hold-to-talk button is pressed and immediately released.
- IR blaster: `TRANSMIT_IR` is a normal install-time permission; raw RC6 patterns are emitted only when you tap a key on the IR Remote screen, using the phone's own IR LED.
- ADB: only used for opt-in features (app list, launch, Wi-Fi/Bluetooth shortcuts, now-playing). Uses the same local network and the TV's own debugging authorization; no shell commands run until you trigger a feature and approve the TV's prompt.

## Credits

- Protocol behaviour follows AOSP's `google-tv-pairing-protocol` and `remotemessage.proto` definitions and was cross-checked against real MOKA R10G / Google TV traffic and the open-source `androidtv-remote` / Home Assistant Android TV Remote integration conventions.
- Inter font by Rasmus Andersson, licensed under the SIL Open Font License 1.1 (`licenses/OFL-Inter.txt`).
- Manrope font (legacy resource) by Mikhail Sharanda, licensed under the SIL Open Font License 1.1 (`licenses/OFL-Manrope.txt`).
