# GBA back view (archived Dec 17, 2026)

The GBA insert animation as it looked from the back of the console, before the switch to the front view.
Final app version with this look: v0.3.41 (branch `archive-gba-back`). In the app the back view can be brought back by setting `GBA_SHOW_BACK = true` in InsertView.

- `GBA back - insert animation.mp4`: the full insert, with the app's timing and sounds.
- `GBA back - seated.png`: the cartridge seated, as shown on screen.
- `GBA back - whole body.png` / `GBA back - silhouette.png`: the whole shape, shaded and as a flat silhouette.

The preview scripts that made these are in `tools/preview/` (`gba_geom.py` builds the outline,
`gba_back13.py` the stills, `anim_gba.py` the film). In the app the back view is still in
`InsertView.drawGbaBack()`.
