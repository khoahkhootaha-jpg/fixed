package com.firecrm.db;

import com.firecrm.util.Hash;
import com.firecrm.util.Jalali;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** هسته پایگاه داده SQLite: اتصال، اسکیما، کمکی‌های SQL، پشتیبان‌گیری و بازیابی */
public final class Database {

    private static Connection conn;
    public static String dataDir = System.getProperty("firecrm.data", null);

    private Database() {}

    /** پوشه اختصاصی داده‌ها کنار فایل اجرایی برنامه */
    public static String dir() {
        if (dataDir != null) return dataDir;
        try {
            File jar = new File(Database.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File base = jar.getParentFile();
            if (base != null && (base.getName().equals("target") || base.getName().equals("bin"))) {
                // در محیط توسعه: کنار ریشه پروژه
                File p = base.getParentFile();
                if (p != null && new File(p, "pom.xml").exists()) return new File(p, "data").getPath();
            }
            if (base != null) return new File(base, "data").getPath();
        } catch (Exception ignored) {}
        return new File("data").getPath();
    }

    public static synchronized Connection get() {
        try {
            if (conn != null && !conn.isClosed()) return conn;
            File d = new File(dir());
            if (!d.exists()) d.mkdirs();
            conn = DriverManager.getConnection("jdbc:sqlite:" + new File(d, "firecrm.db").getAbsolutePath());
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys=ON");
                st.execute("PRAGMA journal_mode=WAL");
            }
            initSchema();
            migrateBranding();
            return conn;
        } catch (Exception e) {
            throw new RuntimeException("خطا در اتصال به پایگاه داده: " + e.getMessage(), e);
        }
    }

    /** مهاجرت برندینگ: در پایگاه‌های قدیمی، نام پیش‌فرض/خالی به نام رسمی مجموعه به‌روزرسانی می‌شود */
    private static void migrateBranding() {
        try {
            Object cur = scalar("SELECT value FROM settings WHERE key='store_name'");
            String s = cur == null ? "" : String.valueOf(cur);
            if (s.isBlank() || s.equals("فروشگاه تجهیزات ایمنی و آتش‌نشانی ایمن‌سازان")) {
                update("INSERT OR REPLACE INTO settings(key,value) VALUES('store_name','فروشگاه طاها ایمن گستر شمال')");
                Object ph = scalar("SELECT value FROM settings WHERE key='store_phone'");
                if (ph == null || String.valueOf(ph).equals("021-33445566"))
                    update("INSERT OR REPLACE INTO settings(key,value) VALUES('store_phone','')");
                Object ad = scalar("SELECT value FROM settings WHERE key='store_address'");
                if (ad == null || String.valueOf(ad).contains("ایمن‌سازان"))
                    update("INSERT OR REPLACE INTO settings(key,value) VALUES('store_address','')");
                Object ec = scalar("SELECT value FROM settings WHERE key='store_economic_code'");
                if (ec == null || String.valueOf(ec).equals("411223344"))
                    update("INSERT OR REPLACE INTO settings(key,value) VALUES('store_economic_code','')");
            }
        } catch (Throwable t) { System.err.println("مهاجرت نام فروشگاه: " + t); }
    }

    // ================= کمکی‌های SQL =================

    public static int update(String sql, Object... p) {
        try (PreparedStatement ps = get().prepareStatement(sql)) {
            bind(ps, p);
            return ps.executeUpdate();
        } catch (SQLException e) { throw new RuntimeException("خطای پایگاه داده: " + e.getMessage(), e); }
    }

