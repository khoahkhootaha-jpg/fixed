package com.firecrm.model;

import java.time.LocalDate;
import java.util.Map;

/** مدل‌های داده برنامه — همه موجودیت‌ها با فیلدهای عمومی برای استفاده ساده در UI */
public final class M {

    private M() {}

    public static String str(Map<String, Object> r, String k) {
        Object o = r.get(k);
        return o == null ? null : String.valueOf(o);
    }
    public static long lng(Map<String, Object> r, String k) {
        Object o = r.get(k);
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }
    public static int ing(Map<String, Object> r, String k) { return (int) lng(r, k); }

    public static class Account {
        public long id; public String code, name, type; public int isCash;
        public static Account from(Map<String, Object> r) {
            Account a = new Account();
            a.id = lng(r, "id"); a.code = str(r, "code"); a.name = str(r, "name");
            a.type = str(r, "type"); a.isCash = ing(r, "is_cash");
            return a;
        }
    }

    public static class User {
        public long id; public String username, pass, fullName, role; public int active;
        public static User from(Map<String, Object> r) {
            User u = new User();
            u.id = lng(r, "id"); u.username = str(r, "username"); u.pass = str(r, "pass");
            u.fullName = str(r, "full_name"); u.role = str(r, "role"); u.active = ing(r, "active");
            return u;
        }
        public boolean isAdmin() { return "admin".equals(role); }
    }

    public static class Customer {
        public long id; public String code, fullName, company, phone, address, notes, createdAt;
        public long balance; // مانده بدهی مشتری (مثبت = بدهکار است)
        public static Customer from(Map<String, Object> r) {
            Customer c = new Customer();
            c.id = lng(r, "id"); c.code = str(r, "code"); c.fullName = str(r, "full_name");
            c.company = str(r, "company"); c.phone = str(r, "phone"); c.address = str(r, "address");
            c.notes = str(r, "notes"); c.createdAt = str(r, "created_at");
            return c;
        }
        public String display() { return (code != null ? code + " - " : "") + fullName; }
    }

    public static class Supplier {
        public long id; public String code, name, phone, address, notes, createdAt;
        public long balance; // مانده بدهی ما به تأمین‌کننده
        public static Supplier from(Map<String, Object> r) {
            Supplier s = new Supplier();
            s.id = lng(r, "id"); s.code = str(r, "code"); s.name = str(r, "name");
            s.phone = str(r, "phone"); s.address = str(r, "address"); s.notes = str(r, "notes");
            s.createdAt = str(r, "created_at");
            return s;
        }
    }

    public static class Product {
        public long id; public String code, name, barcode, category, unit, description;
        public long buyPrice, sellPrice; public int stock, minStock, isService;
        public static Product from(Map<String, Object> r) {
            Product p = new Product();
            p.id = lng(r, "id"); p.code = str(r, "code"); p.name = str(r, "name");
            p.barcode = str(r, "barcode"); p.category = str(r, "category"); p.unit = str(r, "unit");
            p.description = str(r, "description");
            p.buyPrice = lng(r, "buy_price"); p.sellPrice = lng(r, "sell_price");
            p.stock = ing(r, "stock"); p.minStock = ing(r, "min_stock"); p.isService = ing(r, "is_service");
            return p;
        }
        public boolean lowStock() { return isService == 0 && minStock > 0 && stock <= minStock; }
    }

    public static class Invoice {
        public long id; public String number, type; public long customerId; public String customerName;
        public String dateG, dateJ; public long subtotal, discount, taxAmount, total, paid, balance, cogs;
        public int taxRate; public String paymentMethod, status, notes, createdBy, createdAt, voidReason;
        public static Invoice from(Map<String, Object> r) {
            Invoice i = new Invoice();
            i.id = lng(r, "id"); i.number = str(r, "number"); i.type = str(r, "type");
            i.customerId = lng(r, "customer_id"); i.customerName = str(r, "customer_name");
            i.dateG = str(r, "date_g"); i.dateJ = str(r, "date_j");
            i.subtotal = lng(r, "subtotal"); i.discount = lng(r, "discount");
            i.taxRate = ing(r, "tax_rate"); i.taxAmount = lng(r, "tax_amount");
            i.total = lng(r, "total"); i.paid = lng(r, "paid"); i.balance = lng(r, "balance");
            i.cogs = lng(r, "cogs"); i.paymentMethod = str(r, "payment_method");
            i.status = str(r, "status"); i.notes = str(r, "notes");
            i.createdBy = str(r, "created_by"); i.createdAt = str(r, "created_at");
            i.voidReason = str(r, "void_reason");
            return i;
        }
        public boolean isProforma() { return "proforma".equals(type); }
    }

