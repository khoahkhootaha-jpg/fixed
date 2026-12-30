package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Jalali;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** صدور، ویرایش، ابطال و پرداخت فاکتور — همه عملیات در تراکنش امن پایگاه داده */
public final class InvoiceService {

    private InvoiceService() {}

    public static class ItemInput {
        public long productId; public String name; public int qty; public long unitPrice;
        public ItemInput(long productId, String name, int qty, long unitPrice) {
            this.productId = productId; this.name = name; this.qty = qty; this.unitPrice = unitPrice;
        }
    }

    public static class ChequeInfo {
        public String number, bank; public long amount; public String dueDateJ; public String partyName;
        public ChequeInfo(String number, String bank, long amount, String dueDateJ, String partyName) {
            this.number = number; this.bank = bank; this.amount = amount; this.dueDateJ = dueDateJ; this.partyName = partyName;
        }
    }

    public static String setting(String key, String def) {
        Object o = Database.scalar("SELECT value FROM settings WHERE key=?", key);
        return o != null ? String.valueOf(o) : def;
    }

    public static int taxRate() { return Integer.parseInt(setting("tax_rate", "10")); }
    public static boolean taxEnabled() { return "1".equals(setting("tax_enabled", "1")); }

    public static String nextNumber(String type) {
        String prefix = switch (type) {
            case "sale" -> setting("invoice_prefix", "FS");
            case "proforma" -> setting("proforma_prefix", "PF");
            default -> setting("purchase_prefix", "PO");
        };
        String y = String.valueOf(Jalali.currentJalaliYear());
        long seq = Database.scalarLong(
                "SELECT COUNT(*) FROM invoices WHERE number LIKE ?", prefix + "-" + y + "-%") + 1;
        String number;
        int guard = 0;
        do {
            number = prefix + "-" + y + "-" + String.format("%04d", seq++);
            if (++guard > 9999) throw new RuntimeException("تولید شماره فاکتور ناموفق بود.");
        } while (Database.scalar("SELECT 1 FROM invoices WHERE number=?", number) != null);
        return number;
    }

    public static String nextPurchaseNumber() {
        String prefix = setting("purchase_prefix", "PO");
        String y = String.valueOf(Jalali.currentJalaliYear());
        long seq = Database.scalarLong(
                "SELECT COUNT(*) FROM purchases WHERE number LIKE ?", prefix + "-" + y + "-%") + 1;
        String number;
        int guard = 0;
        do {
            number = prefix + "-" + y + "-" + String.format("%04d", seq++);
            if (++guard > 9999) throw new RuntimeException("تولید شماره خرید ناموفق بود.");
        } while (Database.scalar("SELECT 1 FROM purchases WHERE number=?", number) != null);
        return number;
    }

