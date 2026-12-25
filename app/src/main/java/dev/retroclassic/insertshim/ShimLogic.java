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
        Target user = TARGET_OVERRIDES.get(platform);
        if (user != null) return user;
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

    /** Folder names the user added (settings), checked before the built-in names. */
    private static final Map<String, String> USER_ALIASES = new HashMap<>();
    /** Emulator per system chosen by the user (settings), used before the defaults. */
    private static final Map<String, Target> TARGET_OVERRIDES = new HashMap<>();

    private static String aliasFor(String normalized) {
        String u = USER_ALIASES.get(normalized);
        return u != null ? u : ALIASES.get(normalized);
    }

    /** Adds a folder name for a system, e.g. "Game Boy Advance" -> gba. */
    public static void addAlias(String name, String platform) {
        if (name != null && platform != null && !normalize(name).isEmpty()) USER_ALIASES.put(normalize(name), platform);
    }

    public static void setTargetOverride(String platform, Target t) {
        if (platform != null && t != null) TARGET_OVERRIDES.put(platform, t);
    }

    public static void clearUserConfig() {
        USER_ALIASES.clear();
        TARGET_OVERRIDES.clear();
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
        alias("neogeo", "neogeo", "neogeomvs", "neogeoaes", "mvs", "aes");
        alias("n64", "n64", "nintendo64");
        alias("nds", "nds", "ds", "nintendods");
        alias("psx", "psx", "ps1", "ps", "playstation", "playstation1");
        alias("dreamcast", "dreamcast", "dc");
        alias("pico8", "pico8", "pico-8");
        alias("atari2600", "atari2600", "a2600", "2600", "atari", "vcs");
        alias("atari7800", "atari7800", "a7800", "7800");
        alias("tg16", "tg16", "turbografx16", "turbografx", "turbografx-16", "pcengine", "pce");
        alias("virtualboy", "virtualboy", "vb", "vboy");
        alias("sega32x", "sega32x", "sega32", "32x");
        alias("3do", "3do", "threedo", "panasonic3do");
        alias("segacd", "segacd", "megacd", "segamegacd", "scd");
        alias("saturn", "saturn", "segasaturn");
        alias("ngpc", "ngpc", "neogeopocketcolor", "neogeopocket", "ngp");
        alias("lynx", "lynx", "atarilynx");
        alias("psp", "psp", "playstationportable");
        alias("arcade", "arcade", "mame", "mame2003", "mame2010", "fbneo", "fba", "cps1", "cps2", "cps3");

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
        ext("atari2600", "a26");
        ext("atari7800", "a78");
        ext("tg16", "pce");
        ext("virtualboy", "vb", "vboy");
        ext("sega32x", "32x");
        ext("lynx", "lnx");
        ext("ngpc", "ngp");
        ext("psp", "cso");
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
        return aliasFor(normalize(name));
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
            String hit = aliasFor(normalize(parts[i]));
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

        public static final int PILL = 0, RECT = 1, ROUND = 2;
        public int buttonShape = PILL;   // console buttons: sliders, rectangular keys, or round A/B
        public int consoleBand = 0;      // darker lower band on the console face (0 = none)
        public int ledColor = 0xFFFF3B30;
        public boolean notch = false;    // cut top-right corner (handheld carts)

        // Layouts: where the controls go, and whether the cart goes into a console or a handheld.
        public static final int LEFT = 0, FRONT = 1, FLANK = 2, SIDE_RIGHT = 3, DISC_LID = 4, PORTRAIT = 5, LANDSCAPE = 6;
        public int layout = LEFT;
        public int bezel = 0xFF2A2A30, screenOff = 0xFF2C3320, screenOn = 0xFFB8C8A0;

        public boolean handheld() { return layout == PORTRAIT || layout == LANDSCAPE; }

        public static final int GB = 1, GBC = 2, GBA = 3, GG = 4, NDS = 5, NGPC = 6, LYNX = 7, PSP = 8;
        // home consoles, each drawn in its own shape
        public static final int NES = 11, SNES = 12, N64 = 13, GENESIS = 14, SMS = 15, NEOGEO = 16, PICO8 = 17, PSX = 18, DREAMCAST = 19,
                ATARI2600 = 20, ATARI7800 = 21, TG16 = 22, VIRTUALBOY = 23, SEGA32X = 24, THREEDO = 25, SEGACD = 26, SATURN = 27, ARCADE = 28;
        public int model = 0; // which body to draw (0: a generic console)

        Style model(int m) { this.model = m; return this; }
        Style layout(int l) { this.layout = l; return this; }
        Style screen(int bezel, int off, int on) { this.bezel = bezel; this.screenOff = off; this.screenOn = on; return this; }
        Style buttons(int shape) { this.buttonShape = shape; return this; }
        Style band(int color) { this.consoleBand = color; return this; }
        Style led(int color) { this.ledColor = color; return this; }
        Style notched() { this.notch = true; return this; }
    }

    private static final int CREAM = 0xFFEDE6D6;

    private static Style cart(int body, int accent, float w, float h, float corner,
                              float l, float t, float r, float b, int ridges, boolean roundTop) {
        return new Style(Media.CART, body, accent, CREAM, w, h, corner, l, t, r, b, ridges, roundTop, false);
    }

    private static Style disc(int body, int accent) {
        return new Style(Media.DISC, body, accent, 0xFFF4F4F4, 120, 120, 0, 0, 0, 0, 0, 0, false, false);
    }

    /**
     * Era-inspired looks for each system: cartridge shape, colours and details, plus the console's
     * colours, buttons and power light. Original designs, not copies of real hardware or logos.
     */
    public static Style styleFor(String platform) {
        if (platform == null) platform = "";
        final int RED = 0xFFFF3B30, GREEN = 0xFF3BD16F, ORANGE = 0xFFFF8A1E;
        switch (platform) {
            // 8-bit front-loader: tall grey cart with grooves, slid in label up behind the front door; dark front band with the light and keys.
            case "nes": return cart(0xFF8C8C90, 0xFF5C5C62, 120, 136, 0.03f, 0.12f, 0.14f, 0.88f, 0.66f, 6, false)
                    .console(0xFFCBCAC6, 0xFFB4B3AE, 0xFF2C2C30, 2).band(0xFF2E2E33).buttons(Style.RECT)
                    .details(false, true).layout(Style.FRONT).led(RED).model(Style.NES);
            // 16-bit, US shape to match the US console: squared top, grip grooves on the lower sides; purple switches.
            case "snes": return cart(0xFFB9B9C1, 0xFF8A8A94, 140, 104, 0.02f, 0.13f, 0.09f, 0.87f, 0.58f, 0, false)
                    .console(0xFFD3D3D9, 0xFF9C9CA4, 0xFF7C6CB4, 2).details(true, true).layout(Style.FLANK).led(RED).model(Style.SNES);
            // 64-bit: grey cart, rounded top, grips; charcoal console, grey sliders either side.
            case "n64": return cart(0xFF85858D, 0xFF5B5B63, 132, 104, 0.08f, 0.14f, 0.10f, 0.86f, 0.56f, 0, true)
                    .details(true, true)
                    .console(0xFF3E3E45, 0xFF1C1C21, 0xFF7C7C86, 2).layout(Style.FLANK).led(RED).model(Style.N64);
            // 16-bit black: tall black cart; glossy black console with a rounded lip and a raised ring on top.
            case "genesis": return cart(0xFF1D1D20, 0xFF3A3A41, 122, 138, 0.05f, 0.09f, 0.08f, 0.91f, 0.68f, 5, false)
                    .details(false, true)
                    .console(0xFF2C2C31, 0xFF101012, 0xFF3C3C44, 2).buttons(Style.RECT).layout(Style.SIDE_RIGHT).led(RED).model(Style.GENESIS);
            // 8-bit black wedge with red stripes and red buttons.
            case "sms": return cart(0xFF1D1D20, 0xFF3A3A41, 120, 100, 0.05f, 0.10f, 0.12f, 0.90f, 0.68f, 3, false)
                    .details(false, true)
                    .console(0xFF26262B, 0xFF0F0F11, 0xFFC8282E, 2).buttons(Style.RECT).layout(Style.SIDE_RIGHT).model(Style.SMS);
            // Arcade-at-home: the biggest cart of all (real 190.5 x 146 mm), black with grooves and grips; a low, wide, flat black slab with a thin gold stripe.
            case "neogeo": return cart(0xFF141416, 0xFF33333A, 190.5f, 146, 0.025f, 0.07f, 0.07f, 0.93f, 0.64f, 6, false)
                    .details(true, true)
                    .console(0xFF232327, 0xFF0D0D0F, 0xFFC9A23C, 2).buttons(Style.RECT).layout(Style.SIDE_RIGHT).model(Style.NEOGEO);
            // Original handheld (upright): notched grey cart; off-white body, muted olive screen.
            case "gb": return cart(0xFF8E8E94, 0xFF65656C, 74, 82, 0.05f, 0.12f, 0.20f, 0.88f, 0.70f, 3, false)
                    .notched().details(false, true)
                    .console(0xFFD2CFC6, 0xFFC2BEB3, 0xFF9C2456, 2).layout(Style.PORTRAIT).model(Style.GB)
                    .screen(0xFF545868, 0xFF4C5432, 0xFF8E9A52).led(RED);
            // Colour handheld (upright): dark notched cart; purple body, dark grey-green screen.
            case "gbc": return cart(0xFF34343C, 0xFF1F1F25, 74, 82, 0.05f, 0.12f, 0.20f, 0.88f, 0.70f, 3, false)
                    .notched().details(false, true)
                    .console(0xFF7A5CC0, 0xFF6A4DAE, 0xFF2A2A33, 2).layout(Style.PORTRAIT).model(Style.GBC)
                    .screen(0xFF22222A, 0xFF242C28, 0xFF6E8178).led(RED);
            // Widescreen handheld, seen from the back; thin light-grey cart (57.5 x 35 mm, so 88 x 53.6) with a grip handle across its top and the label below it.
            case "gba": return cart(0xFFB0B0B8, 0xFF8E8E98, 88, 53.6f, 0.025f, 0.04f, 0.24f, 0.96f, 0.95f, 0, false)
                    .details(false, false)
                    .console(0xFF5452B4, 0xFF3E3C92, 0xFF9D96D6, 2).layout(Style.LANDSCAPE).model(Style.GBA)
                    .screen(0xFF22212B, 0xFF2A2E33, 0xFF56626A).led(GREEN);
            // Colour handheld, black and wide: blue buttons.
            case "gg": return cart(0xFF1D1D20, 0xFF3A3A41, 82, 66, 0.06f, 0.10f, 0.12f, 0.90f, 0.68f, 0, false)
                    .details(false, true)
                    .console(0xFF2A2A30, 0xFF222228, 0xFF2F5BC8, 2).layout(Style.LANDSCAPE).model(Style.GG)
                    .screen(0xFF101013, 0xFF1C2024, 0xFFDDE8EE).led(GREEN);
            // Dual-screen era handheld, shown open with both screens: the card slides label up into Slot 1, behind the lower half under the hinge.
            case "nds": return cart(0xFF3B3B42, 0xFF26262B, 62, 54, 0.08f, 0.10f, 0.10f, 0.90f, 0.70f, 0, false)
                    .details(false, true)
                    .console(0xFFC4C7CD, 0xFFB6B9C0, 0xFF5A5D66, 2).layout(Style.LANDSCAPE).model(Style.NDS)
                    .screen(0xFF2A2C33, 0xFF22252B, 0xFFE6EEF6).led(GREEN);
            // Fantasy console: chunky red pixel cart; a blocky toy of a console in its own bold palette.
            case "pico8": return new Style(Media.CART, 0xFFC8283A, 0xFF7E1426, 0xFF1D2B53,
                    104, 112, 0f, 0.12f, 0.12f, 0.88f, 0.70f, 4, false, true)
                    .console(0xFFFFF1E8, 0xFFC2C3C7, 0xFFFF004D, 2).buttons(Style.RECT).layout(Style.LEFT).led(0xFF00E436).model(Style.PICO8);
            // 32-bit disc, top-loading lid: light grey, round buttons, green light.
            case "psx": return disc(0xFF141416, 0xFF2A2A30)
                    .console(0xFFC8C8CA, 0xFFA2A2A6, 0xFF8A8A90, 2).buttons(Style.ROUND).layout(Style.DISC_LID).led(GREEN).model(Style.PSX);
            // 128-bit disc, top-loading lid: white, orange light.
            case "dreamcast": return disc(0xFFC9CCD2, 0xFF9DA1AA)
                    .console(0xFFEAEAEC, 0xFFC4C4C8, 0xFFB0B0B6, 2).buttons(Style.ROUND).layout(Style.DISC_LID).led(ORANGE).model(Style.DREAMCAST);
            // 8-bit: woodgrain front, black top with silver switches, two joystick ports; no light.
            case "atari2600": return cart(0xFF26262A, 0xFF45454A, 118, 92, 0.05f, 0.08f, 0.12f, 0.92f, 0.70f, 0, false)
                    .details(false, true).console(0xFF2A2A2E, 0xFF151518, 0xFF9A9CA0, 2).layout(Style.FRONT).led(0).model(Style.ATARI2600);
            // 8-bit: black with a silver stripe, angled front, two side ports, red light.
            case "atari7800": return cart(0xFF2A2A2E, 0xFF45454A, 118, 100, 0.05f, 0.08f, 0.12f, 0.92f, 0.70f, 0, false)
                    .details(false, true).console(0xFF2E2E33, 0xFF1A1A1E, 0xFFB7B9BD, 2).layout(Style.FRONT).led(0xFFFF3B30).model(Style.ATARI7800);
            // 16-bit: small pale box, a single controller port, a thin HuCard.
            case "tg16": return cart(0xFF3A3A40, 0xFF55555C, 108, 64, 0.03f, 0.06f, 0.12f, 0.94f, 0.72f, 3, false)
                    .details(false, false).console(0xFFCFD0D2, 0xFF9FA0A3, 0xFF2A2A2E, 2).layout(Style.FRONT).led(0xFFFF3B30).model(Style.TG16);
            // 32-bit 3D: a red tabletop visor on a stand, cartridge in the top; red light.
            case "virtualboy": return cart(0xFF8E1419, 0xFFB0282C, 92, 96, 0.04f, 0.08f, 0.12f, 0.92f, 0.70f, 0, false)
                    .details(false, true).console(0xFFC4161C, 0xFF7A0E12, 0xFF2A0608, 2).layout(Style.FRONT).led(0xFFFF3B30).model(Style.VIRTUALBOY);
            // Add-on: a black rounded mushroom with its own cart slot on top.
            case "sega32x": return cart(0xFF1D1D20, 0xFF3A3A41, 118, 110, 0.05f, 0.09f, 0.10f, 0.91f, 0.66f, 4, false)
                    .details(false, true).console(0xFF202024, 0xFF0E0E10, 0xFF3C3C44, 2).layout(Style.FRONT).led(0).model(Style.SEGA32X);
            // 32-bit disc, top-loading lid: sleek black, one controller port, green light.
            case "3do": return disc(0xFF141416, 0xFF2A2A30)
                    .console(0xFF242428, 0xFF0F0F12, 0xFF8A8A90, 2).buttons(Style.ROUND).layout(Style.DISC_LID).led(0xFF3BD16F).model(Style.THREEDO);
            // CD add-on, top-loading lid: a low grey slab, red light.
            case "segacd": return disc(0xFF9DA0A6, 0xFF74777D)
                    .console(0xFF54575E, 0xFF303237, 0xFFB7BAC0, 2).buttons(Style.ROUND).layout(Style.DISC_LID).led(0xFFFF3B30).model(Style.SEGACD);
            // 32-bit disc, top-loading lid: black and ribbed, two controller ports, red light.
            case "saturn": return disc(0xFF1A1A1E, 0xFF303036)
                    .console(0xFF26262B, 0xFF121214, 0xFF55555C, 2).buttons(Style.ROUND).layout(Style.DISC_LID).led(0xFFFF3B30).model(Style.SATURN);
            // Pocket colour handheld: small and rounded, a thumbstick and two round buttons.
            case "ngpc": return cart(0xFF3A3A42, 0xFF24242A, 58, 60, 0.08f, 0.12f, 0.14f, 0.88f, 0.70f, 0, false)
                    .details(false, true).console(0xFF2C3E6E, 0xFF223058, 0xFFE8B23C, 2).layout(Style.PORTRAIT).model(Style.NGPC)
                    .screen(0xFF101013, 0xFF1A1E22, 0xFFDDE8EE).led(0xFF3BD16F);
            // Big landscape handheld: black with rounded ends, a central screen.
            case "lynx": return cart(0xFF1D1D20, 0xFF3A3A41, 68, 56, 0.06f, 0.10f, 0.12f, 0.90f, 0.66f, 0, false)
                    .details(false, true).console(0xFF26262B, 0xFF18181C, 0xFF9A9CA0, 2).layout(Style.LANDSCAPE).model(Style.LYNX)
                    .screen(0xFF101013, 0xFF1C2024, 0xFFDDE8EE).led(0xFFFF3B30);
            // Glossy landscape handheld: a large central screen; the UMD caddy flips in.
            case "psp": return cart(0xFF17171A, 0xFF35353B, 58, 54, 0.12f, 0.14f, 0.14f, 0.86f, 0.70f, 0, false)
                    .details(false, true).console(0xFF1A1A1E, 0xFF0C0C0E, 0xFFBFC2C8, 2).layout(Style.LANDSCAPE).model(Style.PSP)
                    .screen(0xFF0C0C0F, 0xFF161A1E, 0xFF5FB0E8).led(0xFF3BD16F);
            // Arcade: a small upright cabinet; a coin drops into the slot.
            case "arcade": return cart(0xFFC8A83C, 0xFF8A7020, 60, 60, 0f, 0.1f, 0.1f, 0.9f, 0.9f, 0, false)
                    .details(false, false).console(0xFF2A2E46, 0xFF15182A, 0xFFE23C3C, 2).layout(Style.FRONT).led(0xFFFF3B30).model(Style.ARCADE);
            default: return cart(0xFF85858C, 0xFF5A5A62, 120, 130, 0.06f, 0.12f, 0.14f, 0.88f, 0.70f, 4, false)
                    .details(false, true);
        }
    }

}
