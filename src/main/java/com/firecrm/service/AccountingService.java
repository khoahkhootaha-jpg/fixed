package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Fmt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** موتور حسابداری دفتردوگانه: ثبت اسناد خودکار، تراز، سود و زیان، گردش حساب */
public final class AccountingService {

    private AccountingService() {}

    // کدهای حساب‌های ثابت
    public static final String CASH = "101", BANK = "102", INVENTORY = "103", AR = "104",
            RECEIVABLE_CHEQUE = "105", AP = "201", ISSUED_CHEQUE = "202", TAX_PAYABLE = "203",
            SALES_INCOME = "401", OTHER_INCOME = "402", COGS = "501", OPEX = "502",
            SALES_DISCOUNT = "503", PURCHASE = "504";

    /** یک خط سند حسابداری */
    public static class Line {
        public final long accountId, debit, credit, customerId, supplierId;
        public final String memo;
        public Line(long accountId, long debit, long credit) { this(accountId, debit, credit, 0, 0, null); }
        public Line(long accountId, long debit, long credit, long partyId, boolean isCustomer, String memo) {
            this(accountId, debit, credit, isCustomer ? partyId : 0, isCustomer ? 0 : partyId, memo);
        }
        public Line(long accountId, long debit, long credit, long customerId, long supplierId, String memo) {
            this.accountId = accountId; this.debit = debit; this.credit = credit;
            this.customerId = customerId; this.supplierId = supplierId; this.memo = memo;
        }
    }

    public static long accountId(String code) {
        Object o = Database.scalar("SELECT id FROM accounts WHERE code=?", code);
        if (o == null) throw new RuntimeException("حساب با کد " + code + " یافت نشد.");
        return ((Number) o).longValue();
    }

    /**
     * ثبت سند حسابداری — باید داخل تراکنش فراخوانی شود.
     * کنترل توازن بدهکار/بستانکار پیش از ثبت انجام می‌شود.
     */
    public static long post(String dateG, String dateJ, String description, String refType,
                            long refId, List<Line> lines, String user) {
        long debit = 0, credit = 0;
        for (Line l : lines) { debit += l.debit; credit += l.credit; }
        if (debit != credit || debit == 0)
            throw new RuntimeException("سند نامتوازن است: بدهکار " + Fmt.money(debit) + " / بستانکار " + Fmt.money(credit));
        long number = Database.scalarLong("SELECT COALESCE(MAX(number),0)+1 FROM journal");
        long jid = Database.insert(
                "INSERT INTO journal(number,date_g,date_j,description,ref_type,ref_id,created_by) VALUES(?,?,?,?,?,?,?)",
                number, dateG, dateJ, description, refType, refId, user);
        for (Line l : lines) {
            Database.insert(
"""
INSERT INTO journal_lines(journal_id,account_id,debit,credit,customer_id,supplier_id,memo)
                               VALUES(?,?,?,?,?,?,?)
""",
                    jid, l.accountId, l.debit, l.credit, l.customerId, l.supplierId, l.memo);
        }
        return jid;
    }

    /** مانده حساب (بدهکار مثبت، بستانکار منفی) — اسناد معکوس‌شده محاسبه نمی‌شوند */
    public static long balance(long accountId) {
        return Database.scalarLong(
"""

                SELECT COALESCE(SUM(debit),0)-COALESCE(SUM(credit),0) FROM journal_lines l
                JOIN journal j ON j.id=l.journal_id
                WHERE l.account_id=? AND j.reversed=0
                """, accountId);
    }

    /** مانده بدهی مشتری (مثبت = مشتری بدهکار است) */
    public static long customerBalance(long customerId) {
        return Database.scalarLong(
"""

                SELECT COALESCE(SUM(debit),0)-COALESCE(SUM(credit),0) FROM journal_lines l
                JOIN journal j ON j.id=l.journal_id
                WHERE l.account_id=? AND l.customer_id=? AND j.reversed=0
                """,
                accountId(AR), customerId);
    }

    /** مانده بدهی ما به تأمین‌کننده (مثبت = بدهکاریم) */
    public static long supplierBalance(long supplierId) {
        return Database.scalarLong(
"""

                SELECT COALESCE(SUM(credit),0)-COALESCE(SUM(debit),0) FROM journal_lines l
                JOIN journal j ON j.id=l.journal_id
                WHERE l.account_id=? AND l.supplier_id=? AND j.reversed=0
                """,
                accountId(AP), supplierId);
    }

    public static class AccountRow {
        public String code, name, type;
        public long debit, credit, balance; // balance = بدهکار - بستانکار
    }

    /** تراز آزمایشی در بازه تاریخ (تاریخ شمسی) */
    public static List<AccountRow> trialBalance(String fromJ, String toJ) {
        String sql = """

            SELECT a.code, a.name, a.type,
                   COALESCE(SUM(l.debit),0) AS debit, COALESCE(SUM(l.credit),0) AS credit
            FROM journal_lines l
            JOIN journal j ON j.id = l.journal_id
            JOIN accounts a ON a.id = l.account_id
            WHERE j.reversed=0 AND (? IS NULL OR j.date_j >= ?) AND (? IS NULL OR j.date_j <= ?)
            GROUP BY a.id ORDER BY a.code
""";
        List<AccountRow> out = new ArrayList<>();
        for (Map<String, Object> r : Database.rows(sql, fromJ, fromJ, toJ, toJ)) {
            AccountRow a = new AccountRow();
            a.code = M.str(r, "code"); a.name = M.str(r, "name"); a.type = M.str(r, "type");
            a.debit = M.lng(r, "debit"); a.credit = M.lng(r, "credit");
            a.balance = a.debit - a.credit;
            out.add(a);
        }
        return out;
    }

