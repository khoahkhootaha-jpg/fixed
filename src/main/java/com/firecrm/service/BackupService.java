package com.firecrm.service;

import com.firecrm.db.Database;

import java.io.File;

/** پشتیبان‌گیری دستی و خودکار و بازیابی اطلاعات */
public final class BackupService {

    private BackupService() {}

    /** پشتیبان خودکار هنگام بستن برنامه */
    public static void autoBackup() {
        try { Database.backup(); } catch (Exception ignored) {}
    }

    /** پشتیبان دستی در مسیر انتخابی کاربر */
    public static String backupTo(File dest) {
        String path = Database.backupTo(dest);
        AuthService.log("پشتیبان‌گیری", "تهیه نسخه پشتیبان در " + path);
        return path;
    }

    public static String autoBackupNow() {
        String path = Database.backup();
        AuthService.log("پشتیبان‌گیری", "نسخه پشتیبان خودکار در " + path);
        return path;
    }

    public static void restore(File src) {
        Database.restore(src);
        AuthService.log("بازیابی", "بازیابی اطلاعات از " + src.getAbsolutePath());
    }

    public static File[] backups() {
        File d = new File(Database.dir(), "backups");
        File[] f = d.listFiles((dir, name) -> name.endsWith(".db"));
        if (f == null) return new File[0];
        java.util.Arrays.sort(f, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return f;
    }
}
