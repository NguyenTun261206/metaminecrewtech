package vn.metamindcrew.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.http.ApiException;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kiểm tra WebAuthn (passkey) phía máy chủ, không dùng thư viện ngoài:
 * giải mã CBOR tối thiểu, đọc authenticatorData, khóa COSE (ES256 / RS256) và xác minh chữ ký.
 * Chỉ nhận attestation "none" (không kiểm tra hãng thiết bị) — đủ cho đăng nhập, như đa số website.
 */
public final class Passkeys {
    private Passkeys() {}

    static final ObjectMapper JSON = new ObjectMapper();
    static final SecureRandom RNG = new SecureRandom();

    public static String b64u(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    public static byte[] unb64u(String s) {
        if (s == null) throw ApiException.badRequest("Thiếu dữ liệu passkey");
        try { return Base64.getUrlDecoder().decode(s.replace('+', '-').replace('/', '_').replace("=", "")); }
        catch (IllegalArgumentException e) { throw ApiException.badRequest("Dữ liệu passkey không hợp lệ"); }
    }
    public static String newChallenge() { byte[] b = new byte[32]; RNG.nextBytes(b); return b64u(b); }
    static byte[] sha256(byte[] b) {
        try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ---------------- CBOR tối thiểu (RFC 8949): số, chuỗi byte, chuỗi, mảng, map ----------------
    static final class Cbor {
        final byte[] d; int p;
        Cbor(byte[] d, int p) { this.d = d; this.p = p; }
        long len(int info) {
            if (info < 24) return info;
            int n = info == 24 ? 1 : info == 25 ? 2 : info == 26 ? 4 : info == 27 ? 8 : -1;
            if (n < 0) throw ApiException.badRequest("CBOR không hỗ trợ");
            long v = 0;
            for (int i = 0; i < n; i++) v = (v << 8) | (d[p++] & 0xff);
            return v;
        }
        Object read() {
            if (p >= d.length) throw ApiException.badRequest("CBOR thiếu dữ liệu");
            int b = d[p++] & 0xff, major = b >> 5, info = b & 31;
            switch (major) {
                case 0: return len(info);
                case 1: return -1 - len(info);
                case 2: { int n = (int) len(info); byte[] o = java.util.Arrays.copyOfRange(d, p, p + n); p += n; return o; }
                case 3: { int n = (int) len(info); String s = new String(d, p, n, StandardCharsets.UTF_8); p += n; return s; }
                case 4: { int n = (int) len(info); List<Object> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(read()); return l; }
                case 5: { int n = (int) len(info); Map<Object, Object> m = new LinkedHashMap<>(); for (int i = 0; i < n; i++) { Object k = read(); m.put(k, read()); } return m; }
                case 7: if (info == 20) return false; if (info == 21) return true; if (info == 22) return null;
                default: throw ApiException.badRequest("CBOR không hỗ trợ");
            }
        }
    }

    /** authenticatorData đã tách. */
    public record AuthData(byte[] rpIdHash, int flags, long signCount, byte[] credId, PublicKey key, int alg, String keyB64) {}

    static AuthData parseAuthData(byte[] a, boolean expectCredential) {
        if (a.length < 37) throw ApiException.badRequest("authenticatorData quá ngắn");
        byte[] rp = java.util.Arrays.copyOfRange(a, 0, 32);
        int flags = a[32] & 0xff;
        long count = ByteBuffer.wrap(a, 33, 4).getInt() & 0xffffffffL;
        if (!expectCredential) return new AuthData(rp, flags, count, null, null, 0, null);
        if ((flags & 0x40) == 0) throw ApiException.badRequest("Thiếu khóa của passkey");
        int p = 37 + 16;
        int n = ((a[p] & 0xff) << 8) | (a[p + 1] & 0xff);
        p += 2;
        byte[] credId = java.util.Arrays.copyOfRange(a, p, p + n);
        p += n;
        @SuppressWarnings("unchecked") Map<Object, Object> cose = (Map<Object, Object>) new Cbor(a, p).read();
        long kty = num(cose.get(1L)), alg = num(cose.get(3L));
        try {
            PublicKey key;
            if (kty == 2 && alg == -7) {
                if (num(cose.get(-1L)) != 1) throw ApiException.badRequest("Chỉ hỗ trợ đường cong P-256");
                AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
                ap.init(new ECGenParameterSpec("secp256r1"));
                ECParameterSpec spec = ap.getParameterSpec(ECParameterSpec.class);
                ECPoint pt = new ECPoint(new BigInteger(1, (byte[]) cose.get(-2L)), new BigInteger(1, (byte[]) cose.get(-3L)));
                key = KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(pt, spec));
            } else if (kty == 3 && alg == -257) {
                key = KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1, (byte[]) cose.get(-1L)), new BigInteger(1, (byte[]) cose.get(-2L))));
            } else throw ApiException.badRequest("Loại khóa passkey chưa hỗ trợ (cần ES256 hoặc RS256)");
            return new AuthData(rp, flags, count, credId, key, (int) alg, Base64.getEncoder().encodeToString(key.getEncoded()));
        } catch (ApiException e) { throw e; }
        catch (Exception e) { throw ApiException.badRequest("Khóa passkey không hợp lệ"); }
    }

    static long num(Object o) { return o instanceof Number n ? n.longValue() : Long.MIN_VALUE; }

    /** Đọc clientDataJSON, kiểm tra loại, trả origin và challenge. */
    public static String[] clientData(byte[] raw, String type) {
        try {
            JsonNode c = JSON.readTree(raw);
            if (!type.equals(c.path("type").asText())) throw ApiException.badRequest("Sai loại thao tác passkey");
            String origin = c.path("origin").asText("");
            if (!originAllowed(origin)) throw new ApiException(403, "Passkey tạo từ trang không được phép: " + origin);
            return new String[]{origin, c.path("challenge").asText("")};
        } catch (ApiException e) { throw e; }
        catch (Exception e) { throw ApiException.badRequest("clientDataJSON không hợp lệ"); }
    }

    /** Trang được phép: danh sách CORS, SITE_URL, hoặc máy cục bộ khi phát triển. */
    public static boolean originAllowed(String origin) {
        if (origin == null || origin.isBlank()) return false;
        String o = origin.toLowerCase(Locale.ROOT).replaceAll("/+$", "");
        try {
            String host = URI.create(o).getHost();
            if (host == null) return false;
            if (host.equals("localhost") || host.equals("127.0.0.1")) return true;
            if (!o.startsWith("https://")) return false;
        } catch (Exception e) { return false; }
        for (String c : AppConfig.get().corsOrigins) if (c.toLowerCase(Locale.ROOT).replaceAll("/+$", "").equals(o)) return true;
        String site = AppConfig.env("SITE_URL");
        return site != null && site.toLowerCase(Locale.ROOT).replaceAll("/+$", "").equals(o);
    }

    static void checkRp(byte[] rpIdHash, String origin) {
        String host = URI.create(origin).getHost().toLowerCase(Locale.ROOT);
        // rpId mặc định là tên miền của trang; cũng nhận tên miền cha (trừ tên miền cấp cao nhất như "vn").
        String[] parts = host.split("\\.");
        for (int i = 0; i < Math.max(1, parts.length - 1); i++) {
            String h = String.join(".", java.util.Arrays.copyOfRange(parts, i, parts.length));
            if (MessageDigest.isEqual(rpIdHash, sha256(h.getBytes(StandardCharsets.UTF_8)))) return;
        }
        throw ApiException.badRequest("Passkey không thuộc trang này");
    }

    /** Đăng ký: trả dữ liệu khóa đã kiểm tra. */
    public static AuthData verifyRegistration(byte[] clientDataJson, byte[] attestationObject, String origin) {
        @SuppressWarnings("unchecked") Map<Object, Object> att = (Map<Object, Object>) new Cbor(attestationObject, 0).read();
        Object ad = att.get("authData");
        if (!(ad instanceof byte[])) throw ApiException.badRequest("attestationObject thiếu authData");
        AuthData a = parseAuthData((byte[]) ad, true);
        checkRp(a.rpIdHash(), origin);
        if ((a.flags() & 0x01) == 0) throw ApiException.badRequest("Thiết bị chưa xác nhận có người dùng");
        return a;
    }

    /** Đăng nhập: kiểm chữ ký bằng khóa đã lưu, trả signCount mới. */
    public static long verifyAssertion(byte[] clientDataJson, byte[] authenticatorData, byte[] signature, String keyB64, int alg, String origin) {
        AuthData a = parseAuthData(authenticatorData, false);
        checkRp(a.rpIdHash(), origin);
        if ((a.flags() & 0x01) == 0) throw ApiException.badRequest("Thiết bị chưa xác nhận có người dùng");
        try {
            String kt = alg == -7 ? "EC" : "RSA";
            PublicKey key = KeyFactory.getInstance(kt).generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(keyB64)));
            Signature s = Signature.getInstance(alg == -7 ? "SHA256withECDSA" : "SHA256withRSA");
            s.initVerify(key);
            ByteArrayOutputStream msg = new ByteArrayOutputStream();
            msg.write(authenticatorData);
            msg.write(sha256(clientDataJson));
            s.update(msg.toByteArray());
            if (!s.verify(signature)) throw new ApiException(401, "Chữ ký passkey không đúng");
        } catch (ApiException e) { throw e; }
        catch (Exception e) { throw new ApiException(401, "Chữ ký passkey không đúng"); }
        return a.signCount();
    }
}
