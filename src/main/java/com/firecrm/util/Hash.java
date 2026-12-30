package com.firecrm.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** هش امن رمز عبور با نمک تصادفی */
public final class Hash {

    private Hash() {}

    public static String salt() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return hex(b);
    }

    public static String hash(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            return hex(md.digest(password.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** فرمت ذخیره در پایگاه: salt$hash */
    public static String encode(String password) {
        String salt = salt();
        return salt + "$" + hash(password, salt);
    }

    public static boolean verify(String password, String stored) {
        if (stored == null || !stored.contains("$")) return false;
        String[] p = stored.split("\\$", 2);
        return hash(password, p[0]).equals(p[1]);
    }

    private static String hex(byte[] bytes) {
        StringBuilder b = new StringBuilder();
        for (byte x : bytes) b.append(String.format("%02x", x));
        return b.toString();
    }
}
