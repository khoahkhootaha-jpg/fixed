package com.firecrm.util;

/** قالب‌بندی مبالغ تومان و ارقام فارسی */
public final class Fmt {

    private Fmt() {}

    /** 12500000 -> "12,500,000" */
    public static String money(long v) {
        boolean neg = v < 0;
        String s = String.valueOf(Math.abs(v));
        StringBuilder b = new StringBuilder();
        int c = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            b.insert(0, s.charAt(i));
            c++;
            if (c % 3 == 0 && i > 0) b.insert(0, ',');
        }
        return (neg ? "-" : "") + b;
    }

    /** با پسوند تومان */
    public static String moneyT(long v) { return money(v) + " تومان"; }

    /** تبدیل ارقام لاتین به فارسی برای نمایش */
    public static String fa(String s) {
        if (s == null) return "";
        char[] d = {'۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'};
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '0' && ch <= '9') b.append(d[ch - '0']);
            else b.append(ch);
        }
        return b.toString();
    }

    /** تبدیل ارقام فارسی/عربی به لاتین */
    public static String latin(String s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '۰' && ch <= '۹') b.append((char) ('0' + ch - '۰'));
            else if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + ch - '٠'));
            else b.append(ch);
        }
        return b.toString().replace(",", "").trim();
    }

    /** پارس رشته مبلغ (با جداکننده هزارگان یا ارقام فارسی) */
    public static long parseMoney(String s) {
        String l = latin(s);
        if (l == null || l.isEmpty()) return 0;
        try { return Long.parseLong(l); } catch (Exception e) { return 0; }
    }

    /** درصدها */
    public static String pct(long part, long total) {
        if (total == 0) return "0%";
        return String.format("%.1f%%", part * 100.0 / total);
    }
}