    public static class InvoiceItem {
        public long id, invoiceId, productId;
        public String name; public int qty; public long unitPrice, lineTotal;
        public static InvoiceItem from(Map<String, Object> r) {
            InvoiceItem i = new InvoiceItem();
            i.id = lng(r, "id"); i.invoiceId = lng(r, "invoice_id"); i.productId = lng(r, "product_id");
            i.name = str(r, "name"); i.qty = ing(r, "qty"); i.unitPrice = lng(r, "unit_price");
            i.lineTotal = lng(r, "line_total");
            return i;
        }
    }

    public static class Payment {
        public long id, refId, partyId, amount, accountId;
        public String direction, refType, method, accountName, partyName, dateG, dateJ, note, createdBy;
    }

    public static class JournalEntry {
        public long id, number; public String dateG, dateJ, description, refType, createdBy;
        public long debit, credit;
        public static JournalEntry from(Map<String, Object> r) {
            JournalEntry j = new JournalEntry();
            j.id = lng(r, "id"); j.number = lng(r, "number"); j.dateG = str(r, "date_g");
            j.dateJ = str(r, "date_j"); j.description = str(r, "description");
            j.refType = str(r, "ref_type"); j.createdBy = str(r, "created_by");
            j.debit = lng(r, "debit"); j.credit = lng(r, "credit");
            return j;
        }
    }

    public static class JournalLine {
        public long id, journalId, accountId, debit, credit, customerId, supplierId;
        public String accountCode, accountName, memo;
    }

    public static class Cheque {
        public long id, partyId, invoiceId, accountId, amount;
        public String direction, number, bank, dueDateG, dueDateJ, status, partyName, note;
        public static Cheque from(Map<String, Object> r) {
            Cheque c = new Cheque();
            c.id = lng(r, "id"); c.direction = str(r, "direction"); c.number = str(r, "number");
            c.bank = str(r, "bank"); c.amount = lng(r, "amount");
            c.dueDateG = str(r, "due_date_g"); c.dueDateJ = str(r, "due_date_j");
            c.status = str(r, "status"); c.partyId = lng(r, "party_id"); c.partyName = str(r, "party_name");
            c.invoiceId = lng(r, "invoice_id"); c.accountId = lng(r, "account_id"); c.note = str(r, "note");
            return c;
        }
    }

    public static class Purchase {
        public long id; public String number, dateG, dateJ, status, notes, createdBy;
        public long supplierId; public String supplierName;
        public long total, paid, balance;
        public static Purchase from(Map<String, Object> r) {
            Purchase p = new Purchase();
            p.id = lng(r, "id"); p.number = str(r, "number"); p.dateG = str(r, "date_g");
            p.dateJ = str(r, "date_j"); p.supplierId = lng(r, "supplier_id");
            p.supplierName = str(r, "supplier_name"); p.total = lng(r, "total");
            p.paid = lng(r, "paid"); p.balance = lng(r, "balance"); p.status = str(r, "status");
            p.notes = str(r, "notes"); p.createdBy = str(r, "created_by");
            return p;
        }
    }

    public static class Extinguisher {
        public long id, customerId; public String serial, type, capacity, weight;
        public String manufactureDateJ, chargeDateJ, nextServiceDateJ, nextServiceDateG;
        public String status, customerName, location, notes;
        public static Extinguisher from(Map<String, Object> r) {
            Extinguisher e = new Extinguisher();
            e.id = lng(r, "id"); e.serial = str(r, "serial"); e.type = str(r, "type");
            e.capacity = str(r, "capacity"); e.weight = str(r, "weight");
            e.manufactureDateJ = str(r, "manufacture_date_j"); e.chargeDateJ = str(r, "charge_date_j");
            e.nextServiceDateJ = str(r, "next_service_date_j"); e.nextServiceDateG = str(r, "next_service_date_g");
            e.status = str(r, "status"); e.customerId = lng(r, "customer_id");
            e.customerName = str(r, "customer_name"); e.location = str(r, "location"); e.notes = str(r, "notes");
            return e;
        }
    }

    public static class ExtService {
        public long id, extinguisherId, cost; public String serial;
        public String type, dateJ, dateG, nextDateJ, nextDateG, note, createdBy;
    }

    public static class StockMove {
        public long id, productId, qty, unitCost, refId;
        public String direction, refType, dateJ, productName, note;
        public static StockMove from(Map<String, Object> r) {
            StockMove s = new StockMove();
            s.id = lng(r, "id"); s.productId = lng(r, "product_id"); s.qty = lng(r, "qty");
            s.unitCost = lng(r, "unit_cost"); s.refId = lng(r, "ref_id");
            s.direction = str(r, "direction"); s.refType = str(r, "ref_type");
            s.dateJ = str(r, "date_j"); s.productName = str(r, "product_name"); s.note = str(r, "note");
            return s;
        }
    }
}
