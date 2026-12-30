package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.ExportService;
import com.firecrm.service.InvoiceService;
import com.firecrm.service.PurchaseService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.JDateField;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * نمای گزارش‌ها: فروش، خرید، سود و زیان، موجودی انبار، بدهکاران و بستانکاران، گردش حساب مشتری.
 * هر گزارش خروجی Excel و ردیف جمع کل دارد. تمام تاریخ‌ها شمسی هستند.
 */
public class ReportsView extends VBox {

    public ReportsView() {
        getStyleClass().add("page");
        setSpacing(10);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
                salesTab(),
                purchasesTab(),
                profitLossTab(),
                inventoryTab(),
                debtorsTab(),
                customerLedgerTab());
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().addAll(Ui.h1("گزارش‌ها"), tabs);
    }

    public void refresh() {
        // داده‌های گزارش با دکمه «نمایش گزارش» در هر تب بارگذاری می‌شوند
    }

    // ================= ابزارهای مشترک =================

    private static String monthStart() {
        return Jalali.format(Jalali.currentJalaliYear(), Jalali.currentJalaliMonth(), 1);
    }

    /** تاریخ شمسی معتبر یا null اگر خالی باشد */
    private static String validDate(JDateField f, String title) {
        if (f.isEmpty()) return null;
        if (f.getGregorian() == null)
            throw new RuntimeException("تاریخ «" + title + "» نامعتبر است. قالب درست: 1403/05/12");
        return f.getText();
    }

    private static String statusFa(String s) {
        if (s == null) return "";
        return switch (s) {
            case "active" -> "فعال";
            case "void" -> "ابطال‌شده";
            case "converted" -> "تبدیل‌شده";
            default -> s;
        };
    }

    private static String strOr(Map<String, Object> r, String key, String def) {
        String s = M.str(r, key);
        return s == null || s.isBlank() ? def : s;
    }

    private static Label total(String title, String value) {
        Label l = Ui.lbl(title + ": " + value);
        l.getStyleClass().add("money");
        return l;
    }

    private static HBox totalsBar(Label... labels) {
        HBox h = new HBox(20, labels);
        h.setAlignment(Pos.CENTER_RIGHT);
        h.getStyleClass().add("toolbar");
        return h;
    }

    private static HBox dateBar(JDateField from, JDateField to, Button show, Button excel) {
        HBox h = new HBox(8, Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show);
        if (excel != null) h.getChildren().add(excel);
        h.setAlignment(Pos.CENTER_RIGHT);
        h.getStyleClass().add("toolbar");
        return h;
    }

    private static Tab tab(String title, Node content) {
        Tab t = new Tab(title, content);
        t.setClosable(false);
        return t;
    }

    /** خروجی Excel از ردیف‌های متنی با انتخاب مسیر توسط کاربر */
    private void exportExcel(String[] headers, List<String[]> data, String sheet) {
        try {
            if (data.isEmpty()) {
                Dialogs.info("داده‌ای برای خروجی وجود ندارد. ابتدا گزارش را نمایش دهید.");
                return;
            }
            FileChooser fc = new FileChooser();
            fc.setTitle("ذخیره خروجی اکسل");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("فایل اکسل", "*.xlsx"));
            fc.setInitialFileName(sheet.replace(" ", "-") + "-" + Jalali.today().replace("/", "-") + ".xlsx");
            File f = fc.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
            if (f == null) return;
            ExportService.excel(data.toArray(new String[0][0]), headers, f, sheet);
            Dialogs.info("خروجی اکسل با موفقیت ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) {
            Dialogs.error("خطا در تولید خروجی اکسل", ex);
        }
    }

    // ================= 1) گزارش فروش =================

    private Tab salesTab() {
        JDateField from = new JDateField(monthStart());
        JDateField to = new JDateField(Jalali.today());
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().addAll(
                Ui.centerCol("شماره", r -> M.str(r, "number"), 110),
                Ui.col("مشتری", r -> strOr(r, "customer_name", "متفرقه"), 180),
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j")), 100),
                Ui.moneyCol("مبلغ کل", r -> M.lng(r, "total"), 130),
                Ui.moneyCol("پرداخت‌شده", r -> M.lng(r, "paid"), 130),
                Ui.moneyCol("مانده", r -> M.lng(r, "balance"), 130),
                Ui.centerCol("وضعیت", r -> statusFa(M.str(r, "status")), 110));
        VBox.setVgrow(table, Priority.ALWAYS);

        HBox totals = totalsBar(Ui.hint("برای مشاهده، گزارش را نمایش دهید"));

        Button show = Ui.btnPrimary("نمایش گزارش");
        show.setOnAction(e -> {
            try {
                String f = validDate(from, "از"), t = validDate(to, "تا");
                List<Map<String, Object>> rows =
                        InvoiceService.search(null, "sale", null, f, t, 1000);
                table.setItems(FXCollections.observableArrayList(rows));
                Map<String, Object> tot = InvoiceService.totals(f, t, "sale");
                long gross = Database.scalarLong(
"""

                        SELECT COALESCE(SUM(total-cogs),0) FROM invoices
                        WHERE type='sale' AND status='active'
                        AND (? IS NULL OR date_j>=?) AND (? IS NULL OR date_j<=?)
""", f, f, t, t);
                totals.getChildren().setAll(
                        total("تعداد", Fmt.fa(String.valueOf(M.ing(tot, "cnt")))),
                        total("جمع کل", Fmt.money(M.lng(tot, "total")) + " تومان"),
                        total("جمع پرداخت", Fmt.money(M.lng(tot, "paid")) + " تومان"),
                        total("جمع مانده", Fmt.money(M.lng(tot, "balance")) + " تومان"),
                        total("سود ناخالص تقریبی", Fmt.money(gross) + " تومان"));
            } catch (Exception ex) {
                Dialogs.error("خطا در گزارش فروش", ex);
            }
        });

        Button excel = Ui.btn("خروجی Excel");
        excel.setOnAction(e -> {
            try {
                List<String[]> data = new ArrayList<>();
                for (Map<String, Object> r : table.getItems())
                    data.add(new String[]{
                            M.str(r, "number"), strOr(r, "customer_name", "متفرقه"),
                            M.str(r, "date_j"), Fmt.money(M.lng(r, "total")),
                            Fmt.money(M.lng(r, "paid")), Fmt.money(M.lng(r, "balance")),
                            statusFa(M.str(r, "status"))});
                exportExcel(new String[]{"شماره", "مشتری", "تاریخ", "مبلغ کل", "پرداخت‌شده", "مانده", "وضعیت"},
                        data, "گزارش فروش");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        VBox v = new VBox(10, dateBar(from, to, show, excel), totals, table);
        v.getStyleClass().add("page");
        return tab("گزارش فروش", v);
    }

    // ================= 2) گزارش خرید =================

    private Tab purchasesTab() {
        JDateField from = new JDateField(monthStart());
        JDateField to = new JDateField(Jalali.today());
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().addAll(
                Ui.centerCol("شماره", r -> M.str(r, "number"), 110),
                Ui.col("تأمین‌کننده", r -> strOr(r, "supplier_name", "نامشخص"), 180),
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j")), 100),
                Ui.moneyCol("جمع کل", r -> M.lng(r, "total"), 130),
                Ui.moneyCol("پرداخت‌شده", r -> M.lng(r, "paid"), 130),
                Ui.moneyCol("مانده", r -> M.lng(r, "balance"), 130),
                Ui.centerCol("وضعیت", r -> statusFa(M.str(r, "status")), 110));
        VBox.setVgrow(table, Priority.ALWAYS);

        HBox totals = totalsBar(Ui.hint("برای مشاهده، گزارش را نمایش دهید"));

        Button show = Ui.btnPrimary("نمایش گزارش");
        show.setOnAction(e -> {
            try {
                String f = validDate(from, "از"), t = validDate(to, "تا");
                List<Map<String, Object>> rows =
                        PurchaseService.search(null, null, f, t, 1000);
                table.setItems(FXCollections.observableArrayList(rows));
                int cnt = 0;
                long sum = 0, paid = 0, bal = 0;
                for (Map<String, Object> r : rows) {
                    if (!"active".equals(M.str(r, "status"))) continue;
                    cnt++;
                    sum += M.lng(r, "total");
                    paid += M.lng(r, "paid");
                    bal += M.lng(r, "balance");
                }
                totals.getChildren().setAll(
                        total("تعداد", Fmt.fa(String.valueOf(cnt))),
                        total("جمع کل", Fmt.money(sum) + " تومان"),
                        total("جمع پرداخت", Fmt.money(paid) + " تومان"),
                        total("جمع مانده", Fmt.money(bal) + " تومان"));
            } catch (Exception ex) {
                Dialogs.error("خطا در گزارش خرید", ex);
            }
        });

        Button excel = Ui.btn("خروجی Excel");
        excel.setOnAction(e -> {
            try {
                List<String[]> data = new ArrayList<>();
                for (Map<String, Object> r : table.getItems())
                    data.add(new String[]{
                            M.str(r, "number"), strOr(r, "supplier_name", "نامشخص"),
                            M.str(r, "date_j"), Fmt.money(M.lng(r, "total")),
                            Fmt.money(M.lng(r, "paid")), Fmt.money(M.lng(r, "balance")),
                            statusFa(M.str(r, "status"))});
                exportExcel(new String[]{"شماره", "تأمین‌کننده", "تاریخ", "جمع کل", "پرداخت‌شده", "مانده", "وضعیت"},
                        data, "گزارش خرید");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        VBox v = new VBox(10, dateBar(from, to, show, excel), totals, table);
        v.getStyleClass().add("page");
        return tab("گزارش خرید", v);
    }

    // ================= 3) سود و زیان =================

    private Tab profitLossTab() {
        JDateField from = new JDateField(monthStart());
        JDateField to = new JDateField(Jalali.today());
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().addAll(
                Ui.col("بند", r -> M.str(r, "item"), 280),
                Ui.moneyCol("مبلغ", r -> M.lng(r, "amount"), 160));
        VBox.setVgrow(table, Priority.ALWAYS);

        VBox cards = new VBox(8);
        cards.setAlignment(Pos.CENTER_RIGHT);

        Button show = Ui.btnPrimary("نمایش گزارش");
        show.setOnAction(e -> {
            try {
                String f = validDate(from, "از"), t = validDate(to, "تا");
                Map<String, Long> pl = AccountingService.profitLoss(f, t);
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map.Entry<String, Long> en : pl.entrySet()) {
                    if (en.getKey().startsWith("_")) continue; // کلیدهای داخلی نمایش داده نمی‌شوند
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("item", en.getKey());
                    row.put("amount", en.getValue());
                    rows.add(row);
                }
                table.setItems(FXCollections.observableArrayList(rows));

                long revenue = pl.getOrDefault("درآمد فروش", 0L);
                long otherIncome = pl.getOrDefault("سایر درآمد", 0L);
                long cogs = pl.getOrDefault("بهای تمام‌شده کالای فروش‌رفته", 0L);
                long discounts = pl.getOrDefault("تخفیفات فروش", 0L);
                long gross = pl.getOrDefault("سود ناخالص", 0L);
                long opex = pl.getOrDefault("هزینه‌های عملیاتی", 0L);
                long net = pl.getOrDefault("سود خالص", 0L);

                cards.getChildren().setAll(
                        plCard("درآمد فروش", revenue, "c-green"),
                        plCard("سایر درآمد", otherIncome, "c-green"),
                        plCard("بهای تمام‌شده کالای فروش‌رفته", cogs, "c-red"),
                        plCard("تخفیفات فروش", discounts, "c-red"),
                        plCard("سود ناخالص", gross, "c-orange"),
                        plCard("هزینه‌های عملیاتی", opex, "c-red"),
                        plCard(net >= 0 ? "سود خالص" : "زیان خالص", net, net >= 0 ? "c-green" : "c-red"));
            } catch (Exception ex) {
                Dialogs.error("خطا در گزارش سود و زیان", ex);
            }
        });

        Button excel = Ui.btn("خروجی Excel");
        excel.setOnAction(e -> {
            try {
                List<String[]> data = new ArrayList<>();
                for (Map<String, Object> r : table.getItems())
                    data.add(new String[]{M.str(r, "item"), Fmt.money(M.lng(r, "amount"))});
                exportExcel(new String[]{"بند", "مبلغ (تومان)"}, data, "سود و زیان");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        Label note = Ui.hint("این گزارش از اسناد حسابداری ثبت‌شده محاسبه می‌شود؛ اسناد معکوس‌شده لحاظ نمی‌گردند.");
        VBox v = new VBox(10, dateBar(from, to, show, excel), cards, note, table);
        v.getStyleClass().add("page");
        return tab("سود و زیان", v);
    }

    private static Label plCard(String title, long value, String colorClass) {
        Label l = Ui.lbl(title + ": " + Fmt.money(value) + " تومان");
        l.getStyleClass().addAll("card-value", colorClass);
        return l;
    }

    // ================= 4) موجودی انبار =================

    private Tab inventoryTab() {
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().addAll(
                Ui.centerCol("کد", r -> M.str(r, "code"), 110),
                Ui.col("نام", r -> M.str(r, "name"), 240),
                Ui.col("دسته", r -> strOr(r, "category", "بدون دسته"), 140),
                Ui.centerCol("موجودی", r -> Fmt.fa(String.valueOf(M.ing(r, "stock"))), 90),
                Ui.centerCol("حداقل", r -> Fmt.fa(String.valueOf(M.ing(r, "min_stock"))), 90),
                Ui.moneyCol("ارزش موجودی", r -> M.lng(r, "stock") * M.lng(r, "buy_price"), 150),
                Ui.centerCol("وضعیت", r -> {
                    if (M.ing(r, "is_service") == 1) return "خدمات";
                    return M.ing(r, "min_stock") > 0 && M.ing(r, "stock") <= M.ing(r, "min_stock")
                            ? "کم‌موجود" : "مناسب";
                }, 100));
        VBox.setVgrow(table, Priority.ALWAYS);

        HBox totals = totalsBar(Ui.hint("برای مشاهده، گزارش را نمایش دهید"));

        Button show = Ui.btnPrimary("نمایش گزارش");
        show.setOnAction(e -> {
            try {
                List<Map<String, Object>> rows =
                        Database.rows("SELECT * FROM products ORDER BY code");
                table.setItems(FXCollections.observableArrayList(rows));
                long value = 0;
                int low = 0;
                for (Map<String, Object> r : rows) {
                    if (M.ing(r, "is_service") == 1) continue;
                    value += M.lng(r, "stock") * M.lng(r, "buy_price");
                    if (M.ing(r, "min_stock") > 0 && M.ing(r, "stock") <= M.ing(r, "min_stock")) low++;
                }
                totals.getChildren().setAll(
                        total("ارزش کل موجودی", Fmt.money(value) + " تومان"),
                        total("تعداد کالاهای کم‌موجود", Fmt.fa(String.valueOf(low))));
            } catch (Exception ex) {
                Dialogs.error("خطا در گزارش موجودی انبار", ex);
            }
        });

        Button excel = Ui.btn("خروجی Excel");
        excel.setOnAction(e -> {
            try {
                List<String[]> data = new ArrayList<>();
                for (Map<String, Object> r : table.getItems()) {
                    boolean low = M.ing(r, "is_service") == 0 && M.ing(r, "min_stock") > 0
                            && M.ing(r, "stock") <= M.ing(r, "min_stock");
                    data.add(new String[]{
                            M.str(r, "code"), M.str(r, "name"), strOr(r, "category", "بدون دسته"),
                            String.valueOf(M.ing(r, "stock")), String.valueOf(M.ing(r, "min_stock")),
                            Fmt.money(M.lng(r, "stock") * M.lng(r, "buy_price")),
                            M.ing(r, "is_service") == 1 ? "خدمات" : (low ? "کم‌موجود" : "مناسب")});
                }
                exportExcel(new String[]{"کد", "نام", "دسته", "موجودی", "حداقل", "ارزش موجودی", "وضعیت"},
                        data, "موجودی انبار");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        Label note = Ui.hint("گزارش موجودی به بازه تاریخ نیاز ندارد؛ وضعیت موجودی همه کالاها نمایش داده می‌شود.");
        VBox v = new VBox(10, new HBox(8, show, excel), totals, note, table);
        ((HBox) v.getChildren().get(0)).setAlignment(Pos.CENTER_RIGHT);
        ((HBox) v.getChildren().get(0)).getStyleClass().add("toolbar");
        v.getStyleClass().add("page");
        return tab("موجودی انبار", v);
    }

    // ================= 5) بدهکاران و بستانکاران =================

    private Tab debtorsTab() {
        TableView<Map<String, Object>> debtors = Ui.table();
        debtors.getColumns().addAll(
                Ui.centerCol("کد", r -> M.str(r, "code"), 100),
                Ui.col("نام مشتری", r -> M.str(r, "name"), 220),
                Ui.col("تلفن", r -> strOr(r, "phone", "—"), 140),
                Ui.moneyCol("مانده بدهی", r -> M.lng(r, "balance"), 150));

        TableView<Map<String, Object>> creditors = Ui.table();
        creditors.getColumns().addAll(
                Ui.centerCol("کد", r -> M.str(r, "code"), 100),
                Ui.col("نام تأمین‌کننده", r -> M.str(r, "name"), 220),
                Ui.col("تلفن", r -> strOr(r, "phone", "—"), 140),
                Ui.moneyCol("مانده بدهی ما", r -> M.lng(r, "balance"), 150));

        VBox debtorsBox = new VBox(8, Ui.h2("مشتریان بدهکار"), debtors);
        VBox creditorsBox = new VBox(8, Ui.h2("تأمین‌کنندگان بستانکار"), creditors);
        VBox.setVgrow(debtors, Priority.ALWAYS);
        VBox.setVgrow(creditors, Priority.ALWAYS);

        Button show = Ui.btnPrimary("نمایش گزارش");
        Button excel = Ui.btn("خروجی Excel");
        HBox bar = new HBox(8, show, excel);
        bar.setAlignment(Pos.CENTER_RIGHT);
        bar.getStyleClass().add("toolbar");

        show.setOnAction(e -> {
            try {
                // customerBalance/supplierBalance خودشان حساب 104 و 201 را از جدول accounts می‌خوانند
                List<Map<String, Object>> dRows = new ArrayList<>();
                for (Map<String, Object> r : Database.rows("SELECT * FROM customers ORDER BY full_name")) {
                    long bal = AccountingService.customerBalance(M.lng(r, "id"));
                    if (bal > 0) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("code", M.str(r, "code"));
                        row.put("name", M.str(r, "full_name"));
                        row.put("phone", M.str(r, "phone"));
                        row.put("balance", bal);
                        dRows.add(row);
                    }
                }
                debtors.setItems(FXCollections.observableArrayList(dRows));

                List<Map<String, Object>> cRows = new ArrayList<>();
                for (Map<String, Object> r : Database.rows("SELECT * FROM suppliers ORDER BY name")) {
                    long bal = AccountingService.supplierBalance(M.lng(r, "id"));
                    if (bal > 0) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("code", M.str(r, "code"));
                        row.put("name", M.str(r, "name"));
                        row.put("phone", M.str(r, "phone"));
                        row.put("balance", bal);
                        cRows.add(row);
                    }
                }
                creditors.setItems(FXCollections.observableArrayList(cRows));

                long dSum = 0, cSum = 0;
                for (Map<String, Object> r : dRows) dSum += M.lng(r, "balance");
                for (Map<String, Object> r : cRows) cSum += M.lng(r, "balance");
                debtorsBox.getChildren().setAll(
                        Ui.h2("مشتریان بدهکار — مجموع: " + Fmt.money(dSum) + " تومان"), debtors);
                creditorsBox.getChildren().setAll(
                        Ui.h2("تأمین‌کنندگان بستانکار — مجموع: " + Fmt.money(cSum) + " تومان"), creditors);
            } catch (Exception ex) {
                Dialogs.error("خطا در گزارش بدهکاران و بستانکاران", ex);
            }
        });

        excel.setOnAction(e -> {
            try {
                List<String[]> data = new ArrayList<>();
                for (Map<String, Object> r : debtors.getItems())
                    data.add(new String[]{"مشتری بدهکار", M.str(r, "code"), M.str(r, "name"),
                            strOr(r, "phone", "—"), Fmt.money(M.lng(r, "balance"))});
                for (Map<String, Object> r : creditors.getItems())
                    data.add(new String[]{"بدهی به تأمین‌کننده", M.str(r, "code"), M.str(r, "name"),
                            strOr(r, "phone", "—"), Fmt.money(M.lng(r, "balance"))});
                exportExcel(new String[]{"نوع", "کد", "نام", "تلفن", "مانده (تومان)"}, data, "بدهکاران و بستانکاران");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        Label note = Ui.hint("مانده از اسناد حسابداری حساب «حساب‌های دریافتنی (مشتریان)» و «حساب‌های پرداختنی (تأمین‌کنندگان)» محاسبه می‌شود.");
        VBox v = new VBox(10, bar, debtorsBox, creditorsBox, note);
        v.getStyleClass().add("page");
        return tab("بدهکاران و بستانکاران", v);
    }

    // ================= 6) گردش حساب مشتری =================

    private Tab customerLedgerTab() {
        ComboBox<M.Customer> customer = new ComboBox<>();
        customer.setPrefWidth(260);
        try {
            List<M.Customer> list = new ArrayList<>();
            for (Map<String, Object> r : Database.rows("SELECT * FROM customers ORDER BY full_name"))
                list.add(M.Customer.from(r));
            customer.setItems(FXCollections.observableArrayList(list));
        } catch (Exception ignored) {}
        customer.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override protected void updateItem(M.Customer item, boolean empty) {
                super.updateItem(item, empty);
                setText(item == null || empty ? null : item.display());
            }
        });
        customer.setCellFactory(lv -> new javafx.scene.control.ListCell<>() {
            @Override protected void updateItem(M.Customer item, boolean empty) {
                super.updateItem(item, empty);
                setText(item == null || empty ? null : item.display());
            }
        });

        JDateField from = new JDateField(monthStart());
        JDateField to = new JDateField(Jalali.today());
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().addAll(
                Ui.centerCol("شماره سند", r -> Fmt.fa(String.valueOf(M.lng(r, "number"))), 100),
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j")), 100),
                Ui.col("شرح", r -> strOr(r, "description", "—"), 260),
                Ui.moneyCol("بدهکار", r -> M.lng(r, "debit"), 130),
                Ui.moneyCol("بستانکار", r -> M.lng(r, "credit"), 130),
                Ui.moneyCol("مانده", r -> M.lng(r, "balance"), 140));
        VBox.setVgrow(table, Priority.ALWAYS);

        HBox totals = totalsBar(Ui.hint("برای مشاهده، مشتری و بازه تاریخ را انتخاب و گزارش را نمایش دهید"));

        Button show = Ui.btnPrimary("نمایش گزارش");
        show.setOnAction(e -> {
            try {
                M.Customer c = customer.getValue();
                if (c == null) throw new RuntimeException("ابتدا مشتری را انتخاب کنید.");
                String f = validDate(from, "از"), t = validDate(to, "تا");
                long accId = AccountingService.accountId(AccountingService.AR);
                long start = 0;
                if (f != null) {
                    start = Database.scalarLong(
"""

                            SELECT COALESCE(SUM(l.debit),0)-COALESCE(SUM(l.credit),0)
                            FROM journal_lines l JOIN journal j ON j.id=l.journal_id
                            WHERE l.account_id=? AND l.customer_id=? AND j.reversed=0 AND j.date_j<?
""",
                            accId, c.id, f);
                }
                List<Map<String, Object>> lines = Database.rows(
"""

                        SELECT j.number, j.date_j, j.description, l.debit, l.credit
                        FROM journal_lines l JOIN journal j ON j.id=l.journal_id
                        WHERE l.account_id=? AND l.customer_id=? AND j.reversed=0
                        AND (? IS NULL OR j.date_j>=?) AND (? IS NULL OR j.date_j<=?)
                        ORDER BY j.id
""", accId, c.id, f, f, t, t);
                long run = start;
                List<Map<String, Object>> rows = new ArrayList<>();
                rows.add(openingRow(start));
                for (Map<String, Object> l : lines) {
                    run += M.lng(l, "debit") - M.lng(l, "credit");
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("number", M.lng(l, "number"));
                    row.put("date_j", M.str(l, "date_j"));
                    row.put("description", M.str(l, "description"));
                    row.put("debit", M.lng(l, "debit"));
                    row.put("credit", M.lng(l, "credit"));
                    row.put("balance", run);
                    rows.add(row);
                }
                table.setItems(FXCollections.observableArrayList(rows));
                totals.getChildren().setAll(
                        total("مانده ابتدای دوره", Fmt.money(start) + " تومان"),
                        total("مانده پایان دوره", Fmt.money(run) + " تومان"),
                        total("وضعیت", run >= 0 ? "مشتری بدهکار است" : "مشتری بستانکار است"));
            } catch (Exception ex) {
                Dialogs.error("خطا در گردش حساب مشتری", ex);
            }
        });

        Button excel = Ui.btn("خروجی Excel");
        excel.setOnAction(e -> {
            try {
                M.Customer c = customer.getValue();
                String cname = c != null ? c.display() : "بدون مشتری";
                List<String[]> data = new ArrayList<>();
                data.add(new String[]{"مشتری:", cname, "", "", "", ""});
                for (Map<String, Object> r : table.getItems()) {
                    boolean opening = "ردیف افتتاحیه".equals(M.str(r, "description")) && M.lng(r, "number") == 0;
                    data.add(new String[]{
                            opening ? "" : Fmt.fa(String.valueOf(M.lng(r, "number"))),
                            M.str(r, "date_j") == null ? "" : M.str(r, "date_j"),
                            opening ? "مانده ابتدای دوره" : strOr(r, "description", "—"),
                            Fmt.money(M.lng(r, "debit")), Fmt.money(M.lng(r, "credit")),
                            Fmt.money(M.lng(r, "balance"))});
                }
                exportExcel(new String[]{"شماره سند", "تاریخ", "شرح", "بدهکار", "بستانکار", "مانده"},
                        data, "گردش حساب مشتری");
            } catch (Exception ex) {
                Dialogs.error("خطا در خروجی Excel", ex);
            }
        });

        HBox bar = new HBox(8, Ui.lbl("مشتری:"), customer, Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show, excel);
        bar.setAlignment(Pos.CENTER_RIGHT);
        bar.getStyleClass().add("toolbar");

        VBox v = new VBox(10, bar, totals, table);
        v.getStyleClass().add("page");
        return tab("گردش حساب مشتری", v);
    }

    private static Map<String, Object> openingRow(long start) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("number", 0L);
        row.put("date_j", "");
        row.put("description", "ردیف افتتاحیه");
        row.put("debit", start > 0 ? start : 0L);
        row.put("credit", start < 0 ? -start : 0L);
        row.put("balance", start);
        return row;
    }
}
