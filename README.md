# Insert Shim

A tiny player app for Cocoon on the Retroid Classic. When you launch a game, it plays a cartridge (or disc) insert animation with a "clunk", then hands the game to the real emulator with the same launch command Cocoon itself uses.

- Cartridges for NES, SNES, Game Boy / Color / Advance, Genesis, Master System, Game Gear, Neo Geo, N64, DS and PICO-8. Spinning discs for PlayStation and Dreamcast.
- The label shows the game's box art when it can find it, otherwise the game's title.
- **A / Start / tap** skips straight to the game. **B / Back** cancels and returns to Cocoon.
- About 1.75 seconds from press to hand-off.
- No ads, no network access, no accounts.

## How it fits together

```
Cocoon  ──(custom player)──▶  Insert Shim  ──(animation)──▶  RetroArch / DuckStation / PICO-8
```

The shim works out the system from the game's folder (`Rom Saves/nes`, `Rom Saves/neogeomvs`, …) or its file extension, then picks the emulator from your *Cocoon Setup and Player-Core Mapping*:

| System | Emulator the shim launches |
|---|---|
| NES | RetroArch · Nestopia (`nestopia`) |
| SNES | RetroArch · Snes9x (`snes9x`) |
| Game Boy / Color | RetroArch · Gambatte (`gambatte`) |
| GBA | RetroArch · mGBA (`mgba`) |
| Genesis / Master System / Game Gear | RetroArch · Genesis Plus GX (`genesis_plus_gx`) |
| Neo Geo / arcade | RetroArch · FBNeo (`fbneo`) |
| N64 | RetroArch · Mupen64Plus-Next (`mupen64plus_next_gles3`) |
| DS | RetroArch · melonDS DS (`melondsds`) |
| Dreamcast | RetroArch · Flycast (`flycast`) |
| PlayStation | DuckStation (standalone) |
| PICO-8 | PICO-8 Android wrapper (`io.wip.pico8`) |

The same rule as your Cocoon launch bug applies: **the core must be installed in RetroArch**, or RetroArch hangs. To use a different core for one system, add the extra `TARGET` = `retroarch:<core>` (for example `retroarch:mesen`) to that system's player.

## 1. Build it (one time, on GitHub)

The APK is built by GitHub Actions, so you never need Android Studio, and Obtainium can keep it updated.

1. Create a new **private** GitHub repository and upload this folder's contents (keep the `.github` folder).
2. Make a signing key once (already done for gonz008/insert-shim). Any PKCS12 key works:
   ```
   keytool -genkeypair -keystore insertshim.p12 -storetype PKCS12 -storepass insertshim -keypass insertshim -alias insertshim -keyalg EC -groupname secp256r1 -validity 36500
   base64 -w0 insertshim.p12 > key.txt
   ```
   Keep the key file safe. Every update must be signed with this same key, or Android refuses to install it over the old version.
3. In the repo: **Settings → Secrets and variables → Actions → New repository secret**. Name: `KEYSTORE_BASE64`, value: the contents of the key text file. That is the only secret needed. (If you used other passwords or an alias other than `insertshim`, also add `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.)
4. **Actions → Build → Run workflow.** When it finishes, a release named `Insert Shim 0.1.N` holds the APK.

Without the secrets, the workflow still builds a test APK (under the run's *Artifacts*) but publishes no release, because a throwaway key would block future updates.

## 2. Install it on the Retroid

1. **Obtainium → Add App →** your repo's URL. Because the repo is private, add a GitHub personal access token in Obtainium's GitHub source settings (read-only access to that repo is enough).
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

- **Playtime tracking.** Cocoon times a session by watching the app it launched. The shim closes as the emulator opens, so Cocoon may log only a couple of seconds per session. If playtime matters to you, check this after your first test.
- **Box art is best-effort.** The shim looks for an image named after the ROM in `Cocoon/downloaded_media`, `ES-DE/downloaded_media`, and a `media` folder next to the ROMs. Cocoon's exact media layout isn't documented, so labels may show the title instead. You can always pass the extra `ART` = an image path.
- **PlayStation multi-file games.** Send them to the shim as a URI (the provided `psx.yaml` does this) so DuckStation can still find the `.bin` beside the `.cue`. `.chd` files avoid the issue.
- **Unknown systems.** A game outside a recognised folder, with an ambiguous extension like `.zip`, needs the `PLATFORM` extra (for example `neogeo`).
- Not tested on hardware yet. The logic checks run on every build; the Android code has been type-checked but needs a real-device test.

## Extras reference

| Extra | Example | Purpose |
|---|---|---|
| `ROM` (or the intent data) | `{file.path}` / `{file.uri}` | The game |
| `PLATFORM` | `nes`, `neogeo`, `psx`, `pico8` | System, if the folder doesn't make it clear |
| `TARGET` | `retroarch:mesen`, `duckstation`, `pico8` | Override the emulator |
| `ART` | `/storage/emulated/0/Covers/smw.png` | Force a label image |
| `TITLE` | `Super Mario World` | Force the label text |

## Run the logic checks locally

```
javac -d /tmp/logic app/src/main/java/dev/retroclassic/insertshim/ShimLogic.java app/src/test/java/dev/retroclassic/insertshim/ShimLogicTest.java
java -cp /tmp/logic dev.retroclassic.insertshim.ShimLogicTest
```
