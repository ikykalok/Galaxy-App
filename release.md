# Galaxy v1.0.6

## What's New
- **Global Theme Engine Fixed:** All 8 theme modes (**Light** default on fresh install, **NOTHING**, **NOTHING LIGHT**, **Follow system**, **Dark**, **AMOLED**, **Monochrome**, **Monochrome OLED**) and the **Dynamic** colour palette toggle now apply instantaneously across every screen in Galaxy with crisp contrast and dynamic system status/navigation bars.
- **Global App Font Fixed:** Selecting any preset font (**System Default**, **Google Sans**, **Sans Flex**, **Outfit**, **Plus Jakarta Sans**) or importing a custom `.ttf` / `.otf` font now updates typography live across the entire app without restarting.
- **App Icon Picker Improvements:**
  - Protected all 60 icon preview drawables from R8 resource shrinking (`res/raw/keep.xml`) and switched to crisp uncropped bitmap rendering.
  - Added a **Default** pill badge on the official Galaxy icon row.
  - Added a clean **Change App Icon?** confirmation dialog with icon preview and **Cancel** / **OK** buttons before switching launcher icons.

## Installation & Update Notes
- Permanently signed with the official Galaxy release keystore — install directly over previous Galaxy versions without uninstalling.
- Built for `arm64-v8a` Android devices (`com.ikykalok.Galaxy`).
