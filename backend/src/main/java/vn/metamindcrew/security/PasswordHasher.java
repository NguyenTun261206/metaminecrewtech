package vn.metamindcrew.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Băm mật khẩu bằng PBKDF2-HMAC-SHA256 (có muối ngẫu nhiên).
 * Định dạng lưu: pbkdf2$<số vòng>$<muối base64>$<hash base64>
 */
public final class PasswordHasher {
    private static final int ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RNG = new SecureRandom();
    /** Như temporaryPassword() của HHT Tuyển sinh: chữ thường dễ đọc qua điện thoại, bỏ ký tự dễ nhầm (l/1, o/0). */
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

    private PasswordHasher() {}

    public static String hash(String password) {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        byte[] dk = derive(password.toCharArray(), salt, ITERATIONS);
        return "pbkdf2$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(dk);
    }

    public static boolean verify(String password, String stored) {
        if (password == null || stored == null) return false;
        String[] p = stored.split("\\$");
        if (p.length != 4 || !"pbkdf2".equals(p[0])) return false;
        int it = Integer.parseInt(p[1]);
        byte[] salt = Base64.getDecoder().decode(p[2]);
        byte[] expected = Base64.getDecoder().decode(p[3]);
        byte[] actual = derive(password.toCharArray(), salt, it);
        return MessageDigest.isEqual(expected, actual);
    }

    /** Sinh mật khẩu tạm thời dễ đọc (dùng khi Admin cấp lại mật khẩu). */
    public static String randomPassword(int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.max(8, len - 2); i++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
        return sb.append(10 + RNG.nextInt(90)).toString(); // luôn có số ở cuối
    }

    /** Mật khẩu tạm theo độ dài tối thiểu đang cấu hình. */
    public static String temporaryPassword() {
        return randomPassword(Math.max(12, vn.metamindcrew.service.SettingsService.integer("password_min_length", 8) + 2));
    }

    /** Kiểm tra độ mạnh tối thiểu: ≥ 8 ký tự, có chữ và số. */
    public static String validate(String pw) {
        int min = vn.metamindcrew.service.SettingsService.integer("password_min_length", 8);
        if (pw == null || pw.length() < min) return "Mật khẩu tối thiểu " + min + " ký tự";
        if (pw.length() > 128) return "Mật khẩu quá dài";
        if (!pw.matches(".*[A-Za-zÀ-ỹ].*") || !pw.matches(".*\\d.*")) return "Mật khẩu cần có cả chữ và số";
        return null;
    }

    private static byte[] derive(char[] pw, byte[] salt, int it) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pw, salt, it, KEY_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
