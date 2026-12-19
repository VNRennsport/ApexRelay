# ApexRelay
A GPT-6.3 Astra vibe-coded application for Windows 10/11 and Android 8+ that converts sim racing games (Assetto Corsa, Le Mans Ultimate, rFactor 2 currently supported) force feedback info into smartphone vibrations while also providing a driving interface, just like if you're playing a mobile racing game.

## Important note
I'm not an actual developer and this is not a serious project, I only made this to satisfy a need that I want which existing apps that does a similar purpose does not fulfill. I am sharing it here so anyone else can try out my solution. Once I feel like this project is satisfactory (or my AI credits dry up), development will stop. Files are also available on my public NAS shared files site [here](https://estenba-server.tail0cd9e1.ts.net/shared/ApexRelay/).

Below here is entirely from GPT-6.3 Astra creating the README.md file, so bear with me.

## Choose one Windows version

| Version | How to use it | Removal |
| --- | --- | --- |
| Installed | Run **ApexRelay-Setup.exe**. Open **Apex Relay Bridge** from Start. A desktop shortcut is optional. | Use Windows Settings → Apps → Installed apps → Apex Relay Bridge → Uninstall. |
| Portable | Extract **ApexRelay-Portable.zip** and double-click **ApexBridge.exe**. In the full kit, use **Windows → Portable**. | Close the app and delete the extracted folder. |

The two versions use the same executable. The installer places the program under the current user’s `%LOCALAPPDATA%\Programs\Apex Relay Bridge` folder. Both executables are unsigned, so Windows may show an unknown publisher warning. Review the included checksums and source before installing. The vJoy driver is a separate installation.

## Start the bridge

1. Open Apex Relay on the phone and Apex Relay Bridge on Windows, in either order.
2. Connect a USB data cable and turn on **USB tethering** in Android settings. Leave **USB tethering (auto)** selected in the bridge.
3. When Windows detects one supported tether, the bridge starts automatically. The default mode is **Drive with vJoy**, device 1. When Android shows **USB connected**, tap **Start Playing**. No PIN or address is needed.
4. Check the controls and vibration before starting a race. Leave the bridge running. You can minimize its window.

Pause the game before stopping the bridge. To change modes, click **Stop bridge**, choose your settings and click **Start bridge**. This also works if the driver is missing and you want to try **Link test**. If you stop the bridge yourself, it stays stopped until you start it again or reopen it.

| Bridge mode | When to use it |
| --- | --- |
| **Drive with vJoy** | Send steering, throttle, brake and four buttons to vJoy while receiving game forces. Requires a configured vJoy driver. |
| **Feedback only** | Keep an existing wheel or gamepad. The phone receives game forces via shared memory. |
| **Link test** | Generate vibration from steering, pedals and buttons. Try this first without a driver or a game. |

**Live inputs** shows steering direction and percentage, separate throttle and brake levels, and the state of both shift buttons, clutch and handbrake. The address and Hz beside the heading identify the connected phone and the number of input packets received per second. The blue meter shows outgoing vibration intensity before Android’s gain setting. Waiting for a game is normal until a supported sim supplies force data.

Use **F1** to open the setup guide, **Esc** to return, **F5** to rescan adapters while stopped and **Tab** plus **Enter** to operate the controls. The setup guide also opens Game Controllers and links to vJoy releases. Settings apply for the current session. Both editions start fresh each time.

## Reconnecting during a drive

Pause the game on your PC. In **Full screen**, use Android **Back** to see the connection steps. In **Dashboard**, tap **Link Setup** in the top right, or press **Back** for the same help.

1. Check the cable and re-enable **USB tethering**. Android may turn it off when you unplug the phone.
2. Keep the app open on the phone. The bridge watches for the returning USB adapter and pairs again even if the IP addresses change. If you deliberately stopped the bridge, click **Start bridge**.
3. If you chose **Disconnect** on the phone, automatic pairing stays off for this session. Tap **Link setup → Auto USB** to resume. When it is already enabled, **Retry USB** starts a fresh search.
4. Once the warning clears, tap **Start Playing** if you are on Home. Check the controls before resuming the game.

