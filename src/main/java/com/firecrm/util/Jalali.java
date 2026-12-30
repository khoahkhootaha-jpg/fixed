package com.firecrm.util;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** تبدیل تاریخ میلادی و شمسی (الگوریتم jalaali) + ابزارهای تاریخ شمسی */
public final class Jalali {

    private static final int[] BREAKS = {-61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181, 1210,
            1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178};

    private Jalali() {}

    private static int div(int a, int b) { return a / b; }
    private static int mod(int a, int b) { return a - b * div(a, b); }

    /** [leap, gy, march] */
    private static int[] jalCal(int jy) {
        int gy = jy + 621;
        int leapJ = -14;
        int jp = BREAKS[0];
        int jump = 0;
        for (int i = 1; i < BREAKS.length; i++) {
            int jm = BREAKS[i];
            jump = jm - jp;
            if (jy < jm) break;
            leapJ += div(jump, 33) * 8 + div(mod(jump, 33), 4);
            jp = jm;
        }
        int n = jy - jp;
        leapJ += div(n, 33) * 8 + div(mod(n, 33) + 3, 4);
        if (mod(jump, 33) == 4 && jump - n == 4) leapJ += 1;
        int leapG = div(gy, 4) - div((div(gy, 100) + 1) * 3, 4) - 150;
        int march = 20 + leapJ - leapG;
        if (jump - n < 6) n = n - jump + div(jump + 4, 33) * 33;
        int leap = mod(mod(n + 1, 33) - 1, 4);
        if (leap == -1) leap = 4;
        return new int[]{leap, gy, march};
    }

    /** روز شماره مطلق میلادی */
    private static int g2d(int gy, int gm, int gd) {
        int d = div((gy + div(gm - 8, 6) + 100100) * 1461, 4) + div(153 * mod(gm + 9, 12) + 2, 5) + gd - 34840408;
        d = d - div(div(gy + 100100 + div(gm - 8, 6), 100) * 3, 4) + 752;
        return d;
    }

    /** [gy, gm, gd] از روز شماره */
    private static int[] d2g(int d) {
        int j = 4 * d + 139361631;
        j = j + div(div(4 * d + 183187720, 146097) * 3, 4) * 4 - 3908;
        int i = div(mod(j, 1461), 4) * 5 + 308;
        int gd = div(mod(i, 153), 5) + 1;
        int gm = mod(div(i, 153), 12) + 1;
        int gy = div(j, 1461) - 100100 + div(8 - gm, 6);
        return new int[]{gy, gm, gd};
    }

    private static int j2d(int jy, int jm, int jd) {
        int[] r = jalCal(jy);
        return g2d(r[1], 3, r[2] + (jm - 1) * 31 - div(jm, 7) * (jm - 7) + jd - 1);
    }

    private static int[] d2j(int d) {
        int gy = d2g(d)[0];
        int jy = gy - 621;
        int[] r = jalCal(jy);
        int jdn1f = g2d(gy, 3, r[2]);
        int k = d - jdn1f;
        if (k >= 0) {
            if (k <= 185) return new int[]{jy, 1 + div(k, 31), mod(k, 31) + 1};
            k -= 186;
        } else {
            jy -= 1;
            k += 179;
            if (r[0] == 1) k += 1;
        }
        return new int[]{jy, 7 + div(k, 30), mod(k, 30) + 1};
    }

    public static boolean isLeap(int jy) { return jalCal(jy)[0] == 0; }

    public static int monthLength(int jy, int jm) {
        if (jm <= 6) return 31;
        if (jm <= 11) return 30;
        return isLeap(jy) ? 30 : 29;
    }

    /** [jy, jm, jd] از LocalDate */
    public static int[] from(LocalDate g) {
        return d2j(g2d(g.getYear(), g.getMonthValue(), g.getDayOfMonth()));
    }

    /** LocalDate از تاریخ شمسی */
    public static LocalDate toGregorian(int jy, int jm, int jd) {
        int[] g = d2g(j2d(jy, jm, jd));
        return LocalDate.of(g[0], g[1], g[2]);
    }

    public static String format(int jy, int jm, int jd) {
        return String.format("%04d/%02d/%02d", jy, jm, jd);
    }

    public static String format(int[] j) { return format(j[0], j[1], j[2]); }

    /** رشته شمسی امروز، مثل 1403/05/21 */
    public static String today() { return format(from(LocalDate.now())); }

    /** تبدیل LocalDate به رشته شمسی */
    public static String toJalaliStr(LocalDate g) { return format(from(g)); }

    /** تبدیل رشته شمسی 1403/05/12 به LocalDate */
    public static LocalDate parse(String s) {
        if (s == null || s.isBlank()) return null;
        String[] p = s.trim().split("[/\\-.]");
        if (p.length != 3) return null;
        try {
            return toGregorian(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        } catch (Exception e) { return null; }
    }

    public static String[] monthNames = {"فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};

    public static String monthName(int m) { return monthNames[m - 1]; }

    public static String weekdayName(LocalDate g) {
        DayOfWeek w = g.getDayOfWeek();
        switch (w) {
            case SATURDAY: return "شنبه";
            case SUNDAY: return "یکشنبه";
            case MONDAY: return "دوشنبه";
            case TUESDAY: return "سه‌شنبه";
            case WEDNESDAY: return "چهارشنبه";
            case THURSDAY: return "پنجشنبه";
            default: return "جمعه";
        }
    }

    /** روز جاری ماه شمسی (برای گزارش ماهانه) */
    public static int currentJalaliMonth() { return from(LocalDate.now())[1]; }

    public static int currentJalaliYear() { return from(LocalDate.now())[0]; }
}
