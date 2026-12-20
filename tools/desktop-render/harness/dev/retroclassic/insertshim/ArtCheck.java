package dev.retroclassic.insertshim;

/** Runs the app's ArtFinder against a copy of Cocoon's media layout and prints what each game gets. */
public class ArtCheck {
    public static void main(String[] a) {
        String R = "/storage/emulated/0/Rom Saves/";
        String[] roms = {"snes/Kirby Super Star (USA).zip", "gba/Golden Sun (USA).gba", "gb/Tetris (World) (Rev 1).gb",
                "nes/Contra (USA).nes", "neogeomvs/mslug.zip", "n64/Mario Kart 64 (USA).z64"};
        for (String r : roms) {
            ArtFinder.Art art = ArtFinder.find(R + r, null, 250);
            System.out.println(r + "\n    logo art: " + (art.logoArt == null ? "none" : art.logoPath.replace("/storage/emulated/0/Cocoon Data/downloaded_media/", "")
                    + " (" + art.logoArt.getWidth() + "x" + art.logoArt.getHeight() + ")")
                    + "\n    picture: " + (art.picture == null ? "none" : art.picture.getWidth() + "x" + art.picture.getHeight()));
        }
    }
}
