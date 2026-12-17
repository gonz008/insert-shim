# Desktop renderer

Runs the app's real `InsertView` on a desktop JVM, so animations can be checked without a device.
`src/` holds stand-ins for the few `android.graphics` / `android.text` / `android.view` classes the view uses,
built on Java2D (anti-aliased shapes, gradients, the paint's alpha modulating its shader as on Android, and
anti-aliased `clipPath` done with masked layers). `harness/` holds `DesktopRender`.

    javac -d out $(find src -name '*.java')
    javac -d app -cp out ../../app/src/main/java/dev/retroclassic/insertshim/{InsertView,ShimLogic}.java harness/dev/retroclassic/insertshim/DesktopRender.java
    java -cp out:app dev.retroclassic.insertshim.DesktopRender single gba 620 540 /tmp/gba 600,1700
    java -cp out:app dev.retroclassic.insertshim.DesktopRender grid /tmp/grid 384 334 5 3 30 3600
    ffmpeg -stream_loop 1 -framerate 30 -i /tmp/grid/f%04d.png -c:v libx264 -preset veryfast -pix_fmt yuv420p grid.mp4
