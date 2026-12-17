package dev.retroclassic.insertshim;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pure-Java decisions: which system a ROM belongs to, which emulator it goes to,
 * and what the cartridge or disc looks like. No Android imports, so it is unit-testable.
 */
public final class ShimLogic {
    private ShimLogic() {}

    // ---------------------------------------------------------------- targets

    public enum Kind { RETROARCH, DUCKSTATION, PICO8 }

    public static final class Target {
        public final Kind kind;
        public final String core; // RetroArch core name, null otherwise

        Target(Kind kind, String core) {
            this.kind = kind;
            this.core = core;
        }

        @Override public String toString() {
            return kind == Kind.RETROARCH ? "retroarch:" + core : kind.name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Pattern CORE_NAME = Pattern.compile("[a-z0-9_\\-]+");

    /** Parses TARGET: "retroarch:nestopia", "ra:mgba", "duckstation" or "pico8". */
    public static Target parseTarget(String spec) {
        if (spec == null) return null;
        String s = spec.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return null;
        int colon = s.indexOf(':');
        if (colon > 0) {
            String head = s.substring(0, colon);
            String core = s.substring(colon + 1).trim();
            if ((head.equals("retroarch") || head.equals("ra")) && CORE_NAME.matcher(core).matches()) {
                return ra(core);
            }
            return null;
        }
        if (s.equals("duckstation")) return new Target(Kind.DUCKSTATION, null);
        if (s.equals("pico8") || s.equals("pico-8")) return new Target(Kind.PICO8, null);
        return null;
    }

    private static Target ra(String core) { return new Target(Kind.RETROARCH, core); }

    /** Default player per system, matching "Cocoon Setup and Player-Core Mapping". */
    public static Target defaultTarget(String platform) {
        if (platform == null) return null;
        switch (platform) {
            case "nes": return ra("nestopia");
            case "snes": return ra("snes9x");
            case "gb":
            case "gbc": return ra("gambatte");
            case "gba": return ra("mgba");
            case "genesis":
            case "sms":
            case "gg": return ra("genesis_plus_gx");
            case "neogeo": return ra("fbneo");
            case "n64": return ra("mupen64plus_next_gles3");
            case "nds": return ra("melondsds");
            case "dreamcast": return ra("flycast");
            case "psx": return new Target(Kind.DUCKSTATION, null);
            case "pico8": return new Target(Kind.PICO8, null);
            default: return null;
        }
    }

    // --------------------------------------------------------------- platform

    private static final Map<String, String> ALIASES = new HashMap<>();
    private static final Map<String, String> EXTENSIONS = new HashMap<>();

    private static void alias(String platform, String... names) {
        for (String n : names) ALIASES.put(normalize(n), platform);
    }

    private static void ext(String platform, String... exts) {
        for (String e : exts) EXTENSIONS.put(e, platform);
    }

    static {
        alias("nes", "nes", "famicom", "fc", "fds", "nintendo");
        alias("snes", "snes", "sfc", "superfamicom", "supernintendo", "supernes");
        alias("gb", "gb", "gameboy");
        alias("gbc", "gbc", "gameboycolor");
        alias("gba", "gba", "gameboyadvance");
        alias("genesis", "genesis", "megadrive", "md");
        alias("sms", "sms", "mastersystem");
        alias("gg", "gg", "gamegear");
        alias("neogeo", "neogeo", "neogeomvs", "neogeoaes", "mvs", "aes", "fbneo", "arcade");
        alias("n64", "n64", "nintendo64");
        alias("nds", "nds", "ds", "nintendods");
        alias("psx", "psx", "ps1", "ps", "playstation", "playstation1");
        alias("dreamcast", "dreamcast", "dc");
        alias("pico8", "pico8", "pico-8");

        ext("nes", "nes", "fds", "unf", "unif");
        ext("snes", "sfc", "smc", "fig", "swc", "bs");
        ext("gb", "gb");
        ext("gbc", "gbc");
        ext("gba", "gba");
        ext("genesis", "md", "gen", "smd", "68k");
        ext("sms", "sms");
        ext("gg", "gg");
        ext("n64", "n64", "z64", "v64");
        ext("nds", "nds");
        ext("pico8", "p8");
        ext("psx", "cue", "chd", "pbp", "ccd", "ecm");
        ext("dreamcast", "gdi", "cdi");
    }

    static String normalize(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
        }
        return b.toString();
    }

    /** Accepts "nes", "Nintendo 64", "pico-8" etc.; returns a canonical id or null. */
    public static String canonicalPlatform(String name) {
        if (name == null) return null;
        return ALIASES.get(normalize(name));
    }

