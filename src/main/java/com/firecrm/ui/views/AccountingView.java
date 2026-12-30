package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.AuthService;
import com.firecrm.service.ExportService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.JDateField;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** ماژول حسابداری: درآمد و هزینه، دفتر صندوق و بانک، دریافت و پرداخت، اسناد، تراز آزمایشی، سود و زیان و مانده‌ها */
public class AccountingView extends VBox {

    private final TabPane tabs = new TabPane();

    public AccountingView() {
        setSpacing(10);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
                tab("درآمد و هزینه", buildIncomeExpenseTab()),
                tab("دفتر صندوق و بانک", buildCashBookTab()),
                tab("دریافت و پرداخت", buildPaymentsTab()),
                tab("اسناد حسابداری", buildJournalTab()),
                tab("تراز آزمایشی", buildTrialBalanceTab()),
                tab("سود و زیان", buildProfitLossTab()),
                tab("مانده مشتریان و تأمین‌کنندگان", buildBalancesTab()));
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().addAll(Ui.h1("حسابداری"), tabs);
    }

    private Tab tab(String title, VBox content) {
        Tab t = new Tab(title);
        t.setContent(content);
        return t;
    }

    // ================= ابزارهای مشترک =================

    private static String user() {
        return AuthService.current != null ? AuthService.current.username : "system";
    }

    private static String accountText(M.Account a) {
        return a.code + " - " + a.name;
    }

    private static ComboBox<M.Account> accountCombo(List<M.Account> accounts, String prompt) {
        ComboBox<M.Account> cb = new ComboBox<>(FXCollections.observableArrayList(accounts));
        cb.setPromptText(prompt);
        cb.setMaxWidth(280);
        javafx.util.Callback<ListView<M.Account>, ListCell<M.Account>> f = lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : accountText(a));
            }
        };
        cb.setCellFactory(f);
        cb.setButtonCell(f.call(null));
        return cb;
    }

    private static String nullIfEmpty(JDateField d) {
        return d.isEmpty() ? null : d.getText();
    }

    private static String gregorianOf(JDateField d) {
        LocalDate g = d.getGregorian();
        if (g == null) {
            g = LocalDate.now();
            d.setText(Jalali.toJalaliStr(g));
        }
        return g.toString();
    }

    private static Stage dialog(String title, VBox content, int w, int h) {
        Stage s = new Stage();
        s.setTitle(title);
        s.setScene(new Scene(content, w, h));
        s.getScene().getStylesheets().add(AccountingView.class.getResource("/css/firecrm.css").toExternalForm());
        s.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        return s;
    }

    private static void excelExport(List<Map<String, Object>> rows, String[] headers, String[] keys,
                                    Set<String> moneyKeys, String sheetName) {
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی Excel");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Workbook", "*.xlsx"));
        fc.setInitialFileName(sheetName + "-" + LocalDate.now() + ".xlsx");
        File f = fc.showSaveDialog(null);
        if (f == null) return;
        try {
            ExportService.excel(rows, headers, keys, moneyKeys, f, sheetName);
            Dialogs.info("خروجی اکسل در مسیر زیر ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) {
            Dialogs.error(ex);
        }
    }

    private static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String refTypeFa(String refType) {
        if (refType == null) return "";
        switch (refType) {
            case "sale_invoice": return "فاکتور فروش";
            case "payment": return "دریافت فاکتور";
            case "payment_out": return "پرداخت خرید";
            case "purchase": return "فاکتور خرید";
            case "void_invoice": return "ابطال فاکتور";
            case "void_purchase": return "ابطال خرید";
            case "invoice_edit": return "اصلاح فاکتور";
            case "cheque": return "چک";
            case "cheque_status": return "وضعیت چک";
            case "manual_income": return "درآمد دستی";
            case "manual_expense": return "هزینه دستی";
            case "customer_receipt": return "دریافت از مشتری";
            case "supplier_payment": return "پرداخت به تأمین‌کننده";
            case "manual": return "سند دستی";
            default: return refType;
        }
    }

    // ================= تب ۱: درآمد و هزینه =================

    private VBox buildIncomeExpenseTab() {
        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList("هزینه", "درآمد"));
        type.getSelectionModel().selectFirst();
        TextField amount = Ui.moneyField("مبلغ به تومان");
        List<M.Account> cash = AccountingService.cashAccounts();
        ComboBox<M.Account> account = accountCombo(cash, "صندوق / بانک");
        if (!cash.isEmpty()) account.getSelectionModel().selectFirst();
        JDateField date = new JDateField(Jalali.today());
        TextField desc = Ui.field("شرح تراکنش");
        Button save = Ui.btnPrimary("ثبت");

        TableView<Map<String, Object>> table = Ui.table();

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "نوع", type);
        r = Ui.row(g, r, "مبلغ", amount);
        r = Ui.row(g, r, "حساب صندوق/بانک", account);
        r = Ui.row(g, r, "تاریخ", date);
        r = Ui.row(g, r, "شرح", desc);

        save.setOnAction(e -> {
            boolean expense = "هزینه".equals(type.getValue());
            try {
                long amt = Ui.moneyValue(amount);
                if (amt <= 0) { Dialogs.info("مبلغ باید بزرگ‌تر از صفر باشد."); return; }
                String d = desc.getText();
                if (d == null || d.isBlank()) { Dialogs.info("شرح تراکنش را وارد کنید."); return; }
                M.Account acc = account.getValue();
                if (acc == null) { Dialogs.info("حساب صندوق/بانک را انتخاب کنید."); return; }
                String dateJ = date.getText().isEmpty() ? Jalali.today() : date.getText();
                String dateG = gregorianOf(date);
                String refType = expense ? "manual_expense" : "manual_income";
                long opexId = AccountingService.accountId(AccountingService.OPEX);
                long otherIncomeId = AccountingService.accountId(AccountingService.OTHER_INCOME);
                Database.begin();
                try {
                    List<AccountingService.Line> lines = expense
                            ? List.of(new AccountingService.Line(opexId, amt, 0),
                                      new AccountingService.Line(acc.id, 0, amt))
                            : List.of(new AccountingService.Line(acc.id, amt, 0),
                                      new AccountingService.Line(otherIncomeId, 0, amt));
                    AccountingService.post(dateG, dateJ, d, refType, 0, lines, user());
                    AuthService.log(expense ? "ثبت هزینه" : "ثبت درآمد", d + " - " + Fmt.money(amt) + " تومان");
                    Database.commit();
                } catch (Exception ex) {
                    Database.rollback();
                    throw ex;
                }
            } catch (Exception ex) {
                Dialogs.error(ex);
                return;
            }
            Dialogs.info(expense ? "هزینه با موفقیت ثبت شد." : "درآمد با موفقیت ثبت شد.");
            amount.clear();
            desc.clear();
            reloadIncomeExpense(table);
        });

        reloadIncomeExpense(table);
        HBox btns = new HBox(10, save);
        btns.setAlignment(Pos.CENTER_RIGHT);

        VBox v = new VBox(12,
                Ui.h2("ثبت درآمد و هزینه دستی"), g, btns, Ui.sep(),
                Ui.h2("۱۰۰ سند اخیر درآمد و هزینه"), table);
        v.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        return v;
    }

    private void reloadIncomeExpense(TableView<Map<String, Object>> table) {
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT j.number, j.date_j, j.description, j.ref_type,
                       SUM(l.debit) - SUM(l.credit) AS amount
                FROM journal j JOIN journal_lines l ON l.journal_id = j.id
                WHERE j.ref_type IN ('manual_income','manual_expense')
                GROUP BY j.id ORDER BY j.id DESC LIMIT 100
""");
        table.getColumns().setAll(
                Ui.centerCol("شماره سند", r -> Fmt.fa(String.valueOf(M.lng(r, "number"))), 100),
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j") == null ? "" : M.str(r, "date_j")), 110),
                Ui.col("شرح", r -> M.str(r, "description") == null ? "" : M.str(r, "description"), 300),
                Ui.centerCol("نوع", r -> "manual_expense".equals(M.str(r, "ref_type")) ? "هزینه" : "درآمد", 100),
                Ui.moneyCol("مبلغ", r -> Math.abs(M.lng(r, "amount")), 150));
        table.setItems(FXCollections.observableArrayList(rows));
    }

    // ================= تب ۲: دفتر صندوق و بانک =================

    /** ردیف دفتر صندوق با مانده تجمعی */
    static class CashRow {
        final String number, dateJ, description;
        final long debit, credit, balance;
        CashRow(String number, String dateJ, String description, long debit, long credit, long balance) {
            this.number = number; this.dateJ = dateJ; this.description = description;
            this.debit = debit; this.credit = credit; this.balance = balance;
        }
    }

    private VBox buildCashBookTab() {
        List<M.Account> cash = AccountingService.cashAccounts();
        ComboBox<M.Account> account = accountCombo(cash, "صندوق / بانک");
        if (!cash.isEmpty()) account.getSelectionModel().selectFirst();
        JDateField from = new JDateField(null);
        JDateField to = new JDateField(null);
        Button show = Ui.btn("نمایش");
        Button export = Ui.btn("خروجی Excel");
        Label opening = Ui.hint("");
        Label closing = Ui.hint("");

        TableView<CashRow> table = Ui.table();
        table.getColumns().setAll(
                Ui.centerCol("شماره سند", r -> Fmt.fa(r.number), 100),
                Ui.centerCol("تاریخ", r -> Fmt.fa(r.dateJ == null ? "" : r.dateJ), 110),
                Ui.col("شرح", r -> r.description == null ? "" : r.description, 320),
                Ui.moneyCol("بدهکار", r -> r.debit, 130),
                Ui.moneyCol("بستانکار", r -> r.credit, 130),
                Ui.moneyCol("مانده", r -> r.balance, 150));

        show.setOnAction(e -> {
            try {
                M.Account acc = account.getValue();
                if (acc == null) { Dialogs.info("حساب صندوق/بانک را انتخاب کنید."); return; }
                String f = nullIfEmpty(from);
                String t = nullIfEmpty(to);
                long open = 0;
                if (f != null) {
                    open = Database.scalarLong(
"""

                            SELECT COALESCE(SUM(l.debit),0)-COALESCE(SUM(l.credit),0)
                            FROM journal_lines l JOIN journal j ON j.id=l.journal_id
                            WHERE l.account_id=? AND j.date_j < ?
""", acc.id, f);
                }
                List<CashRow> rows = new ArrayList<>();
                long run = open, td = 0, tc = 0;
                for (Map<String, Object> m : AccountingService.cashBook(acc.id, f, t)) {
                    long d = M.lng(m, "debit"), c = M.lng(m, "credit");
                    run += d - c;
                    td += d;
                    tc += c;
                    rows.add(new CashRow(String.valueOf(M.lng(m, "number")),
                            M.str(m, "date_j"), M.str(m, "description"), d, c, run));
                }
                table.setItems(FXCollections.observableArrayList(rows));
                opening.setText("مانده ابتدای دوره: " + Fmt.moneyT(open));
                closing.setText("مانده پایان دوره: " + Fmt.moneyT(run)
                        + "    |    جمع بدهکار: " + Fmt.moneyT(td)
                        + "    |    جمع بستانکار: " + Fmt.moneyT(tc));
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        export.setOnAction(e -> {
            List<CashRow> rows = table.getItems();
            if (rows.isEmpty()) { Dialogs.info("داده‌ای برای خروجی وجود ندارد؛ ابتدا گزارش را نمایش دهید."); return; }
            List<Map<String, Object>> out = new ArrayList<>();
            for (CashRow r : rows) {
                out.add(mapOf("number", r.number, "date", r.dateJ, "description", r.description,
                        "debit", r.debit, "credit", r.credit, "balance", r.balance));
            }
            excelExport(out, new String[]{"شماره سند", "تاریخ", "شرح", "بدهکار", "بستانکار", "مانده"},
                    new String[]{"number", "date", "description", "debit", "credit", "balance"},
                    new HashSet<>(Set.of("debit", "credit", "balance")), "دفتر صندوق و بانک");
        });

        HBox bar = Ui.toolbar(Ui.lbl("حساب:"), account, Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show, export);
        VBox v = new VBox(12, Ui.h2("دفتر صندوق و بانک"), bar, opening, table, closing);
        v.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        return v;
    }

    // ================= تب ۳: دریافت و پرداخت =================

    private VBox buildPaymentsTab() {
        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().setAll(
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j") == null ? "" : M.str(r, "date_j")), 110),
                Ui.centerCol("جهت", r -> "in".equals(M.str(r, "direction")) ? "دریافت" : "پرداخت", 90),
                Ui.col("طرف حساب", r -> {
                    String c = M.str(r, "full_name");
                    String s = M.str(r, "supplier_name");
                    return c != null && !c.isBlank() ? c : (s != null && !s.isBlank() ? s : "-");
                }, 220),
                Ui.moneyCol("مبلغ", r -> M.lng(r, "amount"), 140),
                Ui.centerCol("روش", r -> M.str(r, "method") == null ? "-" : M.str(r, "method"), 90),
                Ui.col("حساب", r -> M.str(r, "account_name") == null ? "-" : M.str(r, "account_name"), 170),
                Ui.col("شرح", r -> M.str(r, "note") == null ? "-" : M.str(r, "note"), 220));
        reloadPayments(table);

        Button inBtn = Ui.btnPrimary("دریافت عمده از مشتری");
        Button outBtn = Ui.btn("پرداخت به تأمین‌کننده");
        inBtn.setOnAction(e -> openPartyPayment(table, true));
        outBtn.setOnAction(e -> openPartyPayment(table, false));

        HBox bar = Ui.toolbar(inBtn, outBtn);
        VBox v = new VBox(12, Ui.h2("دریافت و پرداخت"), bar, table);
        v.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        return v;
    }

    private void reloadPayments(TableView<Map<String, Object>> table) {
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT p.*, c.full_name, s.name AS supplier_name, a.name AS account_name
                FROM payments p
                LEFT JOIN customers c ON c.id = p.party_id
                LEFT JOIN suppliers s ON s.id = p.party_id
                LEFT JOIN accounts a ON a.id = p.account_id
                ORDER BY p.id DESC LIMIT 300
""");
        table.setItems(FXCollections.observableArrayList(rows));
    }

    /** دیالوگ دریافت از مشتری یا پرداخت به تأمین‌کننده */
    private void openPartyPayment(TableView<Map<String, Object>> table, boolean incoming) {
        TextField amount = Ui.moneyField("مبلغ به تومان");
        ComboBox<String> method = new ComboBox<>(FXCollections.observableArrayList("نقد", "کارت", "حواله", "چک"));
        method.getSelectionModel().selectFirst();
        List<M.Account> cash = AccountingService.cashAccounts();
        ComboBox<M.Account> account = accountCombo(cash, "صندوق / بانک");
        if (!cash.isEmpty()) account.getSelectionModel().selectFirst();
        JDateField date = new JDateField(Jalali.today());
        TextField note = Ui.field("توضیحات");
        Button save = Ui.btnPrimary("ثبت");

        GridPane g = Ui.form();
        int r = 0;
        if (incoming) {
            ComboBox<M.Customer> party = new ComboBox<>();
            for (Map<String, Object> row : Database.rows("SELECT * FROM customers ORDER BY full_name"))
                party.getItems().add(M.Customer.from(row));
            party.setPromptText("انتخاب مشتری");
            party.setMaxWidth(280);
            javafx.util.Callback<ListView<M.Customer>, ListCell<M.Customer>> f =
                    lv -> new ListCell<>() {
                        @Override protected void updateItem(M.Customer c, boolean empty) {
                            super.updateItem(c, empty);
                            setText(empty || c == null ? null : c.display());
                        }
                    };
            party.setCellFactory(f);
            party.setButtonCell(f.call(null));
            r = Ui.row(g, r, "مشتری", party);
            r = Ui.row(g, r, "مبلغ", amount);
            r = Ui.row(g, r, "روش", method);
            r = Ui.row(g, r, "حساب", account);
            r = Ui.row(g, r, "تاریخ", date);
            r = Ui.row(g, r, "توضیحات", note);
            save.setOnAction(ev -> {
                try {
                    long amt = Ui.moneyValue(amount);
                    if (amt <= 0) { Dialogs.info("مبلغ باید بزرگ‌تر از صفر باشد."); return; }
                    M.Customer c = party.getValue();
                    if (c == null) { Dialogs.info("مشتری را انتخاب کنید."); return; }
                    M.Account acc = account.getValue();
                    if (acc == null) { Dialogs.info("حساب صندوق/بانک را انتخاب کنید."); return; }
                    String dateJ = date.getText().isEmpty() ? Jalali.today() : date.getText();
                    String dateG = gregorianOf(date);
                    String m = method.getValue();
                    Database.begin();
                    try {
                        long pid = Database.insert(
"""

                                      INSERT INTO payments(direction,ref_type,ref_id,party_id,amount,
                                      method,account_id,date_g,date_j,note,created_by)
                                      VALUES('in','customer_receipt',0,?,?,?,?,?,?,?,?)
""",
                                c.id, amt, m, acc.id, dateG, dateJ, note.getText(), user());
                        AccountingService.post(dateG, dateJ,
                                "دریافت " + m + " از مشتری " + c.fullName, "customer_receipt", pid,
                                List.of(new AccountingService.Line(acc.id, amt, 0),
                                        new AccountingService.Line(AccountingService.accountId(AccountingService.AR),
                                                0, amt, c.id, true, note.getText())),
                                user());
                        AuthService.log("دریافت از مشتری",
                                c.fullName + " - " + Fmt.money(amt) + " تومان به " + acc.name);
                        Database.commit();
                    } catch (Exception ex) {
                        Database.rollback();
                        throw ex;
                    }
                } catch (Exception ex) {
                    Dialogs.error(ex);
                    return;
                }
                Dialogs.info("دریافت با موفقیت ثبت شد.");
                ((Stage) save.getScene().getWindow()).close();
                reloadPayments(table);
            });
        } else {
            ComboBox<M.Supplier> party = new ComboBox<>();
            for (Map<String, Object> row : Database.rows("SELECT * FROM suppliers ORDER BY name"))
                party.getItems().add(M.Supplier.from(row));
            party.setPromptText("انتخاب تأمین‌کننده");
            party.setMaxWidth(280);
            javafx.util.Callback<ListView<M.Supplier>, ListCell<M.Supplier>> f =
                    lv -> new ListCell<>() {
                        @Override protected void updateItem(M.Supplier s, boolean empty) {
                            super.updateItem(s, empty);
                            setText(empty || s == null ? null : s.name);
                        }
                    };
            party.setCellFactory(f);
            party.setButtonCell(f.call(null));
            r = Ui.row(g, r, "تأمین‌کننده", party);
            r = Ui.row(g, r, "مبلغ", amount);
            r = Ui.row(g, r, "روش", method);
            r = Ui.row(g, r, "حساب", account);
            r = Ui.row(g, r, "تاریخ", date);
            r = Ui.row(g, r, "توضیحات", note);
            save.setOnAction(ev -> {
                try {
                    long amt = Ui.moneyValue(amount);
                    if (amt <= 0) { Dialogs.info("مبلغ باید بزرگ‌تر از صفر باشد."); return; }
                    M.Supplier s = party.getValue();
                    if (s == null) { Dialogs.info("تأمین‌کننده را انتخاب کنید."); return; }
                    M.Account acc = account.getValue();
                    if (acc == null) { Dialogs.info("حساب صندوق/بانک را انتخاب کنید."); return; }
                    String dateJ = date.getText().isEmpty() ? Jalali.today() : date.getText();
                    String dateG = gregorianOf(date);
                    String m = method.getValue();
                    Database.begin();
                    try {
                        long pid = Database.insert(
"""

                                      INSERT INTO payments(direction,ref_type,ref_id,party_id,amount,
                                      method,account_id,date_g,date_j,note,created_by)
                                      VALUES('out','supplier_payment',0,?,?,?,?,?,?,?,?)
""",
                                s.id, amt, m, acc.id, dateG, dateJ, note.getText(), user());
                        AccountingService.post(dateG, dateJ,
                                "پرداخت " + m + " به تأمین‌کننده " + s.name, "supplier_payment", pid,
                                List.of(new AccountingService.Line(AccountingService.accountId(AccountingService.AP),
                                                amt, 0, s.id, false, note.getText()),
                                        new AccountingService.Line(acc.id, 0, amt)),
                                user());
                        AuthService.log("پرداخت به تأمین‌کننده",
                                s.name + " - " + Fmt.money(amt) + " تومان از " + acc.name);
                        Database.commit();
                    } catch (Exception ex) {
                        Database.rollback();
                        throw ex;
                    }
                } catch (Exception ex) {
                    Dialogs.error(ex);
                    return;
                }
                Dialogs.info("پرداخت با موفقیت ثبت شد.");
                ((Stage) save.getScene().getWindow()).close();
                reloadPayments(table);
            });
        }

        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        Stage stage = dialog(incoming ? "دریافت عمده از مشتری" : "پرداخت به تأمین‌کننده", v, 540, 520);
        ((Button) btns.getChildren().get(1)).setOnAction(e -> stage.close());
        stage.show();
    }

    // ================= تب ۴: اسناد حسابداری =================

    private VBox buildJournalTab() {
        JDateField from = new JDateField(null);
        JDateField to = new JDateField(null);
        Button show = Ui.btn("نمایش");
        Button details = Ui.btn("مشاهده تفاصیل سند");
        Button manual = Ui.btnPrimary("ثبت سند دستی");

        TableView<Map<String, Object>> table = Ui.table();
        table.getColumns().setAll(
                Ui.centerCol("شماره", r -> Fmt.fa(String.valueOf(M.lng(r, "number"))), 90),
                Ui.centerCol("تاریخ", r -> Fmt.fa(M.str(r, "date_j") == null ? "" : M.str(r, "date_j")), 110),
                Ui.col("شرح", r -> M.str(r, "description") == null ? "" : M.str(r, "description"), 320),
                Ui.centerCol("نوع سند", r -> refTypeFa(M.str(r, "ref_type")), 140),
                Ui.moneyCol("بدهکار", r -> M.lng(r, "debit"), 130),
                Ui.moneyCol("بستانکار", r -> M.lng(r, "credit"), 130));

        show.setOnAction(e -> {
            try {
                List<Map<String, Object>> rows =
                        AccountingService.generalJournal(nullIfEmpty(from), nullIfEmpty(to));
                table.setItems(FXCollections.observableArrayList(rows));
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        table.setRowFactory(tv -> {
            TableRow<Map<String, Object>> row = new TableRow<>();
            row.setOnMouseClicked(ev -> {
                if (ev.getClickCount() == 2 && !row.isEmpty()) showJournalLines(M.lng(row.getItem(), "id"));
            });
            return row;
        });
        details.setOnAction(e -> {
            Map<String, Object> sel = table.getSelectionModel().getSelectedItem();
            if (sel == null) { Dialogs.info("ابتدا یک سند از جدول انتخاب کنید."); return; }
            showJournalLines(M.lng(sel, "id"));
        });
        manual.setOnAction(e -> {
            if (!AuthService.isAdmin()) {
                Dialogs.info("ثبت سند دستی فقط توسط مدیر سیستم مجاز است.");
                return;
            }
            openManualJournal(() -> {
                List<Map<String, Object>> rows =
                        AccountingService.generalJournal(nullIfEmpty(from), nullIfEmpty(to));
                table.setItems(FXCollections.observableArrayList(rows));
            });
        });

        HBox bar = Ui.toolbar(Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show, details, manual);
        VBox v = new VBox(12, Ui.h2("اسناد حسابداری (دفتر روزنامه)"), bar, table);
        v.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        return v;
    }

    /** نمایش تفاصیل خطوط سند */
    private void showJournalLines(long journalId) {
        TableView<Map<String, Object>> t = Ui.table();
        t.getColumns().setAll(
                Ui.centerCol("کد حساب", r -> M.str(r, "account_code") == null ? "" : M.str(r, "account_code"), 90),
                Ui.col("نام حساب", r -> M.str(r, "account_name") == null ? "" : M.str(r, "account_name"), 230),
                Ui.moneyCol("بدهکار", r -> M.lng(r, "debit"), 120),
                Ui.moneyCol("بستانکار", r -> M.lng(r, "credit"), 120),
                Ui.centerCol("مشتری / تأمین‌کننده", r -> {
                    String c = M.str(r, "customer_name");
                    String s = M.str(r, "supplier_name");
                    if (c != null && !c.isBlank()) return "مشتری: " + c;
                    if (s != null && !s.isBlank()) return "تأمین‌کننده: " + s;
                    return "-";
                }, 180),
                Ui.col("توضیح خط", r -> M.str(r, "memo") == null ? "-" : M.str(r, "memo"), 160));
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT l.*, a.code AS account_code, a.name AS account_name,
                       c.full_name AS customer_name, s.name AS supplier_name
                FROM journal_lines l
                JOIN accounts a ON a.id = l.account_id
                LEFT JOIN customers c ON c.id = l.customer_id
                LEFT JOIN suppliers s ON s.id = l.supplier_id
                WHERE l.journal_id = ? ORDER BY l.id
""", journalId);
        t.setItems(FXCollections.observableArrayList(rows));

        long d = 0, c = 0;
        for (Map<String, Object> m : rows) { d += M.lng(m, "debit"); c += M.lng(m, "credit"); }
        Label sum = Ui.hint("جمع بدهکار: " + Fmt.moneyT(d) + "    |    جمع بستانکار: " + Fmt.moneyT(c));

        VBox v = new VBox(12, t, sum);
        v.setPadding(new Insets(14));
        VBox.setVgrow(t, Priority.ALWAYS);
        Stage stage = dialog("تفاصیل سند شماره " + Fmt.fa(String.valueOf(journalId)), v, 780, 480);
        stage.show();
    }

    /** دیالوگ ثبت سند دستی با سه ردیف خط */
    private void openManualJournal(Runnable after) {
        TextField desc = Ui.field("شرح سند");
        JDateField date = new JDateField(Jalali.today());
        List<M.Account> all = AccountingService.accounts();
        ComboBox<M.Account> acc1 = accountCombo(all, "حساب");
        ComboBox<M.Account> acc2 = accountCombo(all, "حساب");
        ComboBox<M.Account> acc3 = accountCombo(all, "حساب");
        TextField d1 = Ui.moneyField("بدهکار");
        TextField c1 = Ui.moneyField("بستانکار");
        TextField d2 = Ui.moneyField("بدهکار");
        TextField c2 = Ui.moneyField("بستانکار");
        TextField d3 = Ui.moneyField("بدهکار");
        TextField c3 = Ui.moneyField("بستانکار");

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "شرح سند", desc);
        r = Ui.row(g, r, "تاریخ", date);
        g.add(Ui.lbl("حساب"), 0, r);
        g.add(new HBox(8, Ui.lbl("بدهکار"), Ui.lbl("بستانکار")), 1, r);
        r++;
        g.add(acc1, 0, r); g.add(new HBox(8, d1, c1), 1, r); r++;
        g.add(acc2, 0, r); g.add(new HBox(8, d2, c2), 1, r); r++;
        g.add(acc3, 0, r); g.add(new HBox(8, d3, c3), 1, r); r++;

        Button save = Ui.btnPrimary("ثبت سند");
        save.setOnAction(e -> {
            try {
                String d = desc.getText();
                if (d == null || d.isBlank()) { Dialogs.info("شرح سند را وارد کنید."); return; }
                List<AccountingService.Line> lines = new ArrayList<>();
                long sumD = 0, sumC = 0;
                ComboBox<M.Account>[] combos = new ComboBox[]{acc1, acc2, acc3};
                TextField[] debits = {d1, d2, d3};
                TextField[] credits = {c1, c2, c3};
                for (int i = 0; i < 3; i++) {
                    long dv = Ui.moneyValue(debits[i]);
                    long cv = Ui.moneyValue(credits[i]);
                    if (dv > 0 && cv > 0) {
                        Dialogs.info("در هر ردیف فقط یکی از مقادیر بدهکار یا بستانکار باید وارد شود.");
                        return;
                    }
                    if (dv > 0 || cv > 0) {
                        M.Account a = combos[i].getValue();
                        if (a == null) { Dialogs.info("برای ردیف " + (i + 1) + " حساب را انتخاب کنید."); return; }
                        lines.add(new AccountingService.Line(a.id, dv, cv));
                    }
                    sumD += dv;
                    sumC += cv;
                }
                if (lines.isEmpty()) { Dialogs.info("حداقل یک ردیف سند باید مبلغ داشته باشد."); return; }
                if (sumD != sumC) {
                    Dialogs.info("سند نامتوازن است: جمع بدهکار " + Fmt.money(sumD)
                            + " و جمع بستانکار " + Fmt.money(sumC) + " باید برابر باشند.");
                    return;
                }
                String dateJ = date.getText().isEmpty() ? Jalali.today() : date.getText();
                String dateG = gregorianOf(date);
                Database.begin();
                try {
                    AccountingService.post(dateG, dateJ, d, "manual", 0, lines, user());
                    AuthService.log("ثبت سند دستی", d + " - مبلغ " + Fmt.money(sumD) + " تومان");
                    Database.commit();
                } catch (Exception ex) {
                    Database.rollback();
                    throw ex;
                }
                Dialogs.info("سند دستی با موفقیت ثبت شد.");
                ((Stage) save.getScene().getWindow()).close();
                after.run();
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        Stage stage = dialog("ثبت سند دستی", v, 620, 480);
        ((Button) btns.getChildren().get(1)).setOnAction(e -> stage.close());
        stage.show();
    }

    // ================= تب ۵: تراز آزمایشی =================

    private VBox buildTrialBalanceTab() {
        JDateField from = new JDateField(null);
        JDateField to = new JDateField(null);
        Button show = Ui.btn("نمایش");
        Button export = Ui.btn("خروجی Excel");
        Label sumD = Ui.hint("");
        Label sumC = Ui.hint("");
        Label diff = Ui.hint("");

        TableView<AccountingService.AccountRow> table = Ui.table();
        table.getColumns().setAll(
                Ui.centerCol("کد", r -> r.code == null ? "" : r.code, 90),
                Ui.col("حساب", r -> r.name == null ? "" : r.name, 300),
                Ui.moneyCol("بدهکار", r -> r.debit, 140),
                Ui.moneyCol("بستانکار", r -> r.credit, 140),
                Ui.moneyCol("مانده", r -> r.balance, 140));

        show.setOnAction(e -> {
            try {
                List<AccountingService.AccountRow> rows =
                        AccountingService.trialBalance(nullIfEmpty(from), nullIfEmpty(to));
                table.setItems(FXCollections.observableArrayList(rows));
                long td = 0, tc = 0;
                for (AccountingService.AccountRow a : rows) { td += a.debit; tc += a.credit; }
                long df = td - tc;
                sumD.setText("جمع بدهکار: " + Fmt.moneyT(td));
                sumC.setText("جمع بستانکار: " + Fmt.moneyT(tc));
                diff.setText("اختلاف: " + Fmt.moneyT(df));
                diff.getStyleClass().removeAll("c-red", "c-green");
                diff.getStyleClass().add(df == 0 ? "c-green" : "c-red");
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        export.setOnAction(e -> {
            List<AccountingService.AccountRow> rows = table.getItems();
            if (rows.isEmpty()) { Dialogs.info("داده‌ای برای خروجی وجود ندارد؛ ابتدا گزارش را نمایش دهید."); return; }
            List<Map<String, Object>> out = new ArrayList<>();
            for (AccountingService.AccountRow a : rows) {
                out.add(mapOf("code", a.code, "name", a.name, "debit", a.debit, "credit", a.credit));
            }
            excelExport(out, new String[]{"کد", "حساب", "بدهکار", "بستانکار"},
                    new String[]{"code", "name", "debit", "credit"},
                    new HashSet<>(Set.of("debit", "credit")), "تراز آزمایشی");
        });

        HBox bar = Ui.toolbar(Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show, export);
        HBox footer = new HBox(30, sumD, sumC, diff);
        footer.setAlignment(Pos.CENTER_RIGHT);
        VBox v = new VBox(12, Ui.h2("تراز آزمایشی"), bar, table, footer);
        v.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        return v;
    }

    // ================= تب ۶: سود و زیان =================

    private VBox buildProfitLossTab() {
        JDateField from = new JDateField(null);
        JDateField to = new JDateField(null);
        Button show = Ui.btn("نمایش");
        Button export = Ui.btn("خروجی Excel");
        VBox report = new VBox(8);
        report.getStyleClass().add("page");

        String[] keys = {"درآمد فروش", "سایر درآمد", "بهای تمام‌شده کالای فروش‌رفته",
                "تخفیفات فروش", "سود ناخالص", "هزینه‌های عملیاتی", "سود خالص"};

        show.setOnAction(e -> {
            try {
                Map<String, Long> pl = AccountingService.profitLoss(nullIfEmpty(from), nullIfEmpty(to));
                report.getChildren().clear();
                for (String k : keys) {
                    long val = pl.getOrDefault(k, 0L);
                    Label title = Ui.lbl(k);
                    Label value = new Label(Fmt.moneyT(val));
                    value.getStyleClass().add("money");
                    if ("سود خالص".equals(k) || "سود ناخالص".equals(k)) {
                        value.getStyleClass().add(val >= 0 ? "c-green" : "c-red");
                    }
                    HBox line = new HBox(20, title, value);
                    line.setAlignment(Pos.CENTER_RIGHT);
                    report.getChildren().add(line);
                }
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        export.setOnAction(e -> {
            try {
                Map<String, Long> pl = AccountingService.profitLoss(nullIfEmpty(from), nullIfEmpty(to));
                if (pl.isEmpty()) { Dialogs.info("داده‌ای برای خروجی وجود ندارد."); return; }
                String[][] data = new String[keys.length][2];
                for (int i = 0; i < keys.length; i++) {
                    data[i][0] = keys[i];
                    data[i][1] = Fmt.money(pl.getOrDefault(keys[i], 0L));
                }
                FileChooser fc = new FileChooser();
                fc.setTitle("ذخیره خروجی Excel");
                fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Workbook", "*.xlsx"));
                fc.setInitialFileName("سود-و-زیان-" + LocalDate.now() + ".xlsx");
                File f = fc.showSaveDialog(null);
                if (f == null) return;
                ExportService.excel(data, new String[]{"شرح", "مبلغ (تومان)"}, f, "سود و زیان");
                Dialogs.info("خروجی اکسل در مسیر زیر ذخیره شد:\n" + f.getAbsolutePath());
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        HBox bar = Ui.toolbar(Ui.lbl("از:"), from, Ui.lbl("تا:"), to, show, export);
        VBox v = new VBox(12, Ui.h2("صورت سود و زیان"), bar, report);
        v.setPadding(new Insets(12));
        VBox.setVgrow(report, Priority.NEVER);
        return v;
    }

    // ================= تب ۷: مانده مشتریان و تأمین‌کنندگان =================

    /** مانده یک طرف حساب */
    static class PartyBalance {
        final String code, name;
        final long balance;
        PartyBalance(String code, String name, long balance) {
            this.code = code; this.name = name; this.balance = balance;
        }
    }

    private VBox buildBalancesTab() {
        CheckBox debtOnly = new CheckBox("فقط بدهکاران");
        Button exportC = Ui.btn("خروجی Excel مشتریان");
        Button exportS = Ui.btn("خروجی Excel تأمین‌کنندگان");

        TableView<PartyBalance> customersTable = Ui.table();
        customersTable.getColumns().setAll(
                Ui.centerCol("کد", r -> r.code == null ? "-" : r.code, 90),
                Ui.col("مشتری", r -> r.name == null ? "" : r.name, 260),
                Ui.moneyCol("مانده بدهی", r -> r.balance, 160));

        TableView<PartyBalance> suppliersTable = Ui.table();
        suppliersTable.getColumns().setAll(
                Ui.centerCol("کد", r -> r.code == null ? "-" : r.code, 90),
                Ui.col("تأمین‌کننده", r -> r.name == null ? "" : r.name, 260),
                Ui.moneyCol("مانده بدهی ما", r -> r.balance, 160));

        List<PartyBalance> allCustomers = new ArrayList<>();
        for (Map<String, Object> row : Database.rows("SELECT * FROM customers ORDER BY full_name")) {
            M.Customer c = M.Customer.from(row);
            allCustomers.add(new PartyBalance(c.code, c.fullName, AccountingService.customerBalance(c.id)));
        }
        List<PartyBalance> allSuppliers = new ArrayList<>();
        for (Map<String, Object> row : Database.rows("SELECT * FROM suppliers ORDER BY name")) {
            M.Supplier s = M.Supplier.from(row);
            allSuppliers.add(new PartyBalance(s.code, s.name, AccountingService.supplierBalance(s.id)));
        }

        Runnable fill = () -> {
            List<PartyBalance> cs = new ArrayList<>();
            for (PartyBalance p : allCustomers) if (!debtOnly.isSelected() || p.balance > 0) cs.add(p);
            customersTable.setItems(FXCollections.observableArrayList(cs));
            List<PartyBalance> ss = new ArrayList<>();
            for (PartyBalance p : allSuppliers) if (!debtOnly.isSelected() || p.balance > 0) ss.add(p);
            suppliersTable.setItems(FXCollections.observableArrayList(ss));
        };
        debtOnly.setOnAction(e -> fill.run());
        fill.run();

        exportC.setOnAction(e -> {
            List<PartyBalance> rows = customersTable.getItems();
            if (rows.isEmpty()) { Dialogs.info("داده‌ای برای خروجی وجود ندارد."); return; }
            List<Map<String, Object>> out = new ArrayList<>();
            for (PartyBalance p : rows) out.add(mapOf("code", p.code, "name", p.name, "balance", p.balance));
            excelExport(out, new String[]{"کد", "مشتری", "مانده بدهی"},
                    new String[]{"code", "name", "balance"},
                    new HashSet<>(Set.of("balance")), "مانده مشتریان");
        });
        exportS.setOnAction(e -> {
            List<PartyBalance> rows = suppliersTable.getItems();
            if (rows.isEmpty()) { Dialogs.info("داده‌ای برای خروجی وجود ندارد."); return; }
            List<Map<String, Object>> out = new ArrayList<>();
            for (PartyBalance p : rows) out.add(mapOf("code", p.code, "name", p.name, "balance", p.balance));
            excelExport(out, new String[]{"کد", "تأمین‌کننده", "مانده بدهی ما"},
                    new String[]{"code", "name", "balance"},
                    new HashSet<>(Set.of("balance")), "مانده تأمین‌کنندگان");
        });

        HBox bar = Ui.toolbar(debtOnly, exportC, exportS);
        VBox left = new VBox(8, Ui.h2("مانده مشتریان"), customersTable);
        VBox.setVgrow(customersTable, Priority.ALWAYS);
        VBox right = new VBox(8, Ui.h2("مانده تأمین‌کنندگان"), suppliersTable);
        VBox.setVgrow(suppliersTable, Priority.ALWAYS);
        HBox two = new HBox(16, left, right);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        VBox v = new VBox(12, Ui.h2("مانده مشتریان و تأمین‌کنندگان"), bar, two);
        v.setPadding(new Insets(12));
        VBox.setVgrow(two, Priority.ALWAYS);
        return v;
    }
}
