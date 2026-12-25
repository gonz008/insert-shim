# Insert Shim

A cartridge-insert animation for Android retro handhelds. When RetroArch (or DuckStation) starts a game, Insert Shim covers the screen, plays a short animation of the game going into its console (cartridge, card or disc, with the game's logo or box art on the label and a "clunk"), and fades into the game while the emulator loads underneath. Going back to a game that's already running skips the animation.

Made for the **Cocoon** launcher on a Retroid Pocket, but it watches the emulator rather than the launcher, so it can work with others (see *Daijishō* below).

- Systems: NES, SNES, Game Boy, Game Boy Color, Game Boy Advance, Genesis / Mega Drive, Master System, Game Gear, Neo Geo, N64, DS, PlayStation, Dreamcast, PICO-8.
- All console and handheld drawings are original. No logos or trademarks are drawn.
- **Root is recommended, not required.** See *Root or no root*.

## Install

1. In **Obtainium**: *Add App* → paste this repository's URL (`https://github.com/gonz008/insert-shim`) → Add. Obtainium installs the latest release and keeps it updated. (Or download the APK from *Releases* and open it.)
2. Open **Insert Shim** and allow **All files access** when asked. It needs it to see which game file was opened and to read box art.
3. The first time it opens, it looks for your ROM folders and artwork folders on internal storage and the SD card and shows what it found. Fix anything wrong in **Settings** (below).
4. Press **Turn on**.
   - **Rooted:** tap **Grant** in Magisk's prompt. Done.
   - **Not rooted:** it opens Android's **Accessibility** settings. Choose **Insert Shim** (it may be under *Downloaded apps* or *Installed apps*) and switch it on. If it's greyed out ("Restricted setting"), go to **Settings → Apps → Insert Shim → ⋮ (top right) → Allow restricted settings**, then try again. This is an Android 13+ rule for apps not installed from a store.
5. In **Cocoon**, leave each system's default player as **RetroArch** (for example *RetroArch · Snes9x* for SNES). Insert Shim notices RetroArch starting by itself.
6. Launch a game. The status line shows the mode, and the **detection log** shows what was recognised (system, game, art).

Try the **Preview** buttons to see each system's animation without launching anything.

## Root or no root

| | Root | No root |
|---|---|---|
| How it notices a game starting | The system log (instant) | Android accessibility window events |
| When the cover goes up | Before RetroArch draws anything | A moment after RetroArch's window appears, so its white start screen can flash briefly |
| New game vs. returning to a running game | Asks Android whether the emulator is running | A new game always opens its ROM file; returning to a game doesn't |
| System when the ROM isn't seen | Read from the core RetroArch loaded | Unknown (the label shows the title only) |
| Setup | One Magisk prompt | Switch it on in Accessibility settings |

Insert Shim reads **no screen content** in either mode. Its accessibility service only listens for "a window changed" events from RetroArch and DuckStation.

## Settings: making it fit your folders

Everything that differs between devices is in the **Settings** section of the app:

- **ROM folders**, one per line, full paths. Examples: `/storage/emulated/0/ROMs`, `/storage/1234-ABCD/Roms` (an SD card). Internal storage can also be written as `ROMs` or `/sdcard/ROMs`. Insert Shim watches these folders and up to two levels of subfolders.
- **Artwork folders**: where your frontend keeps scraped images. Cocoon: `/storage/emulated/0/Cocoon Data/downloaded_media`. ES-DE: `/storage/emulated/0/ES-DE/downloaded_media`. A `media` folder next to the ROMs is always checked too.
- **Extra folder names**: the system comes from the name of the folder a game is in. Common names already work (`gba`, `GBA`, `gameboyadvance`, `snes`, `sfc`, `megadrive`, `psx`, `ps1`, `neogeo`, `n64`, `nds`, `dreamcast`, `pico8`…). If yours are different, add lines like:
  ```
  Game Boy Advance = gba
  Super Nintendo = snes
  Sony PlayStation = psx
  ```
  System ids: `nes snes gb gbc gba genesis sms gg neogeo n64 nds psx dreamcast pico8`.
- **Emulator per system**: only used by the older *custom player* setup (below), e.g. `gba = retroarch:mgba`, `psx = duckstation`.

Press **Save settings**, then **Turn off** and **Turn on** so the watcher picks up the change. **Detect folders again** rescans every storage.

**Copy a setup to another device or share it:** **Export settings** writes `InsertShim/settings.json` to internal storage. Copy that file to the same place on another device and press **Import settings**. The file is plain JSON:

```json
{
  "romFolders": ["/storage/emulated/0/ROMs", "/storage/1234-ABCD/Roms"],
  "mediaFolders": ["/storage/emulated/0/Cocoon Data/downloaded_media"],
  "systemAliases": {"Game Boy Advance": "gba"},
  "emulators": {"gba": "retroarch:mgba"}
}
```

## When the label is blank or the system is wrong

Open Insert Shim and read the **detection log** (press *Refresh log*) right after launching the game:

- `ROM folders found: 0` → your ROM folder isn't in **Settings**, or All files access is off.
- `no ROM open seen` → the game is in a folder Insert Shim doesn't watch. Add its folder.
- `animation: system null` → the game's folder name isn't a known system name. Add it under **Extra folder names**.
- `no logo art` / `art no` → no image named like the ROM in your artwork folders. Check the artwork folder path. Images must be named after the ROM file (`Super Metroid (USA).png` for `Super Metroid (USA).sfc`), in any subfolder.
- `mode: no root` but nothing happens → the accessibility service is off, or Android stopped it; switch it off and on in Accessibility settings.

## Using it with Daijishō

Insert Shim isn't tied to Cocoon: it reacts to RetroArch starting a game, whatever launched it. To make it work with Daijishō:

1. **Players:** launch games through Daijishō's normal **RetroArch** players. Nothing to change.
2. **ROM folders:** add the folders Daijishō scans (each platform's *Path* in Daijishō) to **ROM folders**. If your folder names aren't standard (for example `Nintendo - Game Boy Advance`), add them under **Extra folder names**.
3. **Artwork:** Daijishō keeps scraped images in its **own app storage**, not in a shared folder. To find where, open a game in Daijishō → *Edit item* and look at **Preview Media Path**. Two ways to get art onto the label:
   - **Shared folder (no root):** keep your box art or logos in a normal folder, such as `ROMs/gba/media/`, named like the ROM files. Insert Shim checks a `media` folder next to the ROMs automatically, and Daijishō can import the same folder (its *Import preview media* option). Or add the folder under **Artwork folders**.
   - **Rooted:** add the *Preview Media Path* folder to **Artwork folders**. App storage can only be read with root, so this may still fail; the shared-folder way is more reliable.
4. Launch a game and check the detection log (above).

Daijishō setups vary, so this section is a starting point. If you get it working, the detection log is the quickest way to check each step.

## Older setup: Insert Shim as Cocoon's player

Still supported: Cocoon → Insert Shim → emulator, using the files in `cocoon-players/` (Cocoon → Settings → Library & data → Platforms → Custom players). Cocoon then tracks the shim instead of the emulator, so double-press Home can't return to the game, and Cocoon's playtime may be wrong. The background watcher above is the recommended setup. In this mode the shim uses root to close the previous emulator session before a new game (so an in-game save from the last ~10 seconds may not be on disk yet), and **Emulator per system** in Settings picks the emulator.

## Build your own copy

The APK is built by GitHub Actions; no Android Studio needed.

1. Fork this repository.
2. Make a signing key once and keep it safe (every update must use the same key):
   ```
   keytool -genkeypair -keystore insertshim.p12 -storetype PKCS12 -storepass insertshim -keypass insertshim -alias insertshim -keyalg EC -groupname secp256r1 -validity 36500
   base64 -w0 insertshim.p12 > key.txt
   ```
3. In your fork: **Settings → Secrets and variables → Actions → New repository secret**: `KEYSTORE_BASE64` = the contents of `key.txt`. (Other passwords or alias: also `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.)
4. **Actions → Build → Run workflow.** The release holds the APK. Point Obtainium at your fork.

Without the secrets, the workflow still builds a test APK (under the run's *Artifacts*) but publishes no release, because a throwaway key would block future updates.

## 2. Install it on the Retroid

1. **Obtainium → Add App →** your repo's URL. A public repo needs no token; for a private one, add a read-only GitHub personal access token in Obtainium's GitHub source settings.
2. Open **Insert Shim** once and press **Grant all files access**. It needs this to read box art and to pass PlayStation and PICO-8 games along.
3. Try the **Preview** buttons to see each system's animation.

## 3. Point Cocoon at it

**Option A: the in-app editor (try this first).**
Cocoon → **Settings → Library & data → Platforms → Custom players**, press **Y**, pick the system, pick **Insert Shim**, and send the game **as a path** (PlayStation: **as a URI**). Then make it that system's default player.

**Option B: import a player file.**
Copy the matching file from `cocoon-players/` to the Retroid. In the same Custom players screen, press **Select** and import it. Each file sends the game in the `ROM` extra and names the system with `PLATFORM`.

Do one system first (SNES is the safest, because its core is already installed), launch a game from a cold start, and check that it boots.

## Closing the emulator between games

Cocoon's **Close and launch** closes the app it launched, which is now Insert Shim, not RetroArch. Left half-open, RetroArch shows a white screen on the next launch. So the shim closes the emulator itself during the animation, using root (`am force-stop`), the same way Close and launch did. Open Insert Shim and tap **Allow root**, then choose **Grant** in Magisk's prompt. Without root, close RetroArch yourself before launching another game.

Like Close and launch, this ends the old session immediately: an in-game save from the last ~10 seconds (the SaveRAM autosave interval) may not be on disk yet.

## Returning to a running game

On the Retroid, double-pressing Home in a game goes to Cocoon, and double-pressing again makes Cocoon reopen the app it launched last, which is now Insert Shim, opened with no game. If the last game's emulator is still running, the shim brings it straight back instead of showing its own screen. (So while a game is running, opening Insert Shim from the app list also returns to the game.)

Cocoon may also resend the full game launch. When the shim is asked for the same game it launched last, and the emulator is still running (checked with root), it skips the animation and brings the running game back to the front instead of restarting it. Picking a different game closes the old session first.

## Known limits

- **Box art is best-effort**: images must be named after the ROM file.
- **PlayStation multi-file games** (old player setup only): send them as a URI so DuckStation finds the `.bin` beside the `.cue`. `.chd` avoids the issue.
- **Games outside recognised folders** with an ambiguous extension like `.zip` need their folder added, or a folder name under *Extra folder names*.
- Tested on a Retroid Pocket Classic (Android 14) with Cocoon and RetroArch 1.22. No-root mode is new; please report what the detection log says if it misbehaves.