    /**
     * Finds the system from the nearest folder name that is a known system
     * (e.g. "Rom Saves/neogeomvs/mslug3.zip" -> neogeo), then from the extension.
     */
    public static String inferPlatform(String path) {
        if (path == null || path.isEmpty()) return null;
        String p = path.replace('\\', '/');
        String[] parts = p.split("/");
        for (int i = parts.length - 2; i >= 0; i--) {
            String hit = ALIASES.get(normalize(parts[i]));
            if (hit != null) return hit;
        }
        String name = parts[parts.length - 1].toLowerCase(Locale.ROOT);
        if (name.endsWith(".p8.png")) return "pico8";
        int dot = name.lastIndexOf('.');
        if (dot < 0) return null;
        return EXTENSIONS.get(name.substring(dot + 1));
    }

    // ------------------------------------------------------------------ paths

    /**
     * Converts an external-storage document id to a file path:
     * "primary:Rom Saves/nes/a.nes" -> "/storage/emulated/0/Rom Saves/nes/a.nes",
     * "1A2B-3C4D:roms/a.gba" -> "/storage/1A2B-3C4D/roms/a.gba", "raw:/x" -> "/x".
     */
    public static String documentIdToPath(String docId) {
        if (docId == null) return null;
        if (docId.startsWith("raw:")) return docId.substring(4);
        int colon = docId.indexOf(':');
        if (colon <= 0) return null;
        String volume = docId.substring(0, colon);
        String rest = docId.substring(colon + 1);
        while (rest.startsWith("/")) rest = rest.substring(1);
        String root = volume.equalsIgnoreCase("primary") ? "/storage/emulated/0" : "/storage/" + volume;
        return rest.isEmpty() ? root : root + "/" + rest;
    }

