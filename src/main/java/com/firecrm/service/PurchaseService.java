package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Jalali;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** ثبت فاکتور خرید، افزایش خودکار موجودی انبار و پرداخت به تأمین‌کننده */
public final class PurchaseService {

    private PurchaseService() {}

    public static long create(long supplierId, String dateJ, List<InvoiceService.ItemInput> items,
                              long paid, Long payAccountId, String notes) {
        if (items == null || items.isEmpty()) throw new RuntimeException("حداقل یک قلم کالا لازم است.");
        if (paid < 0) throw new RuntimeException("مبلغ پرداخت نامعتبر است.");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String dateG = Jalali.parse(dateJ).toString();
        String tj = Jalali.today();

        long total = 0;
        for (InvoiceService.ItemInput it : items) {
            if (it.qty <= 0) throw new RuntimeException("تعداد باید بزرگ‌تر از صفر باشد: " + it.name);
            total += (long) it.qty * it.unitPrice;
        }
        if (paid > total) throw new RuntimeException("پرداخت نمی‌تواند از مبلغ خرید بیشتر باشد.");

        Database.begin();
        try {
            String number = InvoiceService.nextPurchaseNumber();
            long purId = Database.insert(
"""
INSERT INTO purchases(number,supplier_id,date_g,date_j,total,paid,balance,
                status,notes,created_by,created_at) VALUES(?,?,?,?,?,?,?,'active',?,?,datetime('now','localtime'))
""",
                    number, supplierId, dateG, dateJ, total, paid, total - paid, notes, user);

            for (InvoiceService.ItemInput it : items) {
                Database.insert(
"""
INSERT INTO purchase_items(purchase_id,product_id,name,qty,unit_cost,line_total)
                                   VALUES(?,?,?,?,?,?)
""",
                        purId, it.productId > 0 ? it.productId : null, it.name, it.qty, it.unitPrice,
                        (long) it.qty * it.unitPrice);
                if (it.productId > 0) {
                    Database.update(
"""
UPDATE products SET stock=stock+?, buy_price=? WHERE id=?
""",
                            it.qty, it.unitPrice, it.productId);
                    Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,unit_cost,ref_type,ref_id,date_g,date_j,note)
                                       VALUES(?,?,?,?,?,?,?,?,?)
""",
                            it.productId, "in", it.qty, it.unitPrice, "purchase", purId, dateG, dateJ,
                            "خرید با فاکتور خرید " + number);
                }
            }

            long invAcc = AccountingService.accountId(AccountingService.INVENTORY);
            long ap = AccountingService.accountId(AccountingService.AP);
            List<AccountingService.Line> lines = new ArrayList<>();
            lines.add(new AccountingService.Line(invAcc, total, 0, supplierId, false, "خرید " + number));
            lines.add(new AccountingService.Line(ap, 0, total, supplierId, false, "فاکتور خرید " + number));
            AccountingService.post(dateG, dateJ, "فاکتور خرید " + number, "purchase", purId, lines, user);

            if (paid > 0) payInsideTx(purId, number, supplierId, paid, payAccountId, dateG, dateJ, user,
                    "پرداخت اولیه فاکتور خرید " + number);

            AuthService.log("ثبت خرید", "فاکتور خرید " + number + " به مبلغ " + total + " تومان");
            Database.commit();
            return purId;
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    private static void payInsideTx(long purId, String number, long supplierId, long amount,
                                    Long payAccountId, String dateG, String dateJ, String user, String desc) {
        if (payAccountId == null || payAccountId <= 0)
            throw new RuntimeException("حساب صندوق/بانک برای پرداخت انتخاب نشده است.");
        Database.insert(
"""
INSERT INTO payments(direction,ref_type,ref_id,party_id,amount,method,account_id,date_g,date_j,note,created_by)
                           VALUES('out','purchase',?,?,?,?,?,?,?,?,?)
""",
                purId, supplierId, amount, "cash", payAccountId, dateG, dateJ, "پرداخت خرید", user);
        long ap = AccountingService.accountId(AccountingService.AP);
        AccountingService.post(dateG, dateJ, desc, "payment_out", purId,
                List.of(new AccountingService.Line(ap, amount, 0, supplierId, false, "پرداخت بابت خرید " + number),
                        new AccountingService.Line(payAccountId, 0, amount)),
                user);
        Database.update("UPDATE purchases SET paid=paid+?, balance=balance-? WHERE id=?", amount, amount, purId);
    }

    public static void addPayment(long purchaseId, long amount, Long payAccountId, String note) {
        Map<String, Object> p = Database.row("SELECT * FROM purchases WHERE id=?", purchaseId);
        if (p == null) throw new RuntimeException("فاکتور خرید یافت نشد.");
        if (!"active".equals(M.str(p, "status"))) throw new RuntimeException("فاکتور خرید ابطال‌شده قابل پرداخت نیست.");
        long balance = M.lng(p, "balance");
        if (amount <= 0) throw new RuntimeException("مبلغ باید بزرگ‌تر از صفر باشد.");
        if (amount > balance) throw new RuntimeException("مبلغ بیشتر از مانده فاکتور خرید است.");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String number = M.str(p, "number");
        long supplierId = M.lng(p, "supplier_id");
        String dateJ = Jalali.today();
        String dateG = LocalDate.now().toString();
        Database.begin();
        try {
            payInsideTx(purchaseId, number, supplierId, amount, payAccountId, dateG, dateJ, user,
                    "پرداخت بابت فاکتور خرید " + number + (note != null && !note.isBlank() ? " - " + note : ""));
            AuthService.log("پرداخت به تأمین‌کننده", amount + " تومان بابت خرید " + number);
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /** ابطال فاکتور خرید: برگشت موجودی و سند معکوس */
    public static void voidPurchase(long purchaseId, String reason) {
        Map<String, Object> p = Database.row("SELECT * FROM purchases WHERE id=?", purchaseId);
        if (p == null) throw new RuntimeException("فاکتور خرید یافت نشد.");
        if (!"active".equals(M.str(p, "status"))) throw new RuntimeException("قبلاً ابطال شده است.");
        AuthService.requireAdmin();
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String number = M.str(p, "number");
        long supplierId = M.lng(p, "supplier_id");
        long total = M.lng(p, "total");
        String dateJ = Jalali.today();
        String dateG = LocalDate.now().toString();
        Database.begin();
        try {
            for (Map<String, Object> it : Database.rows(
                    "SELECT product_id, qty FROM purchase_items WHERE purchase_id=? AND product_id IS NOT NULL", purchaseId)) {
                long pid = M.lng(it, "product_id");
                int qty = M.ing(it, "qty");
                Database.update("UPDATE products SET stock=stock-? WHERE id=?", qty, pid);
                Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,ref_type,ref_id,date_g,date_j,note)
                                   VALUES(?,'out',?,?,?,?,?,?)
""",
                        pid, qty, "void_purchase", purchaseId, dateG, dateJ,
                        "برگشت موجودی به دلیل ابطال خرید " + number);
            }
            long invAcc = AccountingService.accountId(AccountingService.INVENTORY);
            long ap = AccountingService.accountId(AccountingService.AP);
            AccountingService.post(dateG, dateJ, "ابطال فاکتور خرید " + number + " - علت: " + reason, "void_purchase", purchaseId,
                    List.of(new AccountingService.Line(ap, total, 0, supplierId, false, "ابطال خرید " + number),
                            new AccountingService.Line(invAcc, 0, total)),
                    user);
            Database.update(
"""
UPDATE purchases SET status='void', void_reason=?, voided_at=datetime('now','localtime'),
                               balance=0 WHERE id=?
""", reason, purchaseId);
            AuthService.log("ابطال خرید", "فاکتور خرید " + number + " ابطال شد");
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    public static List<Map<String, Object>> search(String text, String status, String fromJ, String toJ, int limit) {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        return Database.rows(
"""

            SELECT p.*, s.name AS supplier_name FROM purchases p
            LEFT JOIN suppliers s ON s.id=p.supplier_id
            WHERE (? IS NULL OR p.number LIKE ? OR s.name LIKE ?)
              AND (? IS NULL OR p.status=?)
              AND (? IS NULL OR p.date_j>=?) AND (? IS NULL OR p.date_j<=?)
            ORDER BY p.id DESC LIMIT ?
""",
                text == null || text.isBlank() ? null : like, like, like,
                status, status, fromJ, fromJ, toJ, toJ, limit);
    }
}
