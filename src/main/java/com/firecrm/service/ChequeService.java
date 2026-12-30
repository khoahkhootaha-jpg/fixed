package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Jalali;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** مدیریت چک‌های دریافتی و پرداختی با اثر حسابداری خودکار */
public final class ChequeService {

    private ChequeService() {}

    public static final String IN_CIRCULATION = "در جریان";
    public static final String CLEARED = "وصول شده";
    public static final String BOUNCED = "برگشتی";
    public static final String PAID = "پرداخت شده";

    /** ثبت دستی چک (دریافتی از مشتری / پرداختی به تأمین‌کننده) */
    public static long register(String direction, String number, String bank, long amount,
                                String dueDateJ, long partyId, String partyName, String note) {
        if (amount <= 0) throw new RuntimeException("مبلغ چک نامعتبر است.");
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String dueG = Jalali.parse(dueDateJ).toString();
        Database.begin();
        try {
            long id = Database.insert(
"""
INSERT INTO cheques(direction,number,bank,amount,due_date_g,due_date_j,
                status,party_id,party_name,note,created_at) VALUES(?,?,?,?,?,?,?, ?,?,?,datetime('now','localtime'))
""",
                    direction, number, bank, amount, dueG, dueDateJ, IN_CIRCULATION, partyId, partyName, note);
            // اثر حسابداری چک دستی
            String dateG = LocalDate.now().toString();
            String dateJ = Jalali.today();
            if ("received".equals(direction)) {
                long custId = partyId;
                if (custId <= 0) throw new RuntimeException("برای چک دریافتی باید مشتری انتخاب شود.");
                long recv = AccountingService.accountId(AccountingService.RECEIVABLE_CHEQUE);
                long ar = AccountingService.accountId(AccountingService.AR);
                AccountingService.post(dateG, dateJ, "ثبت چک دریافتی شماره " + number + " از " + partyName,
                        "cheque", id,
                        List.of(new AccountingService.Line(recv, amount, 0),
                                new AccountingService.Line(ar, 0, amount, custId, true, "چک " + number)), user);
            } else {
                long supId = partyId;
                if (supId <= 0) throw new RuntimeException("برای چک پرداختی باید تأمین‌کننده انتخاب شود.");
                long iss = AccountingService.accountId(AccountingService.ISSUED_CHEQUE);
                long ap = AccountingService.accountId(AccountingService.AP);
                AccountingService.post(dateG, dateJ, "ثبت چک پرداختی شماره " + number + " به " + partyName,
                        "cheque", id,
                        List.of(new AccountingService.Line(ap, amount, 0, supId, false, "چک " + number),
                                new AccountingService.Line(iss, 0, amount)), user);
            }
            AuthService.log("ثبت چک", "چک " + (direction.equals("received") ? "دریافتی" : "پرداختی") + " " + number);
            Database.commit();
            return id;
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    /** تغییر وضعیت چک با اثر حسابداری: وصول، برگشت، پرداخت */
    public static void setStatus(long chequeId, String newStatus, Long accountId) {
        Map<String, Object> r = Database.row("SELECT * FROM cheques WHERE id=?", chequeId);
        if (r == null) throw new RuntimeException("چک یافت نشد.");
        M.Cheque c = M.Cheque.from(r);
        String user = AuthService.current != null ? AuthService.current.username : "system";
        String dateG = LocalDate.now().toString();
        String dateJ = Jalali.today();
        Database.begin();
        try {
            if ("received".equals(c.direction) && CLEARED.equals(newStatus)) {
                if (accountId == null || accountId <= 0) throw new RuntimeException("حساب وصول (صندوق/بانک) را انتخاب کنید.");
                long recv = AccountingService.accountId(AccountingService.RECEIVABLE_CHEQUE);
                AccountingService.post(dateG, dateJ, "وصول چک دریافتی " + c.number, "cheque_status", c.id,
                        List.of(new AccountingService.Line(accountId, c.amount, 0),
                                new AccountingService.Line(recv, 0, c.amount)), user);
            } else if ("received".equals(c.direction) && BOUNCED.equals(newStatus)) {
                long recv = AccountingService.accountId(AccountingService.RECEIVABLE_CHEQUE);
                long ar = AccountingService.accountId(AccountingService.AR);
                AccountingService.post(dateG, dateJ, "برگشت چک دریافتی " + c.number, "cheque_status", c.id,
                        List.of(new AccountingService.Line(ar, c.amount, 0, c.partyId, true, "چک برگشتی " + c.number),
                                new AccountingService.Line(recv, 0, c.amount)), user);
            } else if ("issued".equals(c.direction) && PAID.equals(newStatus)) {
                if (accountId == null || accountId <= 0) throw new RuntimeException("حساب پرداخت (صندوق/بانک) را انتخاب کنید.");
                long iss = AccountingService.accountId(AccountingService.ISSUED_CHEQUE);
                AccountingService.post(dateG, dateJ, "پرداخت چک " + c.number + " به " + c.partyName, "cheque_status", c.id,
                        List.of(new AccountingService.Line(iss, c.amount, 0),
                                new AccountingService.Line(accountId, 0, c.amount)), user);
            } else if ("issued".equals(c.direction) && BOUNCED.equals(newStatus)) {
                long iss = AccountingService.accountId(AccountingService.ISSUED_CHEQUE);
                long ap = AccountingService.accountId(AccountingService.AP);
                AccountingService.post(dateG, dateJ, "برگشت چک پرداختی " + c.number, "cheque_status", c.id,
                        List.of(new AccountingService.Line(iss, c.amount, 0),
                                new AccountingService.Line(ap, 0, c.amount, c.partyId, false, "چک برگشتی " + c.number)), user);
            } else {
                throw new RuntimeException("تغییر وضعیت از «" + c.status + "» به «" + newStatus + "» مجاز نیست.");
            }
            Database.update("UPDATE cheques SET status=?, account_id=COALESCE(?,account_id) WHERE id=?",
                    newStatus, accountId, chequeId);
            AuthService.log("وضعیت چک", "چک " + c.number + " به وضعیت «" + newStatus + "» تغییر یافت");
            Database.commit();
        } catch (Exception e) {
            Database.rollback();
            throw e;
        }
    }

    public static List<M.Cheque> search(String direction, String status, String text) {
        List<M.Cheque> out = new java.util.ArrayList<>();
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        for (Map<String, Object> r : Database.rows(
"""

                SELECT * FROM cheques
                WHERE (? IS NULL OR direction=?)
                  AND (? IS NULL OR status=?)
                  AND (? IS NULL OR number LIKE ? OR bank LIKE ? OR party_name LIKE ?)
                ORDER BY due_date_g
""", direction, direction, status, status,
                text == null || text.isBlank() ? null : like, like, like, like)) {
            out.add(M.Cheque.from(r));
        }
        return out;
    }

    /** چک‌های نزدیک به سررسید */
    public static List<M.Cheque> dueSoon(int days) {
        List<M.Cheque> out = new java.util.ArrayList<>();
        String until = LocalDate.now().plusDays(days).toString();
        for (Map<String, Object> r : Database.rows(
"""

                SELECT * FROM cheques WHERE status='در جریان' AND due_date_g<=?
                ORDER BY due_date_g
""", until)) {
            out.add(M.Cheque.from(r));
        }
        return out;
    }
}
