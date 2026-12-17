package dev.retroclassic.insertshim;

/** Dependency-free checks; run with plain javac/java (see README) or let CI compile it. */
public final class ShimLogicTest {
    private static int failures = 0;

    private static void eq(String what, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + expected + "> got <" + actual + ">");
        }
    }

    public static void main(String[] args) {
        // Folder names from the Retroid setup win over extensions
        eq("nes folder", "nes", ShimLogic.inferPlatform("/storage/emulated/0/Rom Saves/nes/Zelda.zip"));
        eq("neogeomvs folder", "neogeo", ShimLogic.inferPlatform("/storage/emulated/0/Rom Saves/neogeomvs/mslug3.zip"));
        eq("pico8 folder", "pico8", ShimLogic.inferPlatform("/storage/emulated/0/Rom Saves/pico8/celeste.p8.png"));
        eq("pico8 ext", "pico8", ShimLogic.inferPlatform("/x/y/celeste.p8.png"));
        eq("gba ext", "gba", ShimLogic.inferPlatform("/x/y/Metroid Fusion (USA).gba"));
        eq("N64 spaced folder", "n64", ShimLogic.inferPlatform("/storage/emulated/0/ROMs/Nintendo 64/Mario.z64"));
        eq("psx chd", "psx", ShimLogic.inferPlatform("/x/y/FF7.chd"));
        eq("zip unknown", null, ShimLogic.inferPlatform("/x/y/game.zip"));
        eq("doc id path", "snes", ShimLogic.inferPlatform("primary:Rom Saves/snes/smw.sfc"));
        eq("canonical", "n64", ShimLogic.canonicalPlatform("Nintendo 64"));

        // Targets
        eq("nes default", "retroarch:nestopia", String.valueOf(ShimLogic.defaultTarget("nes")));
        eq("gba default", "retroarch:mgba", String.valueOf(ShimLogic.defaultTarget("gba")));
        eq("neogeo default", "retroarch:fbneo", String.valueOf(ShimLogic.defaultTarget("neogeo")));
        eq("psx default", "duckstation", String.valueOf(ShimLogic.defaultTarget("psx")));
        eq("pico default", "pico8", String.valueOf(ShimLogic.defaultTarget("pico8")));
        eq("unknown default", null, ShimLogic.defaultTarget("saturn"));
        eq("parse ra", "retroarch:mesen", String.valueOf(ShimLogic.parseTarget(" RetroArch:mesen ")));
        eq("parse ra short", "retroarch:genesis_plus_gx", String.valueOf(ShimLogic.parseTarget("ra:genesis_plus_gx")));
        eq("parse bad core", null, ShimLogic.parseTarget("retroarch:../../evil"));
        eq("parse duck", "duckstation", String.valueOf(ShimLogic.parseTarget("duckstation")));
        eq("parse junk", null, ShimLogic.parseTarget("dolphin"));

        // Paths
        eq("primary", "/storage/emulated/0/Rom Saves/nes/a.nes", ShimLogic.documentIdToPath("primary:Rom Saves/nes/a.nes"));
        eq("sd card", "/storage/1A2B-3C4D/roms/a.gba", ShimLogic.documentIdToPath("1A2B-3C4D:roms/a.gba"));
        eq("raw", "/storage/emulated/0/Download/x.nes", ShimLogic.documentIdToPath("raw:/storage/emulated/0/Download/x.nes"));
        eq("bad id", null, ShimLogic.documentIdToPath("12345"));

        // Titles
        eq("title tags", "Super Mario World", ShimLogic.titleFromPath("/r/Super Mario World (USA) [!].sfc"));
        eq("title pico", "celeste", ShimLogic.titleFromPath("/r/celeste.p8.png"));
        eq("title underscores", "Metal Slug 3", ShimLogic.titleFromPath("/r/Metal_Slug_3.zip"));
        eq("title only tags", "(USA)", ShimLogic.titleFromPath("/r/(USA).nes"));
        eq("basename", "mslug3", ShimLogic.baseName("/r/neogeomvs/mslug3.zip"));

        // Art matching
        eq("match tags", ShimLogic.matchKey("/r/snes/Mega Man X (USA).sfc"), ShimLogic.matchKey("Mega Man X.png"));
        eq("match case", ShimLogic.matchKey("mega_man_x.sfc"), ShimLogic.matchKey("Mega Man X (USA) (Rev 1).jpg"));
        eq("no false match", false, ShimLogic.matchKey("Mega Man X2.png").equals(ShimLogic.matchKey("Mega Man X.sfc")));

        // Styles
        eq("psx disc", ShimLogic.Media.DISC, ShimLogic.styleFor("psx").media);
        eq("nes cart", ShimLogic.Media.CART, ShimLogic.styleFor("nes").media);
        eq("unknown cart", ShimLogic.Media.CART, ShimLogic.styleFor(null).media);
        eq("snes grips", true, ShimLogic.styleFor("snes").sideGrips);
        eq("snes buttons", 2, ShimLogic.styleFor("snes").buttons);

        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All ShimLogic checks passed");
    }
}
