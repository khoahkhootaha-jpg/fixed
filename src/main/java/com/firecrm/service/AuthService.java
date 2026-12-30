package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Hash;

import java.util.List;
import java.util.Map;

/** احراز هویت، مدیریت کاربران و ثبت تاریخچه فعالیت */
public final class AuthService {

    private AuthService() {}

    public static M.User current;

    public static M.User login(String username, String password) {
        Map<String, Object> r = Database.row(
                "SELECT * FROM users WHERE username=? AND active=1", username.trim());
        if (r == null) return null;
        M.User u = M.User.from(r);
        if (!Hash.verify(password, u.pass)) return null;
        current = u;
        log("ورود", "ورود موفق کاربر " + u.username);
        return u;
    }

    public static void logout() {
        if (current != null) log("خروج", "خروج کاربر " + current.username);
        current = null;
    }

    public static void log(String action, String details) {
        try {
            long uid = current != null ? current.id : 0;
            String uname = current != null ? current.username : "system";
            Database.update("INSERT INTO activity_log(user_id,username,action,details) VALUES(?,?,?,?)",
                    uid, uname, action, details);
        } catch (Exception ignored) {}
    }

    public static List<M.User> users() {
        List<M.User> out = new java.util.ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM users ORDER BY id")) out.add(M.User.from(r));
        return out;
    }

    public static void addUser(String username, String password, String fullName, String role) {
        Database.update("INSERT INTO users(username,pass,full_name,role,created_at) VALUES(?,?,?,?,datetime('now','localtime'))",
                username, Hash.encode(password), fullName, role);
        log("مدیریت کاربر", "ایجاد کاربر " + username + " با نقش " + role);
    }

    public static void changePassword(long userId, String newPassword) {
        Database.update("UPDATE users SET pass=? WHERE id=?", Hash.encode(newPassword), userId);
        log("مدیریت کاربر", "تغییر رمز کاربر شناسه " + userId);
    }

    public static void setActive(long userId, boolean active) {
        Database.update("UPDATE users SET active=? WHERE id=?", active ? 1 : 0, userId);
        log("مدیریت کاربر", "تغییر وضعیت کاربر شناسه " + userId);
    }

    public static boolean isAdmin() { return current != null && current.isAdmin(); }

    /** عملیات حساس فقط برای مدیر */
    public static void requireAdmin() {
        if (!isAdmin()) throw new RuntimeException("این عملیات فقط برای مدیر سیستم مجاز است.");
    }

    public static List<Map<String, Object>> recentActivity(int limit) {
        return Database.rows("SELECT * FROM activity_log ORDER BY id DESC LIMIT ?", limit);
    }
}