    /** درج و بازگرداندن شناسه تولیدشده */
    public static long insert(String sql, Object... p) {
        try (PreparedStatement ps = get().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, p);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getLong(1) : -1;
            }
        } catch (SQLException e) { throw new RuntimeException("خطای پایگاه داده: " + e.getMessage(), e); }
    }

    public static List<Map<String, Object>> rows(String sql, Object... p) {
        try (PreparedStatement ps = get().prepareStatement(sql)) {
            bind(ps, p);
            try (ResultSet rs = ps.executeQuery()) {
                List<Map<String, Object>> out = new ArrayList<>();
                ResultSetMetaData md = rs.getMetaData();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= md.getColumnCount(); i++) row.put(md.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                    out.add(row);
                }
                return out;
            }
        } catch (SQLException e) { throw new RuntimeException("خطای پایگاه داده: " + e.getMessage(), e); }
    }

    public static Map<String, Object> row(String sql, Object... p) {
        List<Map<String, Object>> r = rows(sql, p);
        return r.isEmpty() ? null : r.get(0);
    }

    public static Object scalar(String sql, Object... p) {
        Map<String, Object> r = row(sql, p);
        if (r == null) return null;
        return r.values().iterator().next();
    }

    public static long scalarLong(String sql, Object... p) {
        Object o = scalar(sql, p);
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    private static void bind(PreparedStatement ps, Object[] p) throws SQLException {
        for (int i = 0; i < p.length; i++) ps.setObject(i + 1, p[i]);
    }

    // ================= تراکنش‌ها =================

    public static void begin() {
        try { get().setAutoCommit(false); } catch (SQLException e) { throw new RuntimeException(e); }
    }
    public static void commit() {
        try { get().commit(); get().setAutoCommit(true); } catch (SQLException e) { throw new RuntimeException(e); }
    }
    public static void rollback() {
        try { get().rollback(); get().setAutoCommit(true); } catch (SQLException e) { throw new RuntimeException(e); }
    }

    // ================= اسکیما =================

    private static void initSchema() {
        String[] ddl = {
            """
CREATE TABLE IF NOT EXISTS users(
                id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, pass TEXT NOT NULL,
                full_name TEXT, role TEXT NOT NULL DEFAULT 'employee', active INTEGER NOT NULL DEFAULT 1, created_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY, value TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS accounts(
                id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
                type TEXT NOT NULL, is_cash INTEGER NOT NULL DEFAULT 0)
""",
            """
CREATE TABLE IF NOT EXISTS customers(
                id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE, full_name TEXT NOT NULL,
                company TEXT, phone TEXT, address TEXT, notes TEXT, created_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS suppliers(
                id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE, name TEXT NOT NULL,
                phone TEXT, address TEXT, notes TEXT, created_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS products(
                id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
                barcode TEXT, category TEXT, unit TEXT DEFAULT 'عدد', buy_price INTEGER NOT NULL DEFAULT 0,
                sell_price INTEGER NOT NULL DEFAULT 0, stock INTEGER NOT NULL DEFAULT 0, min_stock INTEGER DEFAULT 0,
                is_service INTEGER NOT NULL DEFAULT 0, description TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS stock_moves(
                id INTEGER PRIMARY KEY AUTOINCREMENT, product_id INTEGER NOT NULL REFERENCES products(id),
                direction TEXT NOT NULL, qty INTEGER NOT NULL, unit_cost INTEGER DEFAULT 0,
                ref_type TEXT, ref_id INTEGER, date_g TEXT, date_j TEXT, note TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS invoices(
                id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE NOT NULL, type TEXT NOT NULL,
                customer_id INTEGER REFERENCES customers(id), date_g TEXT NOT NULL, date_j TEXT NOT NULL,
                subtotal INTEGER NOT NULL DEFAULT 0, discount INTEGER NOT NULL DEFAULT 0,
                tax_rate INTEGER NOT NULL DEFAULT 0, tax_amount INTEGER NOT NULL DEFAULT 0,
                total INTEGER NOT NULL DEFAULT 0, paid INTEGER NOT NULL DEFAULT 0,
                balance INTEGER NOT NULL DEFAULT 0, payment_method TEXT, status TEXT NOT NULL DEFAULT 'active',
                notes TEXT, cogs INTEGER NOT NULL DEFAULT 0, created_by TEXT, created_at TEXT,
                void_reason TEXT, voided_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS invoice_items(
                id INTEGER PRIMARY KEY AUTOINCREMENT, invoice_id INTEGER NOT NULL REFERENCES invoices(id),
                product_id INTEGER REFERENCES products(id), name TEXT NOT NULL, qty INTEGER NOT NULL,
                unit_price INTEGER NOT NULL, line_total INTEGER NOT NULL)
""",
            """
CREATE TABLE IF NOT EXISTS invoice_revisions(
                id INTEGER PRIMARY KEY AUTOINCREMENT, invoice_id INTEGER NOT NULL REFERENCES invoices(id),
                snapshot TEXT NOT NULL, changed_by TEXT, changed_at TEXT, note TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS payments(
                id INTEGER PRIMARY KEY AUTOINCREMENT, direction TEXT NOT NULL, ref_type TEXT NOT NULL,
                ref_id INTEGER, party_id INTEGER, amount INTEGER NOT NULL, method TEXT,
                account_id INTEGER REFERENCES accounts(id), date_g TEXT, date_j TEXT, note TEXT, created_by TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS journal(
                id INTEGER PRIMARY KEY AUTOINCREMENT, number INTEGER NOT NULL, date_g TEXT NOT NULL,
                date_j TEXT NOT NULL, description TEXT, ref_type TEXT, ref_id INTEGER, created_by TEXT,
                reversed INTEGER NOT NULL DEFAULT 0)
""",
            """
CREATE TABLE IF NOT EXISTS journal_lines(
                id INTEGER PRIMARY KEY AUTOINCREMENT, journal_id INTEGER NOT NULL REFERENCES journal(id),
                account_id INTEGER NOT NULL REFERENCES accounts(id), debit INTEGER NOT NULL DEFAULT 0,
                credit INTEGER NOT NULL DEFAULT 0, customer_id INTEGER, supplier_id INTEGER, memo TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS cheques(
                id INTEGER PRIMARY KEY AUTOINCREMENT, direction TEXT NOT NULL, number TEXT NOT NULL,
                bank TEXT, amount INTEGER NOT NULL, due_date_g TEXT, due_date_j TEXT, status TEXT NOT NULL DEFAULT 'در جریان',
                party_id INTEGER, party_name TEXT, invoice_id INTEGER, account_id INTEGER, note TEXT, created_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS purchases(
                id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE NOT NULL, supplier_id INTEGER REFERENCES suppliers(id),
                date_g TEXT NOT NULL, date_j TEXT NOT NULL, total INTEGER NOT NULL DEFAULT 0, paid INTEGER NOT NULL DEFAULT 0,
                balance INTEGER NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'active',
                notes TEXT, created_by TEXT, created_at TEXT, void_reason TEXT, voided_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS purchase_items(
                id INTEGER PRIMARY KEY AUTOINCREMENT, purchase_id INTEGER NOT NULL REFERENCES purchases(id),
                product_id INTEGER REFERENCES products(id), name TEXT NOT NULL, qty INTEGER NOT NULL,
                unit_cost INTEGER NOT NULL, line_total INTEGER NOT NULL)
""",
            """
CREATE TABLE IF NOT EXISTS extinguishers(
                id INTEGER PRIMARY KEY AUTOINCREMENT, serial TEXT UNIQUE NOT NULL, type TEXT, capacity TEXT,
                weight TEXT, manufacture_date_j TEXT, charge_date_j TEXT, next_service_date_j TEXT,
                next_service_date_g TEXT, status TEXT DEFAULT 'فعال', customer_id INTEGER REFERENCES customers(id),
                location TEXT, notes TEXT, created_at TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS ext_services(
                id INTEGER PRIMARY KEY AUTOINCREMENT, extinguisher_id INTEGER NOT NULL REFERENCES extinguishers(id),
                type TEXT NOT NULL, date_j TEXT, date_g TEXT, cost INTEGER DEFAULT 0,
                next_date_j TEXT, next_date_g TEXT, note TEXT, created_by TEXT)
""",
            """
CREATE TABLE IF NOT EXISTS activity_log(
                id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, username TEXT, action TEXT,
                details TEXT, at TEXT DEFAULT (datetime('now','localtime')))
"""

        };
        try (Statement st = get().createStatement()) {
            for (String s : ddl) st.execute(s);
        } catch (SQLException e) {
            throw new RuntimeException("خطا در ایجاد اسکیمای پایگاه داده: " + e.getMessage(), e);
        }
        seedIfEmpty();
    }

    private static void seedIfEmpty() {
        if (scalarLong("SELECT COUNT(*) FROM users") > 0) return;
        String today = LocalDate.now().toString();
        String tj = Jalali.today();

        update("INSERT INTO users(username,pass,full_name,role,created_at) VALUES(?,?,?,?,?)",
                "admin", Hash.encode("admin123"), "مدیر سیستم", "admin", today);
        update("INSERT INTO users(username,pass,full_name,role,created_at) VALUES(?,?,?,?,?)",
                "employee", Hash.encode("123456"), "کارمند فروش", "employee", today);

        // تنظیمات فروشگاه (تلفن/نشانی/کد اقتصادی را کاربر از بخش تنظیمات وارد می‌کند)
        String[][] settings = {
            {"store_name", "فروشگاه طاها ایمن گستر شمال"},
            {"store_phone", ""},
            {"store_address", ""},
            {"store_economic_code", ""},
            {"tax_enabled", "1"},
            {"tax_rate", "10"},
            {"invoice_prefix", "FS"},
            {"proforma_prefix", "PF"},
            {"purchase_prefix", "PO"},
            {"service_reminder_days", "30"},
            {"theme", "light"}
        };
        for (String[] s : settings) update("INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)", s[0], s[1]);

        // کدینگ حساب‌ها
        Object[][] accounts = {
            {"101", "صندوق", "asset", 1},
            {"102", "بانک", "asset", 1},
            {"103", "موجودی کالا", "asset", 0},
            {"104", "حساب‌های دریافتنی (مشتریان)", "asset", 0},
            {"105", "چک‌های دریافتنی در جریان", "asset", 0},
            {"201", "حساب‌های پرداختنی (تأمین‌کنندگان)", "liability", 0},
            {"202", "چک‌های پرداختنی در جریان", "liability", 0},
            {"203", "مالیات و عوارض پرداختنی", "liability", 0},
            {"301", "سرمایه", "equity", 0},
            {"401", "درآمد فروش", "income", 0},
            {"402", "سایر درآمد", "income", 0},
            {"501", "بهای تمام‌شده کالای فروش‌رفته", "expense", 0},
            {"502", "هزینه‌های عملیاتی", "expense", 0},
            {"503", "تخفیفات فروش", "expense", 0},
            {"504", "خرید کالا", "expense", 0}
        };
        for (Object[] a : accounts)
            update("INSERT INTO accounts(code,name,type,is_cash) VALUES(?,?,?,?)", a[0], a[1], a[2], a[3]);

        // دسته‌ها و کالاهای نمونه
        String[][] products = {
            {"FP-1001", "کپسول آتش‌نشانی پودر و گاز 2 کیلویی", "کپسول آتش‌نشانی", "300000", "420000", "24", "5"},
            {"FP-1002", "کپسول آتش‌نشانی پودر و گاز 6 کیلویی", "کپسول آتش‌نشانی", "850000", "1180000", "15", "5"},
            {"FP-1003", "کپسول آتش‌نشانی پودر و گاز 12 کیلویی", "کپسول آتش‌نشانی", "1600000", "2150000", "8", "3"},
            {"FC-2001", "کپسول آتش‌نشانی گاز CO2 پنج کیلویی", "کپسول آتش‌نشانی", "2300000", "2950000", "6", "3"},
            {"FW-3001", "کپسول آب و گاز 10 لیتری", "کپسول آتش‌نشانی", "950000", "1290000", "4", "2"},
            {"FK-4001", "جعبه کمک‌های اولیه 25 نفره", "تجهیزات ایمنی", "780000", "1050000", "10", "3"},
            {"FH-4002", "کلاه ایمنی صنعتی (هلمک)", "تجهیزات ایمنی", "320000", "480000", "30", "10"},
            {"FG-4003", "دستکش نسوز صنعتی", "تجهیزات ایمنی", "180000", "290000", "2", "10"},
            {"FD-5001", "دتکتور دود کنوانسیونال", "سیستم اعلام حریق", "690000", "950000", "20", "5"},
            {"FP-5002", "پنل اعلام حریق 4 ناحیه", "سیستم اعلام حریق", "3900000", "5100000", "3", "2"},
            {"FM-6001", "شلنگ آتش‌نشانی 1.5 اینچ 15 متری", "ملزومات آتش‌نشانی", "1450000", "1890000", "7", "3"},
            {"S-7001", "خدمات شارژ کپسول 6 کیلویی", "خدمات", "150000", "350000", "0", "0", "1"}
        };
        for (String[] p : products) {
            boolean svc = p.length > 7 && "1".equals(p[7]);
            update(
"""
INSERT INTO products(code,name,category,buy_price,sell_price,stock,min_stock,is_service)
                      VALUES(?,?,?,?,?,?,?,?)
""", p[0], p[1], p[2],
                    Long.parseLong(p[3]), Long.parseLong(p[4]), Integer.parseInt(p[5]),
                    Integer.parseInt(p[6]), svc ? 1 : 0);
        }

        // مشتریان نمونه
        Object[][] customers = {
            {"C-1001", "شرکت ایمن‌سازان پارس", "ایمن‌سازان پارس", "021-88776655", "تهران، شهرک صنعتی خیابان ۴", "مشتری عمده"},
            {"C-1002", "پتروشیمی خلیج فارس - واحد HSE", "پتروشیمی خلیج فارس", "061-44332211", "اهواز، جاده آبادان", "خرید سالانه تجهیزات"},
            {"C-1003", "محمدرضا احمدی", "", "09123456789", "تهران، خیابان انقلاب", "خریدگاه‌های خرد"}
        };
        for (Object[] c : customers)
            update("INSERT INTO customers(code,full_name,company,phone,address,notes,created_at) VALUES(?,?,?,?,?,?,?)",
                    c[0], c[1], c[2], c[3], c[4], c[5], today);

        // تأمین‌کنندگان نمونه
        Object[][] suppliers = {
            {"S-2001", "کپسول‌سازی البرز", "026-33554411", "کرج، شهرک صنعتی گلگون", "تأمین کپسول و شارژ"},
            {"S-2002", "پخش تجهیزات ایمنی پارس", "021-55443322", "تهران، بازار بزرگ", "تجهیزات ایمنی و اعلام حریق"}
        };
        for (Object[] s : suppliers)
            update("INSERT INTO suppliers(code,name,phone,address,notes,created_at) VALUES(?,?,?,?,?,?)",
                    s[0], s[1], s[2], s[3], s[4], today);

        // کپسول‌های نمونه
        LocalDate now = LocalDate.now();
        String[][] exts = {
            {"EX-2024-001", "پودر و گاز (ABC)", "6 کیلوگرم", "", "1402/03/15", "1403/09/20", "فعال", "1"},
            {"EX-2024-002", "CO2", "5 کیلوگرم", "", "1402/07/10", "1403/08/05", "فعال", "2"},
            {"EX-2023-014", "پودر و گاز (ABC)", "12 کیلوگرم", "", "1401/11/02", "1403/04/12", "نیاز به سرویس", "3"}
        };
        for (String[] e : exts) {
            LocalDate due = Jalali.parse(e[5]).plusYears(1);
            update(
"""
INSERT INTO extinguishers(serial,type,capacity,weight,manufacture_date_j,charge_date_j,
                      status,customer_id,next_service_date_j,next_service_date_g,created_at)
                      VALUES(?,?,?,?,?,?,?,?,?,?,?)
""",
                    e[0], e[1], e[2], e[3], e[4], e[5], e[6], Long.parseLong(e[7]),
                    Jalali.toJalaliStr(due), due.toString(), today);
        }

        update("INSERT INTO activity_log(user_id,username,action,details) VALUES(1,'admin','راه‌اندازی','ایجاد پایگاه داده و داده‌های نمونه')");
    }

    // ================= پشتیبان‌گیری =================

    /** تهیه نسخه پشتیبان در پوشه backups */
    public static String backup() {
        return backupTo(new File(new File(dir(), "backups"),
                "backup-" + LocalDate.now() + "-" + System.currentTimeMillis() % 100000 + ".db"));
    }

    public static String backupTo(File dest) {
        try {
            File d = dest.getParentFile();
            if (!d.exists()) d.mkdirs();
            flushCheckpoint();
            Files.copy(new File(dir(), "firecrm.db").toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return dest.getAbsolutePath();
        } catch (Exception e) {
            throw new RuntimeException("خطا در تهیه نسخه پشتیبان: " + e.getMessage(), e);
        }
    }

    public static void restore(File src) {
        try {
            backup(); // پشتیبان ایمنی قبل از بازیابی
            File db = new File(dir(), "firecrm.db");
            flushCheckpoint();
            conn.close();
            Files.copy(src.toPath(), db.toPath(), StandardCopyOption.REPLACE_EXISTING);
            get();
        } catch (Exception e) {
            throw new RuntimeException("خطا در بازیابی نسخه پشتیبان: " + e.getMessage(), e);
        }
    }

    private static void flushCheckpoint() {
        try (Statement st = get().createStatement()) {
            st.execute("PRAGMA wal_checkpoint(TRUNCATE)");
        } catch (Exception ignored) {}
    }
}