    /**
     * صدور فاکتور فروش یا پیش‌فاکتور — در یک تراکنش:
     * ثبت فاکتور + اقلام + کاهش موجودی انبار + سند حسابداری + پرداخت اولیه
     */
    public static long create(String type, long customerId, String dateJ, List<ItemInput> items,
                              long discount, boolean applyTax, String paymentMethod, long paid,
                              Long payAccountId, ChequeInfo cheque, String notes) {
        if (items == null || items.isEmpty()) throw new RuntimeException("حداقل یک قلم کالا لازم است.");
        if (paid < 0) throw new RuntimeException("مبلغ پرداخت نامعتبر است.");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String dateG = Jalali.parse(dateJ).toString();
        String tj = Jalali.today();

        long subtotal = 0;
        for (ItemInput it : items) {
            if (it.qty <= 0) throw new RuntimeException("تعداد باید بزرگ‌تر از صفر باشد: " + it.name);
            if (it.unitPrice < 0) throw new RuntimeException("قیمت نامعتبر است: " + it.name);
            subtotal += (long) it.qty * it.unitPrice;
        }
        if (discount < 0 || discount > subtotal) throw new RuntimeException("تخفیف نمی‌تواند از مبلغ کالاها بیشتر باشد.");
        int rate = (applyTax && taxEnabled()) ? taxRate() : 0;
        long taxAmount = Math.round((subtotal - discount) * rate / 100.0);
        long total = subtotal - discount + taxAmount;
        if (type.equals("sale") && paid > total)
            throw new RuntimeException("مبلغ پرداخت نمی‌تواند از مبلغ فاکتور بیشتر باشد.");

        Database.begin();
        try {
            String number = nextNumber(type);
            long cogs = 0;
            if (type.equals("sale")) {
                for (ItemInput it : items) {
                    if (it.productId <= 0) continue;
                    Map<String, Object> p = Database.row("SELECT stock,is_service FROM products WHERE id=?", it.productId);
                    if (p == null) throw new RuntimeException("کالا یافت نشد.");
                    if (((Number) p.get("is_service")).intValue() == 1) continue;
                    int stock = ((Number) p.get("stock")).intValue();
                    if (stock < it.qty)
                        throw new RuntimeException("موجودی کافی نیست: " + it.name + " (موجودی فعلی: " + stock + ")");
                }
            }

            long invId = Database.insert(
"""
INSERT INTO invoices(number,type,customer_id,date_g,date_j,subtotal,
                discount,tax_rate,tax_amount,total,paid,balance,payment_method,status,notes,created_by,created_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'active',?,?,datetime('now','localtime'))
""",
                    number, type, customerId > 0 ? customerId : null, dateG, dateJ, subtotal, discount, rate, taxAmount,
                    total, 0, total,
                    paymentMethod, notes, user);

            for (ItemInput it : items) {
                Database.insert(
"""
INSERT INTO invoice_items(invoice_id,product_id,name,qty,unit_price,line_total)
                                   VALUES(?,?,?,?,?,?)
""",
                        invId, it.productId > 0 ? it.productId : null, it.name, it.qty, it.unitPrice,
                        (long) it.qty * it.unitPrice);
                if (type.equals("sale") && it.productId > 0) {
                    Map<String, Object> p = Database.row("SELECT stock,is_service,buy_price FROM products WHERE id=?", it.productId);
                    if (((Number) p.get("is_service")).intValue() == 1) continue;
                    int newStock = ((Number) p.get("stock")).intValue() - it.qty;
                    long buyPrice = ((Number) p.get("buy_price")).longValue();
                    Database.update("UPDATE products SET stock=? WHERE id=?", newStock, it.productId);
                    Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,unit_cost,ref_type,ref_id,date_g,date_j,note)
                                       VALUES(?,?,?,?,?,?,?,?,?)
""",
                            it.productId, "out", it.qty, buyPrice, "sale_invoice", invId, dateG, dateJ,
                            "خروج با فاکتور فروش " + number);
                    cogs += buyPrice * it.qty;
                }
            }

            Database.update("UPDATE invoices SET cogs=? WHERE id=?", cogs, invId);

            if (type.equals("sale")) {
                long ar = AccountingService.accountId(AccountingService.AR);
                long income = AccountingService.accountId(AccountingService.SALES_INCOME);
                long taxAcc = AccountingService.accountId(AccountingService.TAX_PAYABLE);
                long inv = AccountingService.accountId(AccountingService.INVENTORY);
                long cogsAcc = AccountingService.accountId(AccountingService.COGS);
                List<AccountingService.Line> lines = new ArrayList<>();
                lines.add(new AccountingService.Line(ar, total, 0, customerId, true, "فاکتور " + number));
                if (subtotal - discount > 0)
                    lines.add(new AccountingService.Line(income, 0, subtotal - discount));
                if (taxAmount > 0) lines.add(new AccountingService.Line(taxAcc, 0, taxAmount));
                if (cogs > 0) {
                    lines.add(new AccountingService.Line(cogsAcc, cogs, 0));
                    lines.add(new AccountingService.Line(inv, 0, cogs));
                }
                String label = "فاکتور فروش " + number;
                AccountingService.post(dateG, dateJ, label, "sale_invoice", invId, lines, user);

                if (paid > 0) registerPaymentInsideTx(invId, number, customerId, paid, paymentMethod,
                        payAccountId, cheque, dateG, dateJ, user, "پرداخت اولیه فاکتور " + number);
            }

            AuthService.log("صدور فاکتور", (type.equals("sale") ? "فاکتور فروش " : "پیش‌فاکتور ") + number
                    + " به مبلغ " + total + " تومان");
            Database.commit();
            return invId;
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /** ثبت پرداخت داخل تراکنش جاری (بدون commit) */
    private static void registerPaymentInsideTx(long invId, String number, long customerId, long amount,
                                                String method, Long payAccountId, ChequeInfo cheque,
                                                String dateG, String dateJ, String user, String desc) {
        long accId;
        if ("cheque".equals(method) && cheque != null) {
            accId = AccountingService.accountId(AccountingService.RECEIVABLE_CHEQUE);
            Database.insert(
"""
INSERT INTO cheques(direction,number,bank,amount,due_date_g,due_date_j,status,
                               party_id,party_name,invoice_id,created_at)
                               VALUES('received',?,?,?,?,?,'در جریان',?,?,?,datetime('now','localtime'))
""",
                    cheque.number, cheque.bank, cheque.amount,
                    Jalali.parse(cheque.dueDateJ).toString(), cheque.dueDateJ, customerId, cheque.partyName, invId);
        } else {
            if (payAccountId == null || payAccountId <= 0)
                throw new RuntimeException("حساب صندوق/بانک برای ثبت پرداخت انتخاب نشده است.");
            accId = payAccountId;
        }
        Database.insert(
"""
INSERT INTO payments(direction,ref_type,ref_id,party_id,amount,method,account_id,date_g,date_j,note,created_by)
                           VALUES('in','invoice',?,?,?,?,?,?,?,?,?)
""",
                invId, customerId, amount, method, accId, dateG, dateJ, desc, user);

        long ar = AccountingService.accountId(AccountingService.AR);
        AccountingService.post(dateG, dateJ, desc, "payment", invId,
                List.of(new AccountingService.Line(accId, amount, 0),
                        new AccountingService.Line(ar, 0, amount, customerId, true, "دریافت بابت فاکتور " + number)),
                user);

        Database.update("UPDATE invoices SET paid=paid+?, balance=balance-? WHERE id=?", amount, amount, invId);
    }

    /** ثبت پرداخت چندمرحله‌ای بعد از صدور فاکتور */
    public static void addPayment(long invoiceId, long amount, String method, Long payAccountId,
                                  ChequeInfo cheque, String note) {
        Map<String, Object> inv = Database.row("SELECT * FROM invoices WHERE id=?", invoiceId);
        if (inv == null) throw new RuntimeException("فاکتور یافت نشد.");
        if (!"active".equals(M.str(inv, "status"))) throw new RuntimeException("فاکتور ابطال‌شده قابل پرداخت نیست.");
        long balance = M.lng(inv, "balance");
        if (amount <= 0) throw new RuntimeException("مبلغ باید بزرگ‌تر از صفر باشد.");
        if (amount > balance) throw new RuntimeException("مبلغ بیشتر از مانده بدهی فاکتور است (" + balance + " تومان).");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String number = M.str(inv, "number");
        long customerId = M.lng(inv, "customer_id");
        String dateJ = Jalali.today();
        String dateG = LocalDate.now().toString();

        Database.begin();
        try {
            registerPaymentInsideTx(invoiceId, number, customerId, amount, method, payAccountId, cheque, dateG, dateJ, user,
                    "دریافت بابت فاکتور " + number + (note != null && !note.isBlank() ? " - " + note : ""));
            AuthService.log("ثبت دریافت", amount + " تومان بابت فاکتور " + number);
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /** ابطال فاکتور با برگشت موجودی انبار و سند معکوس */
    public static void voidInvoice(long invoiceId, String reason) {
        Map<String, Object> inv = Database.row("SELECT * FROM invoices WHERE id=?", invoiceId);
        if (inv == null) throw new RuntimeException("فاکتور یافت نشد.");
        if (!"active".equals(M.str(inv, "status"))) throw new RuntimeException("این فاکتور قبلاً ابطال شده است.");
        String number = M.str(inv, "number");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        AuthService.requireAdmin();
        String dateJ = Jalali.today();
        String dateG = LocalDate.now().toString();
        long customerId = M.lng(inv, "customer_id");
        long subtotal = M.lng(inv, "subtotal"), discount = M.lng(inv, "discount");
        long taxAmount = M.lng(inv, "tax_amount"), total = M.lng(inv, "total"), cogs = M.lng(inv, "cogs");

        Database.begin();
        try {
            // برگشت موجودی انبار فقط برای فاکتور فروش
            if ("sale".equals(M.str(inv, "type"))) {
                for (Map<String, Object> it : Database.rows(
                        "SELECT product_id, qty FROM invoice_items WHERE invoice_id=? AND product_id IS NOT NULL", invoiceId)) {
                    long pid = M.lng(it, "product_id");
                    int qty = M.ing(it, "qty");
                    if (Database.scalar("SELECT is_service FROM products WHERE id=?", pid) != null
                            && ((Number) Database.scalar("SELECT is_service FROM products WHERE id=?", pid)).intValue() == 1) continue;
                    Database.update("UPDATE products SET stock=stock+? WHERE id=?", qty, pid);
                    Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,ref_type,ref_id,date_g,date_j,note)
                                       VALUES(?,'in',?,?,?,?,?,?)
""",
                            pid, qty, "void_invoice", invoiceId, dateG, dateJ, "برگشت موجودی به دلیل ابطال فاکتور " + number);
                }
                // سند معکوس
                long ar = AccountingService.accountId(AccountingService.AR);
                long income = AccountingService.accountId(AccountingService.SALES_INCOME);
                long taxAcc = AccountingService.accountId(AccountingService.TAX_PAYABLE);
                long invAcc = AccountingService.accountId(AccountingService.INVENTORY);
                long cogsAcc = AccountingService.accountId(AccountingService.COGS);
                List<AccountingService.Line> lines = new ArrayList<>();
                lines.add(new AccountingService.Line(ar, 0, total, customerId, true, "ابطال فاکتور " + number));
                if (subtotal - discount > 0) lines.add(new AccountingService.Line(income, subtotal - discount, 0));
                if (taxAmount > 0) lines.add(new AccountingService.Line(taxAcc, taxAmount, 0));
                if (cogs > 0) {
                    lines.add(new AccountingService.Line(cogsAcc, 0, cogs));
                    lines.add(new AccountingService.Line(invAcc, cogs, 0));
                }
                AccountingService.post(dateG, dateJ, "ابطال فاکتور فروش " + number + " - علت: " + reason,
                        "void_invoice", invoiceId, lines, user);
            }
            Database.update(
"""
UPDATE invoices SET status='void', void_reason=?, voided_at=datetime('now','localtime'),
                               balance=0 WHERE id=?
""", reason, invoiceId);
            AuthService.log("ابطال فاکتور", "فاکتور " + number + " ابطال شد - علت: " + reason);
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /**
     * ویرایش فاکتور فروش (فقط بدون پرداخت): نگهداری نسخه قبلی، اصلاح موجودی، سند معکوس + سند جدید
     */
    public static void editInvoice(long invoiceId, String dateJ, List<ItemInput> items,
                                   long discount, boolean applyTax, String notes) {
        Map<String, Object> inv = Database.row("SELECT * FROM invoices WHERE id=?", invoiceId);
        if (inv == null) throw new RuntimeException("فاکتور یافت نشد.");
        if (!"active".equals(M.str(inv, "status"))) throw new RuntimeException("فاکتور ابطال‌شده قابل ویرایش نیست.");
        if (!"sale".equals(M.str(inv, "type"))) throw new RuntimeException("پیش‌فاکتور قابل ویرایش نیست؛ آن را به فاکتور تبدیل کنید.");
        if (M.lng(inv, "paid") > 0) throw new RuntimeException("فاکتوری که پرداخت دارد قابل ویرایش نیست؛ ابتدا پرداخت را منتقل کنید یا فاکتور را ابطال کنید.");
        String number = M.str(inv, "number");
        long customerId = M.lng(inv, "customer_id");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String dateG = Jalali.parse(dateJ).toString();
        String todayJ = Jalali.today();
        String todayG = LocalDate.now().toString();

        long oldSubtotal = M.lng(inv, "subtotal"), oldDiscount = M.lng(inv, "discount");
        long oldTax = M.lng(inv, "tax_amount"), oldTotal = M.lng(inv, "total"), oldCogs = M.lng(inv, "cogs");
        int oldRate = M.ing(inv, "tax_rate");

        Database.begin();
        try {
            // نگهداری سوابق تغییرات
            StringBuilder snap = new StringBuilder();
            snap.append("{\"number\":\"").append(number).append("\",\"date\":\"").append(M.str(inv, "date_j"))
                .append("\",\"subtotal\":").append(oldSubtotal).append(",\"discount\":").append(oldDiscount)
                .append(",\"tax\":").append(oldTax).append(",\"total\":").append(oldTotal)
                .append(",\"items\":[");
            boolean first = true;
            for (Map<String, Object> it : Database.rows("SELECT name,qty,unit_price,line_total FROM invoice_items WHERE invoice_id=?", invoiceId)) {
                if (!first) snap.append(",");
                first = false;
                snap.append("{\"name\":\"").append(M.str(it, "name").replace("\"", "'"))
                    .append("\",\"qty\":").append(M.lng(it, "qty"))
                    .append(",\"price\":").append(M.lng(it, "unit_price")).append("}");
            }
            snap.append("]}");
            Database.insert("INSERT INTO invoice_revisions(invoice_id,snapshot,changed_by,note) VALUES(?,?,?,?)",
                    invoiceId, snap.toString(), user, "ویرایش فاکتور");

            // برگشت موجودی قدیم
            for (Map<String, Object> it : Database.rows(
                    "SELECT product_id, qty FROM invoice_items WHERE invoice_id=? AND product_id IS NOT NULL", invoiceId)) {
                long pid = M.lng(it, "product_id");
                if (((Number) Database.scalar("SELECT is_service FROM products WHERE id=?", pid)).intValue() == 1) continue;
                Database.update("UPDATE products SET stock=stock+? WHERE id=?", M.ing(it, "qty"), pid);
            }

            // سند معکوس اسناد قبلی فاکتور
            for (Map<String, Object> j : Database.rows(
                    "SELECT id FROM journal WHERE ref_type='sale_invoice' AND ref_id=? AND reversed=0", invoiceId)) {
                Database.update("UPDATE journal SET reversed=1 WHERE id=?", M.lng(j, "id"));
            }

            // محاسبات جدید
            long subtotal = 0;
            for (ItemInput it : items) {
                if (it.qty <= 0) throw new RuntimeException("تعداد باید بزرگ‌تر از صفر باشد: " + it.name);
                subtotal += (long) it.qty * it.unitPrice;
            }
            if (discount < 0 || discount > subtotal) throw new RuntimeException("تخفیف نامعتبر است.");
            int rate = (applyTax && taxEnabled()) ? taxRate() : 0;
            long taxAmount = Math.round((subtotal - discount) * rate / 100.0);
            long total = subtotal - discount + taxAmount;
            long cogs = 0;

            Database.update("DELETE FROM invoice_items WHERE invoice_id=?", invoiceId);
            for (ItemInput it : items) {
                Database.insert(
"""
INSERT INTO invoice_items(invoice_id,product_id,name,qty,unit_price,line_total)
                                   VALUES(?,?,?,?,?,?)
""",
                        invoiceId, it.productId > 0 ? it.productId : null, it.name, it.qty, it.unitPrice,
                        (long) it.qty * it.unitPrice);
                if (it.productId > 0) {
                    Map<String, Object> p = Database.row("SELECT stock,is_service,buy_price FROM products WHERE id=?", it.productId);
                    if (((Number) p.get("is_service")).intValue() == 1) continue;
                    int stock = ((Number) p.get("stock")).intValue();
                    if (stock < it.qty) throw new RuntimeException("موجودی کافی نیست: " + it.name);
                    long buyPrice = ((Number) p.get("buy_price")).longValue();
                    Database.update("UPDATE products SET stock=? WHERE id=?", stock - it.qty, it.productId);
                    Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,unit_cost,ref_type,ref_id,date_g,date_j,note)
                                       VALUES(?,?,?,?,?,?,?,?,?)
""",
                            it.productId, "out", it.qty, buyPrice, "invoice_edit", invoiceId, dateG, dateJ,
                            "اصلاح فاکتور " + number);
                    cogs += buyPrice * it.qty;
                }
            }

            Database.update(
"""
UPDATE invoices SET date_g=?, date_j=?, subtotal=?, discount=?, tax_rate=?,
                               tax_amount=?, total=?, balance=?, cogs=?, notes=? WHERE id=?
""",
                    dateG, dateJ, subtotal, discount, rate, taxAmount, total, total, cogs, notes, invoiceId);

            long ar = AccountingService.accountId(AccountingService.AR);
            long income = AccountingService.accountId(AccountingService.SALES_INCOME);
            long taxAcc = AccountingService.accountId(AccountingService.TAX_PAYABLE);
            long invAcc = AccountingService.accountId(AccountingService.INVENTORY);
            long cogsAcc = AccountingService.accountId(AccountingService.COGS);
            List<AccountingService.Line> lines = new ArrayList<>();
            lines.add(new AccountingService.Line(ar, total, 0, customerId, true, "اصلاح فاکتور " + number));
            if (subtotal - discount > 0) lines.add(new AccountingService.Line(income, 0, subtotal - discount));
            if (taxAmount > 0) lines.add(new AccountingService.Line(taxAcc, 0, taxAmount));
            if (cogs > 0) {
                lines.add(new AccountingService.Line(cogsAcc, cogs, 0));
                lines.add(new AccountingService.Line(invAcc, 0, cogs));
            }
            // سند معکوس اسناد قدیم برای حفظ توازن
            long reverseTotal = 0;
            if (oldSubtotal - oldDiscount > 0 || oldTax > 0 || oldCogs > 0) {
                List<AccountingService.Line> rev = new ArrayList<>();
                rev.add(new AccountingService.Line(ar, 0, oldTotal, customerId, true, "لغو سند قدیم فاکتور " + number));
                if (oldSubtotal - oldDiscount > 0) rev.add(new AccountingService.Line(income, oldSubtotal - oldDiscount, 0));
                if (oldTax > 0) rev.add(new AccountingService.Line(taxAcc, oldTax, 0));
                if (oldCogs > 0) {
                    rev.add(new AccountingService.Line(cogsAcc, 0, oldCogs));
                    rev.add(new AccountingService.Line(invAcc, oldCogs, 0));
                }
                AccountingService.post(todayG, todayJ, "اصلاح فاکتور فروش " + number + " - لغو سند قبلی",
                        "invoice_edit", invoiceId, rev, user);
            }
            AccountingService.post(dateG, dateJ, "اصلاح فاکتور فروش " + number, "invoice_edit", invoiceId, lines, user);

            AuthService.log("ویرایش فاکتور", "فاکتور " + number + " ویرایش شد");
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /** تبدیل پیش‌فاکتور به فاکتور فروش رسمی */
    public static long convertProforma(long proformaId, String dateJ, String paymentMethod, long paid,
                                       Long payAccountId, ChequeInfo cheque) {
        Map<String, Object> pf = Database.row("SELECT * FROM invoices WHERE id=? AND type='proforma'", proformaId);
        if (pf == null) throw new RuntimeException("پیش‌فاکتور یافت نشد.");
        List<ItemInput> items = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM invoice_items WHERE invoice_id=?", proformaId)) {
            items.add(new ItemInput(M.lng(r, "product_id"), M.str(r, "name"), M.ing(r, "qty"), M.lng(r, "unit_price")));
        }
        long applyTax = M.ing(pf, "tax_rate") > 0 ? 1 : 0;
        long newId = create("sale", M.lng(pf, "customer_id"), dateJ, items, M.lng(pf, "discount"),
                applyTax == 1, paymentMethod, paid, payAccountId, cheque, 
                "تبدیل از پیش‌فاکتور " + M.str(pf, "number"));
        Database.update("UPDATE invoices SET status='converted' WHERE id=?", proformaId);
        AuthService.log("تبدیل پیش‌فاکتور", "پیش‌فاکتور " + M.str(pf, "number") + " به فاکتور فروش تبدیل شد");
        return newId;
    }

    public static List<M.InvoiceItem> items(long invoiceId) {
        List<M.InvoiceItem> out = new ArrayList<>();
        for (Map<String, Object> r : Database.rows(
                "SELECT i.*, COALESCE(p.code,'') AS pcode FROM invoice_items i LEFT JOIN products p ON p.id=i.product_id WHERE invoice_id=? ORDER BY i.id", invoiceId)) {
            out.add(M.InvoiceItem.from(r));
        }
        return out;
    }

    // ================= گزارش‌ها =================

    public static Map<String, Object> totals(String fromJ, String toJ, String type) {
        return Database.row(
"""

            SELECT COUNT(*) AS cnt, COALESCE(SUM(total),0) AS total, COALESCE(SUM(paid),0) AS paid,
                   COALESCE(SUM(balance),0) AS balance, COALESCE(SUM(cogs),0) AS cogs
            FROM invoices WHERE type=? AND status='active'
            AND (? IS NULL OR date_j>=?) AND (? IS NULL OR date_j<=?)
""",
            type, fromJ, fromJ, toJ, toJ);
    }

    public static List<Map<String, Object>> search(String text, String type, String status,
                                                   String fromJ, String toJ, int limit) {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        return Database.rows(
"""

            SELECT i.*, c.full_name AS customer_name FROM invoices i
            LEFT JOIN customers c ON c.id=i.customer_id
            WHERE (? IS NULL OR i.number LIKE ? OR c.full_name LIKE ?)
              AND (? IS NULL OR i.type=?)
              AND (? IS NULL OR i.status=?)
              AND (? IS NULL OR i.date_j>=?) AND (? IS NULL OR i.date_j<=?)
            ORDER BY i.id DESC LIMIT ?
""",
                text == null || text.isBlank() ? null : like, like, like,
                type, type, status, status, fromJ, fromJ, toJ, toJ, limit);
    }
}
