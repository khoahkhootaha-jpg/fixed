package com.firecrm;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.AuthService;
import com.firecrm.service.InvoiceService;
import com.firecrm.service.ReportService;
import com.firecrm.util.Jalali;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** تست‌های یکپارچگی هسته: تقویم شمسی، تراکنش فاکتور، حسابداری دفتردوگانه، PDF فارسی */
public class CoreTest {

    static {
        System.setProperty("firecrm.data", "/tmp/firecrm-test");
        new File("/tmp/firecrm-test/firecrm.db").delete();
    }

    @Test
    void jalaliConversion() {
        // نقاط مرجع شناخته‌شده
        assertEquals(LocalDate.of(2024, 3, 20), Jalali.toGregorian(1403, 1, 1));
        assertEquals(LocalDate.of(2025, 3, 21), Jalali.toGregorian(1404, 1, 1));
        assertEquals("1403/05/21", Jalali.toJalaliStr(LocalDate.of(2024, 8, 11)));
        // سال کبیسه 1403: اسفند ۳۰ روز
        assertEquals(30, Jalali.monthLength(1403, 12));
        assertEquals(29, Jalali.monthLength(1404, 12));
        // رفت و برگشت یک بازه کامل
        LocalDate d = LocalDate.of(2025, 1, 1);
        for (int i = 0; i < 800; i++) {
            LocalDate dd = d.plusDays(i);
            assertEquals(dd, Jalali.toGregorian(Jalali.from(dd)[0], Jalali.from(dd)[1], Jalali.from(dd)[2]),
                    "roundtrip failed for " + dd);
        }
        assertEquals(LocalDate.of(2024, 12, 31), Jalali.parse("1403/10/11"));
    }

    @Test
    void invoiceTransactionFlow() {
        Database.get();
        assertNotNull(AuthService.login("admin", "admin123"), "ورود مدیر ناموفق بود");

        Map<String, Object> p = Database.row("SELECT * FROM products WHERE code='FP-1002'");
        long pid = M.lng(p, "id");
        int stockBefore = M.ing(p, "stock");
        long arBefore = AccountingService.customerBalance(1);

        // صدور فاکتور فروش: 2 عدد کپسول 6 کیلویی، پرداخت نصف مبلغ نقدی
        List<InvoiceService.ItemInput> items = List.of(new InvoiceService.ItemInput(pid, "کپسول ۶ کیلویی", 2, 1180000));
        long invId = InvoiceService.create("sale", 1, Jalali.today(), items, 50000, true,
                "cash", 1000000, AccountingService.accountId(AccountingService.CASH), null, "تست");

        M.Invoice inv = M.Invoice.from(Database.row("SELECT * FROM invoices WHERE id=?", invId));
        assertEquals(2360000, inv.subtotal);
        assertEquals(50000, inv.discount);
        assertEquals(231000, inv.taxAmount); // ۱۰٪ از (۲,۳۶۰,۰۰۰ − ۵۰,۰۰۰)
        assertEquals(2541000, inv.total);
        assertEquals(1000000, inv.paid);
        assertEquals(1541000, inv.balance);

        // موجودی انبار کاهش یافته
        int stockAfter = M.ing(Database.row("SELECT stock FROM products WHERE id=?", pid), "stock");
        assertEquals(stockBefore - 2, stockAfter);

        // مانده مشتری: افزایش به اندازه مانده فاکتور
        assertEquals(arBefore + 1541000, AccountingService.customerBalance(1));

        // تراز آزمایشی: بدهکار = بستانکار
        List<AccountingService.AccountRow> tb = AccountingService.trialBalance(null, null);
        long d = 0, c = 0;
        for (AccountingService.AccountRow r : tb) { d += r.debit; c += r.credit; }
        assertEquals(d, c, "تراز آزمایشی نامتوازن است");

        // ابطال: برگشت موجودی و سند معکوس
        InvoiceService.voidInvoice(invId, "تست ابطال");
        int stockRestored = M.ing(Database.row("SELECT stock FROM products WHERE id=?", pid), "stock");
        assertEquals(stockBefore, stockRestored);
        assertEquals(arBefore - 1000000, AccountingService.customerBalance(1),
                "پس از ابطال، دریافتی ۱۰۰۰٬۰۰۰ تومانی مشتری به‌صورت بستانکاری باقی می‌ماند");
        assertEquals("void", Database.scalar("SELECT status FROM invoices WHERE id=?", invId));

        tb = AccountingService.trialBalance(null, null);
        d = 0; c = 0;
        for (AccountingService.AccountRow r : tb) { d += r.debit; c += r.credit; }
        assertEquals(d, c, "پس از ابطال، تراز نامتوازن شد");
    }

    @Test
    void invoicePdfPersian() throws Exception {
        Database.get();
        AuthService.login("admin", "admin123");
        // ساخت فاکتور مستقل برای تست PDF
        List<InvoiceService.ItemInput> items = List.of(
                new InvoiceService.ItemInput(0, "کپسول آتش‌نشانی پودر و گاز ۲ کیلویی", 3, 420000),
                new InvoiceService.ItemInput(0, "جعبه کمک‌های اولیه ۲۵ نفره", 1, 1050000));
        long invId = InvoiceService.create("sale", 0, Jalali.today(), items, 100000, false,
                "cash", 0, null, null, "تست تولید PDF فارسی");
        M.Invoice inv = M.Invoice.from(Database.row("SELECT * FROM invoices WHERE id=?", invId));
        File out = new File("/tmp/firecrm-test/invoice-test.pdf");
        String path = ReportService.exportPdf(inv, InvoiceService.items(inv.id), out);
        assertTrue(new File(path).exists() && new File(path).length() > 10000, "PDF تولید نشد");
        System.out.println("PDF OK: " + path + " (" + new File(path).length() + " bytes)");
    }
}