The warning uses the PC’s replies, including those with zero vibration. It appears after about 180 ms without a valid reply during play. On returning from another app, Apex Relay allows one second for the connection to come back. Offline practice, initial pairing and a deliberate **Disconnect** leave the warning off.

## First run on Android

1. Install **ApexRelay.apk** on an Android 8.0 or newer phone. This is a locally signed, sideloaded test build. If Android asks, allow installation for the file manager you trust for this install. You can turn the permission off afterwards. The app requests network access and vibration only.
2. Open the installed or portable bridge on your PC. Choose **Link test** if you haven’t configured vJoy.
3. Connect a **USB data cable**. On the phone, open Settings, search for **USB tethering**, and enable it. The location varies by manufacturer. USB debugging, ADB and Bluetooth are unnecessary. Some phones or carriers require mobile data. Tethering can also route Windows internet traffic through the phone, so watch your data plan.
4. Use **USB tethering (auto)** in the bridge. If Windows Firewall asks, allow the app only on the trusted tether network. Keep UDP 40193 local to that network. If you see **Check setup**, correct the driver settings or select **Link test**, then click **Start bridge**.
5. Hold your phone in landscape with Apex Relay open. Wait for **USB connected**. If connection fails, follow **Manual pairing** below.
6. Hold both ends of the phone level. Tap **Start Playing**. The dark navy screen is ready. Lower the right edge and check for a white strip on the right. Swipe up or down on the right half for throttle and on the left for brake. The bridge displays your inputs. **Link test** produces simulated vibration as you move. Use Android **Back** to return home. **Settings → Vibration → Test vibration** checks the motor even without a connection.

## Manual pairing

Use this for trusted Wi-Fi, an unrecognized USB adapter, multiple tether adapters or an older app. On Windows, click **Stop bridge** if needed. In **Network adapter**, choose the specific entry marked **PIN** by its IPv4 address, then click **Start bridge**. On Android, open **Link setup → Use PIN**. Enter the six-digit PIN and PC address and tap **Connect**. A new manual session gets a new PIN. If you already see the fields, enter the new values directly.

To return to automatic pairing, select **USB tethering (auto)** in Windows and **Auto USB** on your phone. Open only the trusted bridge and phone app you want to connect.

## Drive a game

