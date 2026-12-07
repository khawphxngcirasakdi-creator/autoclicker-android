# AutoClick Pro (Android)

A floating auto clicker for Android with a built-in **crystal / pull counter**. Kotlin, no third-party dependencies.

## Features

- Floating control panel (draggable) + a draggable red **target marker**: drop it anywhere, press ▶ to tap that spot repeatedly
- Interval in ms with random **jitter** (±%), tap duration, optional stop-after-N-taps
- **Auto-detect crystals** (Android 11+): put the yellow box where the reward appears; each time green / purple / red shows up it is counted once and stones are deducted
- **Auto-collect**: if the game freezes on the reward, a cyan **C** marker is tapped right after a crystal is detected (clicking pauses, taps C, then resumes). Default wait before the collect tap is 9000 ms (for a ~9 s reward animation); delays are configurable; toggle with ✋ on the panel
- **Crystal counter** on the panel: tap **G / P / R** for green / purple / red per pull; stones spent are calculated automatically (default 2 per pull); undo button
- Works over any app via an Accessibility Service (`dispatchGesture`), no root needed
- Settings and tally are saved on the device

## Build

**Android Studio:** open the folder, let Gradle sync, press Run.

**GitHub Actions:** push to `main`; the *Build APK* workflow builds the APK and publishes it as a release. Download link: `https://github.com/<you>/autoclicker-android/releases/latest/download/AutoClickPro.apk`

## Use

1. Install the APK, open the app, tap **Enable accessibility service** and turn on *AutoClick Pro*.
   On Android 13+ for sideloaded apps: *Settings → Apps → AutoClick Pro → ⋮ → Allow restricted settings*, then enable the service.
2. Set your interval etc., tap **Show floating panel**, switch to your game.
3. Drag the white **+** to the target spot, press **▶ Start**. Press **■ Stop** to stop.
4. Drag the yellow box over the area where the crystal shows after a pull (resize with its corner), press **👁 Detect**. The panel shows live percentages of each colour it sees. Tap G / P / R yourself to correct a miss, ↩ to undo.

### Auto-collect
Drag the cyan **C** onto the button/area you tap to dismiss or collect the reward. Flow: detect crystal → count → wait *Delay before collect tap* → tap C → wait *Wait after collect tap* → resume clicking. Needs 👁 Detect ON. Turn off with ✋ Collect.

### Tuning detection
- Keep the box free of other green / purple / red UI, and don't put the floating panel over it.
- If it misses crystals, lower *Auto-detect sensitivity* in the app; if it over-counts, raise it.
- A crystal is counted when its colour appears after the box was empty/different. If the same colour stays on screen across two pulls it counts once.
- Colour ranges are in `ClickService.classify()` (hue ranges) if your game's colours differ.

## Limits

- Android 7.0+ (API 24) for clicking; auto-detect needs Android 11+ (screenshots via the accessibility service). Screens that block screenshots (secure windows) can't be read.
-  Minimum interval is 30 ms.
- iOS does not allow apps to tap other apps, so there is no iOS version.
- Many online games forbid automation; check the rules and use at your own risk.

## License

MIT

---

## ภาษาไทย

ออโต้คลิกลอยหน้าจอสำหรับ Android พร้อมตัวนับคริสตัลเขียว/ม่วง/แดง และคำนวณหินที่เสีย (2 ต่อการสุ่ม)
วิธีใช้: ติดตั้ง → เปิด Accessibility Service → กด Show floating panel → ลากเครื่องหมาย + สีขาวไปจุดที่ต้องการ → กด ▶ Start
ลากกรอบสีเหลืองไปครอบจุดที่คริสตัลโผล่หลังสุ่ม แล้วกด 👁 Detect (Android 11+) แอพจะนับสีเขียว/ม่วง/แดงให้เอง หรือแตะ G / P / R เพื่อแก้ไขเอง ถ้าเกมค้างรอกดเก็บรางวัล ให้ลาก C สีฟ้าไปวางจุดที่กดเก็บ แอพจะหยุดกด → กด C → แล้วกดต่อให้เอง
