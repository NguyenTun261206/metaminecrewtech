package vn.metamindcrew.security;

import vn.metamindcrew.config.AppConfig;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Mã hóa bí mật lưu trong CSDL (khóa API AI) bằng AES-256-GCM, như utils/secretBox.js của HHT Tuyển sinh.
 * Khóa mã hóa suy ra từ SECRET_ENCRYPTION_KEY (mặc định APP_SECRET/JWT_SECRET) — đổi biến này thì khóa cũ không giải mã được.
 */
public final class SecretBox {
    private static final SecureRandom RNG = new SecureRandom();

    private SecretBox() {}

    private static byte[] key() {
        try {
            return MessageDigest.getInstance("SHA-256").digest(("mmc-secret-box|" + AppConfig.get().encryptionSecret).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return "v1:" + Base64.getEncoder().encodeToString(ByteBuffer.allocate(12 + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException("Không mã hóa được", e);
        }
    }

    public static String decrypt(String box) {
        try {
            if (box == null || !box.startsWith("v1:")) return null;
            byte[] all = Base64.getDecoder().decode(box.substring(3));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null; // khóa mã hóa đã đổi -> coi như mất khóa API
        }
    }
}
