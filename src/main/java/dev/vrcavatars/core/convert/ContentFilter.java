package dev.vrcavatars.core.convert;

import java.util.regex.Pattern;

/**
 * Decides what never reaches the converted file: add-on systems for sexual content (DPS/TPS/SPS), their menus and clips.
 * Everything else in a package is kept. Same rule as AvatarCam.
 */
public final class ContentFilter {
    private static Pattern p(String s) {
        return Pattern.compile(s, Pattern.CASE_INSENSITIVE);
    }

    private static final String WORD = "(?<![a-z0-9])(dps|tps|sps)(?![a-z0-9])";
    private static final Pattern OBJECT = p(WORD + "|__dps|tps_|penetrat|orifice|tvf-|knaughty|hotdogger|raliv|\\bpeen\\b|penis|genital|vagin|\\bpussy|dildo|\\bcock\\b|\\bcum\\b");
    private static final Pattern MENU = p(OBJECT.pattern() + "|kink|sheath|throb");
    private static final Pattern CLIP = p(OBJECT.pattern() + "|(ass|feet|foot|hand|blow|boob|thigh|tit)job|\\bsex\\b|\\bthrob");
    private static final Pattern COVER = p("^(no[ _-]?nipples?|nipples?[ _-]?off|nip[ _-]?piercings?[ _-]?off)$");
    private static final Pattern SHAPE = p(OBJECT.pattern() + "|\\bnip(ple)?s?\\b|buldge|bulge|erect");
    private static final Pattern LOWER = p("pants|\\bpant\\b|shorts|jock|boxer|briefs|underwear|panties|skirt|trouser|jeans|legging|swim|bottoms|bodysuit|thong|dress");
    private static final Pattern BRA = p("\\bbra\\b|bikini|bralet|binder|pasties");
    private static final Pattern UPPER = p("shirt|sweater|hoodie|bodysuit|crop|tank ?top|dress|tube ?top|corset|swimsuit");
    private static final Pattern TRIM = p("strap(?!_)|ties|belt|chain");

    public static boolean object(String name) {
        return OBJECT.matcher(name).find();
    }

    public static boolean menu(String text) {
        return MENU.matcher(text).find();
    }

    public static boolean clip(String path) {
        return CLIP.matcher(path).find();
    }

    public static boolean shape(String name) {
        return !cover(name) && SHAPE.matcher(name).find();
    }

    /** Shapes that cover the body; fixed at full weight. */
    public static boolean cover(String name) {
        return COVER.matcher(name).find();
    }

    public static boolean lowerGarment(String name) {
        return LOWER.matcher(name).find() && !TRIM.matcher(name).find();
    }

    public static boolean bra(String name) {
        return BRA.matcher(name).find();
    }

    public static boolean upperGarment(String name) {
        return (bra(name) || UPPER.matcher(name).find()) && !TRIM.matcher(name).find();
    }

    private ContentFilter() {
    }
}