    /** گردش حساب یک حساب در بازه، همراه مانده تجمعی */
    public static List<Map<String, Object>> turnover(long accountId, String fromJ, String toJ) {
        return Database.rows(
"""

            SELECT j.number, j.date_j, j.description, l.debit, l.credit, l.memo, l.customer_id, l.supplier_id
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id
            WHERE l.account_id=? AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
            ORDER BY j.id
""", accountId, fromJ, fromJ, toJ, toJ);
    }

    /** دفتر روزنامه کل در بازه */
    public static List<Map<String, Object>> generalJournal(String fromJ, String toJ) {
        return Database.rows(
"""

            SELECT j.id, j.number, j.date_j, j.description, j.ref_type, j.created_by,
                   COALESCE((SELECT SUM(debit) FROM journal_lines WHERE journal_id=j.id),0) AS debit,
                   COALESCE((SELECT SUM(credit) FROM journal_lines WHERE journal_id=j.id),0) AS credit
            FROM journal j
            WHERE (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
            ORDER BY j.id
""", fromJ, fromJ, toJ, toJ);
    }

    /** سود و زیان در بازه شمسی */
    public static Map<String, Long> profitLoss(String fromJ, String toJ) {
        Map<String, Long> out = new LinkedHashMap<>();
        long revenue = sumType(fromJ, toJ, "('income')", "credit", "debit");
        long expenses = sumType(fromJ, toJ, "('expense')", "debit", "credit");
        long cogs = typeSum(fromJ, toJ, COGS);
        long opex = typeSum(fromJ, toJ, OPEX);
        long discounts = typeSum(fromJ, toJ, SALES_DISCOUNT);
        long otherIncome = typeIncome(fromJ, toJ, OTHER_INCOME);
        long grossProfit = revenue - cogs - discounts;
        long net = grossProfit + otherIncome - opex;
        out.put("درآمد فروش", revenue);
        out.put("سایر درآمد", otherIncome);
        out.put("بهای تمام‌شده کالای فروش‌رفته", cogs);
        out.put("تخفیفات فروش", discounts);
        out.put("سود ناخالص", grossProfit);
        out.put("هزینه‌های عملیاتی", opex);
        out.put("سود خالص", net);
        out.put("_هزینه کل", expenses);
        return out;
    }

    private static long sumType(String fromJ, String toJ, String types, String pos, String neg) {
        return Database.scalarLong(
"""

            SELECT COALESCE(SUM(CASE WHEN a.type IN %s THEN l.%s ELSE 0 END),0)
                 - COALESCE(SUM(CASE WHEN a.type IN %s THEN l.%s ELSE 0 END),0)
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id JOIN accounts a ON a.id=l.account_id
            WHERE j.reversed=0 AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
"""

                .formatted(types, pos, types, neg), fromJ, fromJ, toJ, toJ);
    }

    private static long typeSum(String fromJ, String toJ, String code) {
        return Database.scalarLong(
"""

            SELECT COALESCE(SUM(l.debit),0)-COALESCE(SUM(l.credit),0)
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id JOIN accounts a ON a.id=l.account_id
            WHERE a.code=? AND j.reversed=0 AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
""",
                code, fromJ, fromJ, toJ, toJ);
    }

    private static long typeIncome(String fromJ, String toJ, String code) {
        return Database.scalarLong(
"""

            SELECT COALESCE(SUM(l.credit),0)-COALESCE(SUM(l.debit),0)
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id JOIN accounts a ON a.id=l.account_id
            WHERE a.code=? AND j.reversed=0 AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
""",
                code, fromJ, fromJ, toJ, toJ);
    }

    /** فروش ۶ ماه اخیر برای نمودار داشبورد — [برچسب شمسی, مبلغ] */
    public static List<Map<String, Object>> monthlySales() {
        return Database.rows(
"""

            SELECT substr(date_j,1,7) AS ym, MIN(date_j) AS d, SUM(total) AS amount, COUNT(*) AS cnt
            FROM invoices WHERE type='sale' AND status='active'
            GROUP BY ym ORDER BY ym DESC LIMIT 6
""");
    }

    /** درآمد و هزینه ماهانه (از اسناد حسابداری) برای نمودار — ۱۲ ماه اخیر */
    public static List<Map<String, Object>> monthlyIncomeExpense() {
        return Database.rows(
"""

            SELECT substr(j.date_j,1,7) AS ym,
                   COALESCE(SUM(CASE WHEN a.type='income' THEN l.credit-l.debit ELSE 0 END),0) AS income,
                   COALESCE(SUM(CASE WHEN a.type='expense' THEN l.debit-l.credit ELSE 0 END),0) AS expense
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id JOIN accounts a ON a.id=l.account_id
            WHERE j.reversed=0
            GROUP BY ym ORDER BY ym DESC LIMIT 12
""");
    }

    /** گردش صندوق/بانک (لیست تغییرات حساب‌های نقدی) */
    public static List<Map<String, Object>> cashBook(long accountId, String fromJ, String toJ) {
        return Database.rows(
"""

            SELECT j.number, j.date_j, j.description, l.debit, l.credit, l.memo
            FROM journal_lines l JOIN journal j ON j.id=l.journal_id
            WHERE l.account_id=? AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
            ORDER BY j.id
""", accountId, fromJ, fromJ, toJ, toJ);
    }

    public static List<M.Account> accounts() {
        List<M.Account> out = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM accounts ORDER BY code")) out.add(M.Account.from(r));
        return out;
    }

    public static List<M.Account> cashAccounts() {
        List<M.Account> out = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM accounts WHERE is_cash=1 ORDER BY code")) out.add(M.Account.from(r));
        return out;
    }
}