    public static String baseName(String path) {
        if (path == null) return "";
        String p = path.replace('\\', '/');
        String name = p.substring(p.lastIndexOf('/') + 1);
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".p8.png")) return name.substring(0, name.length() - 7);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** "Super Mario World (USA) [!].sfc" -> "Super Mario World". */
    public static String titleFromPath(String path) {
        String base = baseName(path);
        String t = base.replaceAll("\\([^)]*\\)", " ")
                .replaceAll("\\[[^\\]]*\\]", " ")
                .replace('_', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        return t.isEmpty() ? base : t;
    }

    /** System from a RetroArch core file or name, e.g. "snes9x_libretro_android.so" -> snes. */
    public static String platformForCore(String core) {
        if (core == null) return null;
        String c = core.toLowerCase(Locale.ROOT);
        int slash = c.lastIndexOf('/');
        if (slash >= 0) c = c.substring(slash + 1);
        String[][] map = {
                {"nestopia", "nes"}, {"fceumm", "nes"}, {"mesen", "nes"}, {"quicknes", "nes"},
                {"snes9x", "snes"}, {"bsnes", "snes"}, {"mesen-s", "snes"},
                {"gambatte", "gb"}, {"sameboy", "gb"}, {"gearboy", "gb"},
                {"mgba", "gba"}, {"vba", "gba"}, {"gpsp", "gba"},
                {"genesis_plus_gx", "genesis"}, {"picodrive", "genesis"},
                {"fbneo", "neogeo"}, {"fbalpha", "neogeo"}, {"fb_alpha", "neogeo"},
                {"mupen64", "n64"}, {"parallel_n64", "n64"},
                {"melonds", "nds"}, {"desmume", "nds"},
                {"flycast", "dreamcast"},
                {"mednafen_psx", "psx"}, {"swanstation", "psx"}, {"pcsx", "psx"}, {"duckstation", "psx"},
                {"fake08", "pico8"}, {"retro8", "pico8"},
        };
        if (c.startsWith("mesen-s")) return "snes";
        for (String[] m : map) if (c.startsWith(m[0])) return m[1];
        return null;
    }

    private static final String[] ROM_ONLY_EXTS = {"zip", "7z", "iso", "bin", "img", "chd", "cue", "pbp", "m3u", "rvz"};

    /**
     * Whether a file an emulator has open looks like the game, not its own config, saves or BIOS.
     * ROM folders like "Rom Saves" are fine; RetroArch's own folder and app data are not.
     */
    public static boolean isRomCandidate(String path) {
        if (path == null) return false;
        String p = path.toLowerCase(Locale.ROOT);
        if (p.contains("/retroarch/") || p.contains("/android/data/") || p.contains("/android/media/")
                || p.contains("/android/obb/") || p.contains("/cocoon data/") || p.contains("/.")) return false;
        if (inferPlatform(path) != null) return true;
        int dot = p.lastIndexOf('.');
        if (dot < 0) return false;
        String ext = p.substring(dot + 1);
        for (String e : ROM_ONLY_EXTS) if (e.equals(ext)) return true;
        return false;
    }

    /** /data/media/0/... is the same storage as /storage/emulated/0/... */
    public static String normalizeStoragePath(String path) {
        if (path == null) return null;
        if (path.startsWith("/data/media/0/")) return "/storage/emulated/0/" + path.substring("/data/media/0/".length());
        if (path.startsWith("/sdcard/")) return "/storage/emulated/0/" + path.substring("/sdcard/".length());
        return path;
    }

    /** Loose key for matching art to a ROM: title without tags, letters and digits only. */
    public static String matchKey(String pathOrName) {
        return normalize(titleFromPath(pathOrName));
    }

    // ------------------------------------------------------------------ looks

    public enum Media { CART, DISC }

    /** Size units are relative; the view scales them to the screen. */
    public static final class Style {
        public final Media media;
        public final int body, accent, label;
        public final float width, height, corner;
        public final float labelL, labelT, labelR, labelB;
        public final int ridges;
        public final boolean roundTop, pixel;

        Style(Media media, int body, int accent, int label, float width, float height, float corner,
              float labelL, float labelT, float labelR, float labelB, int ridges, boolean roundTop, boolean pixel) {
            this.media = media; this.body = body; this.accent = accent; this.label = label;
            this.width = width; this.height = height; this.corner = corner;
            this.labelL = labelL; this.labelT = labelT; this.labelR = labelR; this.labelB = labelB;
            this.ridges = ridges; this.roundTop = roundTop; this.pixel = pixel;
        }

        // Console and detail options (defaults: dark console, plain cart).
        public int consoleTop = 0xFF3A3B44, consoleBottom = 0xFF1A1B20, consoleAccent = 0xFF55555E;
        public int buttons = 0;           // slider switches on the console face
        public boolean sideGrips = false; // vertical grip grooves on the cart's lower sides
        public boolean labelWell = false; // recessed frame around the label

        Style console(int top, int bottom, int accent, int buttons) {
            this.consoleTop = top; this.consoleBottom = bottom; this.consoleAccent = accent; this.buttons = buttons;
            return this;
        }

        Style details(boolean sideGrips, boolean labelWell) {
            this.sideGrips = sideGrips; this.labelWell = labelWell;
            return this;
        }
    }

    private static final int CREAM = 0xFFEDE6D6;

    private static Style cart(int body, int accent, float w, float h, float corner,
                              float l, float t, float r, float b, int ridges, boolean roundTop) {
        return new Style(Media.CART, body, accent, CREAM, w, h, corner, l, t, r, b, ridges, roundTop, false);
    }

    private static Style disc(int body, int accent) {
        return new Style(Media.DISC, body, accent, 0xFFF4F4F4, 120, 120, 0, 0, 0, 0, 0, 0, false, false);
    }

    public static Style styleFor(String platform) {
        if (platform == null) platform = "";
        switch (platform) {
            case "nes": return cart(0xFF8E8E92, 0xFF5E5E64, 120, 136, 0.04f, 0.12f, 0.16f, 0.88f, 0.74f, 6, false);
            case "snes": return cart(0xFFB9B9C1, 0xFF8A8A94, 140, 104, 0.06f, 0.13f, 0.09f, 0.87f, 0.58f, 0, true)
                    .console(0xFFD3D3D9, 0xFF9C9CA4, 0xFF7C6CB4, 2).details(true, true);
            case "gb": return cart(0xFF7E7E84, 0xFF55555C, 74, 82, 0.06f, 0.12f, 0.20f, 0.88f, 0.72f, 3, false);
            case "gbc": return cart(0xFF2F2F37, 0xFF1C1C22, 74, 82, 0.06f, 0.12f, 0.20f, 0.88f, 0.72f, 3, false);
            case "gba": return cart(0xFF6F6F76, 0xFF4A4A52, 88, 58, 0.08f, 0.12f, 0.12f, 0.88f, 0.66f, 0, false);
            case "genesis": return cart(0xFF1F1F22, 0xFF3A3A40, 122, 138, 0.05f, 0.10f, 0.10f, 0.90f, 0.70f, 5, false);
            case "sms": return cart(0xFF1F1F22, 0xFF3A3A40, 120, 100, 0.05f, 0.10f, 0.12f, 0.90f, 0.70f, 3, false);
            case "gg": return cart(0xFF1F1F22, 0xFF3A3A40, 82, 66, 0.06f, 0.10f, 0.12f, 0.90f, 0.70f, 0, false);
            case "neogeo": return cart(0xFF161618, 0xFF34343A, 120, 172, 0.04f, 0.08f, 0.06f, 0.92f, 0.58f, 8, false);
            case "n64": return cart(0xFF84848C, 0xFF5A5A62, 132, 104, 0.10f, 0.14f, 0.10f, 0.86f, 0.58f, 5, true);
            case "nds": return cart(0xFF3B3B42, 0xFF26262B, 62, 54, 0.08f, 0.10f, 0.10f, 0.90f, 0.72f, 0, false);
            case "pico8": return new Style(Media.CART, 0xFFC8283A, 0xFF7E1426, 0xFF1D2B53,
                    104, 112, 0f, 0.12f, 0.12f, 0.88f, 0.70f, 4, false, true);
            case "psx": return disc(0xFF141416, 0xFF2A2A30);
            case "dreamcast": return disc(0xFFC9CCD2, 0xFF9DA1AA);
            default: return cart(0xFF85858C, 0xFF5A5A62, 120, 130, 0.06f, 0.12f, 0.14f, 0.88f, 0.70f, 4, false);
        }
    }
}