1. Install the [signed vJoy release for Windows 10/11](https://github.com/BrunnerInnovation/vJoy/releases/tag/v2.2.2.0) from its publisher. The bridge was built against the vJoy 2.2.2.0 interface. The driver is a separate third-party install. Use the default installation location. If Windows security blocks a driver, leave the protections in place and use Feedback only or Link test.
2. In **Configure vJoy** enable device **1**, X, Y and Z, and at least four buttons. Enable force feedback with constant force if offered. Apply the configuration, then close other vJoy feeder apps.
3. Check that **Drive with vJoy** is running with the matching device number before launching the game. Once connected, tap **Start Playing**. Open **Setup guide → Game Controllers** on Windows to check your vJoy device properties.
4. Start the sim. Choose its wheel or DirectInput controller mode and bind each control individually. Sweep through the full travel during calibration. Reverse an individual pedal in the game if it reads 100% at rest. Enable force feedback in the game and choose the relevant device if offered. Disable any extra game steering filter initially, then tune to taste.

| Windows binding | Full screen | Dashboard |
| --- | --- | --- |
| X · Steering | Tilt the phone. In Touch mode, drag horizontally. | Tilt the phone. In Touch mode, drag the dial. |
| Y · Throttle | Swipe on the right half | Slide the right pedal up |
| Z · Brake | Swipe on the left half | Slide the left pedal up |
| Buttons 1 / 2 · Shift down / up | Tap left / right | Press Shift − / Shift + |
| Buttons 3 / 4 · Clutch / handbrake | Use Dashboard for these controls | Hold the corresponding button |

## Full-screen controls

Start a swipe anywhere on the relevant half. Both pedals accept **up or down** by default. The farther your thumb travels vertically from its starting point, the more pedal you apply. Slide back toward that point to ease off. Lift to release. You can work both pedals at once. Crossing the middle keeps your finger on the pedal where it started.

- **Settings → Pedals** lets you choose **Both ways**, **Down only** or **Up only** separately for throttle and brake. The shared full-travel distance is adjustable from 1 to 60 mm. At the default 20 mm, a 10 mm swipe gives 50%. If reaching 100% is awkward, shorten the distance. Measurements depend on the display density Android reports.
- **Settings → Taps** controls gear shifts. By default a tap stays within 0.5 mm of its start and ends within 250 ms. Adjust movement from 0.1 to 5 mm and duration from 50 to 1000 ms. The movement threshold is capped at half the pedal travel. A swipe cancels the shift even if your thumb returns to its starting point. You can disable tap shifting.
- **Read the screen** by color. Navy means neutral. Green shows throttle and red shows braking. A yellow line marks the pedal level and fills the lower area at 100%. When both pedals are active, their colors appear on their own sides. A white strip grows on the side you turn toward.
- **Android Back** releases inputs and returns home. With gesture navigation, reveal the system bars first if needed. You can try the controls offline. Use the Dashboard or the Windows bridge window to check connection and force levels during a run.

## Steering and grip

- **Full lock per side** is the angle from center for full steering in one direction. Use the slider or − and + to select any whole degree from 1° to 180°, followed by 270°, 360°, 540°, 720°, 900° and 1080°. The dead zone automatically stays below the selected lock. A larger number gives less steering for the same tilt. Use large values to reduce sensitivity. You may no longer reach full steering with a comfortable tilt. Avoid twisting the USB cable to reach a preset.
- **Gyro + accel** uses Android’s game rotation vector for fast steering updates. If that sensor is missing or does not start, the app combines raw gyroscope readings with accelerometer data when available. **Accel only** filters accelerometer motion. **Touch** works without motion sensors and returns to center on release. In Full screen, drag horizontally about 25 mm for full touch steering and use another finger for pedals.
- **Zero position → Auto** adapts to the way you hold the phone near center. Start with the ends level. Turn it like a wheel when the screen faces you. When the screen faces up, lower one side to steer toward it. Spinning a flat phone on a table does not tilt it. You can also select **Facing you** or **Screen up**. Dashboard retains **Recenter** for an intentional offset during a session.
- Choose the landscape direction that keeps the cable clear before tapping **Start Playing**. The display stays fixed as you steer. Adjust **Invert steering** or **Dead zone** if needed.

Opening a panel on the phone or backgrounding the Android app releases the controls. Loss of input packets causes a neutral joystick report after 200 ms while the bridge is running. The app also stops repeating controls if its interface freezes. Pause the game before disconnecting or closing the bridge. A stopped process or a disconnected driver cannot send a neutral report.

## Feel the game

The bridge reads game-provided force samples through read-only Windows shared memory. Only one source is used at a time. A changing force produces a short, strong vibration. A sustained steering load gives a lower, continuous rumble. A phone cannot apply directional torque. Phones without amplitude control use timed pulses. Dashboard shows incoming intensity and the time from sending a control sample to its echo, including scheduling. The vibration slider changes the motor response.

| Game or mode | Signal | Setup |
| --- | --- | --- |
| Assetto Corsa (original) | Physics `finalFF` | Built-in. Enter a live driving session. |
| Le Mans Ultimate | Native `LMU_Data` generic `FFBTorque` | Use a build with the built-in shared memory interface. Enter the car. No rF2 plugin is used for LMU. |
| rFactor 2 | `$rFactor2SMMP_ForceFeedback$` / `mForceValue` | Install the [rFactor 2 Shared Memory Map Plugin](https://github.com/TheIronWolfModding/rF2SharedMemoryMapPlugin#download). With the game closed, follow its instructions for the 64-bit DLL in `Bin64\Plugins`. Enable the plugin in-game and restart. Keep the ForceFeedback buffer subscribed. |
| Other DirectInput games | Repeated vJoy constant-force reports | Select vJoy as the feedback device and enable constant force. Support varies by game. Spring, periodic effects and XInput-only rumble are unsupported. |
| Feedback only | Game shared memory only | Keeps your existing wheel or gamepad in control. No vJoy install required. |
| Link test | Simulated force from your inputs | Checks the phone, connection and motor without a game or driver. |

On Dashboard, **Waiting for FFB** means the link is up but the bridge has no fresh signal. Drive over a kerb in practice and watch for the source name. A source can produce zeros in menus, with FFB disabled, or if the sim does not detect a capable device. rFactor 2 has no per-force update counter, so an unchanging value times out after 350 ms. For its plugin, bit 16 of `UnsubscribedBuffersMask` in `CustomPluginVariables.json` must be clear. Keep any other flags you use. Different game releases may change shared-memory layouts. The current readers use normalized force and clamp at ±1.

## Connection help

- **No pairing** — Check that both apps are on 0.4.0 and that Android USB tethering is on. Try **Link setup → Retry USB**. If the phone stays on **Waiting for USB** or the bridge shows no address, try manual pairing. Allow local network access if Android asks. The bridge binds one Windows adapter on UDP 40193. Check that a VPN or firewall is not blocking local traffic. Scope any firewall exception to this app, UDP port and tether subnet. Do not disable the firewall.
- **No USB adapter** — Use a data-capable cable. Toggle tethering and check Windows Network Connections for the new adapter. Some Android builds do not route app traffic to tethered clients. A trusted local Wi-Fi network is an optional manual fallback. Bluetooth has no dedicated mode.
- **No vibration** — Tap Start Playing, check vibration gain and Android vibration settings, then try Test vibration and Link test separately. Check that your game sends FFB and the correct source is displayed. If the game produces zero shared-memory force, you can try `-source vjoy` with an FFB-capable vJoy installation.
- **No steering** — Check the vJoy axes using `joy.cpl`. Select the wheel input preset and rebind manually. Steam Input may need to be disabled for that title. XInput-only games cannot see a DirectInput joystick.
- **Security and privacy** — No server or account is required during play. No telemetry is stored. Automatic pairing trusts the physically connected device. It uses fresh session keys without verifying a persistent device identity. Connect only to a PC and phone you trust. Manual mode uses a short six-digit PIN. Both modes authenticate packets and leave the telemetry unencrypted. Avoid shared or public networks.

## Advanced Windows options

The window also accepts the previous command-line options. Close the running bridge first. Run one command from the folder containing ApexBridge.exe. With no arguments, the bridge waits for USB tethering. The -ip option explicitly selects manual PIN pairing. Other options preselect settings and start the session when the adapter is available. Replace the sample address with the PC adapter address. Automatic source choice checks AC, LMU, rF2 and finally vJoy. Close unused sims or select an explicit source.

```powershell
.\ApexBridge.exe -ip 192.168.42.101 -device 1
.\ApexBridge.exe -source ac
.\ApexBridge.exe -source lmu
.\ApexBridge.exe -source rf2
.\ApexBridge.exe -source vjoy
.\ApexBridge.exe -source demo
.\ApexBridge.exe -haptics-only
.\ApexBridge.exe -dll "C:\Program Files\vJoy\x64\vJoyInterface.dll"
```

## Build and test from source

Open the **android** folder in Android Studio with JDK 17 or 21, Android SDK 35 and build tools 35.0.0. Gradle wrapper 8.11.1 is included. From that folder on Windows run `gradlew.bat assembleDebug testDebugUnitTest`. On macOS or Linux run `./gradlew assembleDebug testDebugUnitTest`. The development APK is in `app/build/outputs/apk/debug/`. Use your own signing key for distribution. Android requires uninstalling this prototype to install an APK signed with a different key. That removes saved preferences.

From **bridge** on Windows x64 with Go 1.23 or newer, run `go test ./...` and `go build -trimpath -ldflags="-H=windowsgui -s -w" -o ApexBridge.exe .`. For the portable ZIP and setup wizard, use **Build.ps1** in PowerShell with NSIS 3.11 or newer and its amd64-unicode target. Supply the path to makensis.exe with `-MakeNSIS` if it is outside PATH. The included .syso provides the icon, manifest and version resource. Regenerate it from **bridge/packaging** using `x86_64-w64-mingw32-windres --preprocessor=cpp --preprocessor-arg=-P -O coff -i bridge.rc -o ../resources_windows_amd64.syso` with MinGW binutils on Linux.

For a Linux cross-build, prefix the Go build above with `GOOS=windows GOARCH=amd64 CGO_ENABLED=0`. Use `APEX_INTEGRATION=1 go test -race -count=1 ./...` from **bridge** with a JDK to test real Java-to-Go packet exchange on the IPv4 loopback network, including a reconnect with changed addresses.

### Implementation notes

- The Android client requests motion samples at 100 Hz while driving, unwraps rotation through ±180° before smoothing and publishes input every 10 ms when paired. Tether discovery uses unicast messages to the adapter gateway. A manual IP sends a signed hello. The bridge samples force on a 4 ms ticker and returns peaks about every 20 ms. These are scheduling targets. Actual behavior depends on the phone, Windows and game.
- In automatic mode, Windows checks for a tether driver with a private, on-link IPv4 gateway. It sends a 77-byte AR2U offer only to that address. Android binds to a recognized private USB interface (including rndis0, usb0 and ncm0) and replies to an on-link PC with AR2R. Both messages carry the session nonce and a fresh uncompressed P-256 public point. The session key is HMAC-SHA256 of the two complete messages in order, keyed by the ECDH shared secret. Android waits for a valid signed beacon before sending inputs. Windows accepts automatic inputs only from the USB gateway on UDP 40193. There is no fallback to PIN-free LAN discovery.
- The 40-byte UDP protocol uses big-endian integers. Each frame contains AR1 and a type byte, a 64-bit session nonce, a 32-bit sequence, eight payload bytes and the first 16 bytes of HMAC-SHA256 keyed by the session key or, in manual mode, the ASCII PIN. H means hello, B means beacon, I means input, F means feedback. Input contains signed steering, unsigned gas, unsigned brake and a button mask, each 16 bits. Feedback contains a 32-bit echoed input sequence, intensity, source, flags and one reserved byte. The PC rotates the nonce on timeout.
- Windows previews use the bridge renderer and sample telemetry. The Android views use Robolectric. The Windows bridge, installation and removal were checked under Wine. Automatic pairing, reconnection and force data were tested with simulated adapters and game input. The new pairing flow still needs a check on a physical tether with Windows and Android.
- Interface references include [AC Physics](https://github.com/mdjarv/assettocorsasharedmemory/blob/master/Physics.cs), [LMU data](https://github.com/TinyPedal/pyLMUSharedMemory/blob/master/lmu_data.py), the LMU game folder `Support\SharedMemoryInterface`, the [rF2 plugin](https://github.com/TheIronWolfModding/rF2SharedMemoryMapPlugin) and the [vJoy SDK](https://github.com/BrunnerInnovation/vJoy/releases/tag/v2.2.2.0). These third-party products are not bundled. Barlow typefaces are included under the SIL Open Font License. See the accompanying license files.
