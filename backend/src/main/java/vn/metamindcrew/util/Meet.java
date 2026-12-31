package vn.metamindcrew.util;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;

/** Phòng họp trực tuyến Jitsi Meet (miễn phí, không cần tài khoản): sinh link khó đoán. */
public final class Meet {
    private Meet() {}

    private static final SecureRandom RNG = new SecureRandom();

    public static String link(String name) {
        String s = Normalizer.normalize(name == null ? "hop" : name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D').replaceAll("[^A-Za-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (s.length() > 30) s = s.substring(0, 30).replaceAll("-$", "");
        if (s.isEmpty()) s = "Hop";
        String abc = "abcdefghijkmnpqrstuvwxyz23456789";
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < 8; i++) r.append(abc.charAt(RNG.nextInt(abc.length())));
        String base = vn.metamindcrew.config.AppConfig.env("JITSI_BASE");
        if (base == null || base.isBlank()) base = "https://meet.jit.si";
        return base.replaceAll("/+$", "") + "/MMC-" + s + "-" + r;
    }

    public static boolean isMeetUrl(String u) {
        return u != null && u.toLowerCase(Locale.ROOT).matches("^https://[^\\s\"'<>]{5,290}$");
    }
}
