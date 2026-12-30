package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.ChequeService;
import com.firecrm.service.ExportService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.JDateField;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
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

/** مدیریت چک‌های دریافتی و پرداختی: ثبت، تغییر وضعیت، گزارش و خروجی اکسل */
public class ChequesView extends VBox {

    private final ComboBox<String> directionFilter =
            new ComboBox<>(FXCollections.observableArrayList("همه", "دریافتی", "پرداختی"));
    private final ComboBox<String> statusFilter =
            new ComboBox<>(FXCollections.observableArrayList("همه", ChequeService.IN_CIRCULATION,
                    ChequeService.CLEARED, ChequeService.BOUNCED, ChequeService.PAID));
    private final TextField search = Ui.field("جست‌وجوی شماره چک، بانک یا نام طرف حساب");
    private final TableView<M.Cheque> table = Ui.table();
    private final Label summary = Ui.hint("");

    public ChequesView() {
        setSpacing(10);
        directionFilter.getSelectionModel().selectFirst();
        statusFilter.getSelectionModel().selectFirst();
        search.setPrefWidth(260);

        buildColumns();
        // هایلایت قرمز چک‌های در جریان که از سررسید گذشته‌اند
        table.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(M.Cheque c, boolean empty) {
                super.updateItem(c, empty);
                if (empty || c == null) {
                    setStyle("");
                } else if (ChequeService.IN_CIRCULATION.equals(c.status)
                        && c.dueDateG != null && c.dueDateG.compareTo(LocalDate.now().toString()) < 0) {
                    setStyle("-fx-text-fill: #A32B2B;");
                } else {
                    setStyle("");
                }
            }
        });

        directionFilter.setOnAction(e -> refresh());
        statusFilter.setOnAction(e -> refresh());
        search.textProperty().addListener((o, ov, nv) -> refresh());

        Button register = Ui.btnPrimary("ثبت چک");
        Button changeStatus = Ui.btn("تغییر وضعیت");
        Button export = Ui.btn("خروجی Excel");
        Button refreshBtn = Ui.btnGhost("به‌روزرسانی");
        register.setOnAction(e -> openRegisterDialog());
        changeStatus.setOnAction(e -> openStatusDialog());
        export.setOnAction(e -> exportExcel());
        refreshBtn.setOnAction(e -> refresh());

        HBox toolbar = Ui.toolbar(
                Ui.lbl("نوع:"), directionFilter,
                Ui.lbl("وضعیت:"), statusFilter,
                search, register, changeStatus, export, refreshBtn);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Ui.h1("مدیریت چک‌ها"), toolbar, summary, table);
        refresh();
    }

    private void buildColumns() {
        table.getColumns().setAll(
                Ui.centerCol("نوع", c -> "received".equals(c.direction) ? "چک دریافتی" : "چک پرداختی", 110),
                Ui.centerCol("شماره", c -> c.number == null ? "" : Fmt.fa(c.number), 110),
                Ui.col("بانک", c -> c.bank == null ? "-" : c.bank, 130),
                Ui.moneyCol("مبلغ", c -> c.amount, 140),
                Ui.centerCol("سررسید", c -> Fmt.fa(c.dueDateJ == null ? "" : c.dueDateJ), 110),
                Ui.centerCol("وضعیت", c -> c.status == null ? "" : c.status, 100),
                Ui.col("طرف حساب", c -> c.partyName == null ? "-" : c.partyName, 190),
                Ui.col("توضیح", c -> c.note == null ? "-" : c.note, 200));
    }

    // ================= بارگذاری و خلاصه =================

    private void refresh() {
        try {
            String dir = mapDirection(directionFilter.getValue());
            String st = mapStatus(statusFilter.getValue());
            List<M.Cheque> items = ChequeService.search(dir, st, search.getText());
            table.setItems(FXCollections.observableArrayList(items));
            refreshSummary();
        } catch (Exception ex) {
            Dialogs.error(ex);
        }
    }

    private String mapDirection(String s) {
        if (s == null || "همه".equals(s)) return null;
        return "دریافتی".equals(s) ? "received" : "issued";
    }

    private String mapStatus(String s) {
        if (s == null || "همه".equals(s)) return null;
        return s;
    }

    private void refreshSummary() {
        long inCount = 0, inAmount = 0, outCount = 0, outAmount = 0;
        for (M.Cheque c : ChequeService.search(null, ChequeService.IN_CIRCULATION, null)) {
            if ("received".equals(c.direction)) {
                inCount++;
                inAmount += c.amount;
            } else {
                outCount++;
                outAmount += c.amount;
            }
        }
        summary.setText("چک‌های در جریان — دریافتی: " + Fmt.fa(String.valueOf(inCount))
                + " سند / " + Fmt.moneyT(inAmount)
                + "    |    پرداختی: " + Fmt.fa(String.valueOf(outCount))
                + " سند / " + Fmt.moneyT(outAmount));
    }

    private M.Cheque selected() {
        M.Cheque c = table.getSelectionModel().getSelectedItem();
        if (c == null) Dialogs.info("ابتدا یک چک از جدول انتخاب کنید.");
        return c;
    }

    // ================= دیالوگ‌ها =================

    private Stage dialog(String title, VBox content, int w, int h) {
        Stage s = new Stage();
        s.setTitle(title);
        s.setScene(new Scene(content, w, h));
        s.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        s.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        return s;
    }

    /** ثبت چک جدید (دریافتی از مشتری / پرداختی به تأمین‌کننده) */
    private void openRegisterDialog() {
        ComboBox<String> direction = new ComboBox<>(FXCollections.observableArrayList("دریافتی", "پرداختی"));
        direction.getSelectionModel().selectFirst();
        TextField number = Ui.field("شماره چک");
        TextField bank = Ui.field("نام بانک");
        TextField amount = Ui.moneyField("مبلغ به تومان");
        JDateField due = new JDateField(null);

        ComboBox<M.Customer> customer = new ComboBox<>();
        for (Map<String, Object> row : Database.rows("SELECT * FROM customers ORDER BY full_name"))
            customer.getItems().add(M.Customer.from(row));
        customer.setPromptText("انتخاب مشتری");
        customer.setMaxWidth(280);
        javafx.util.Callback<ListView<M.Customer>, ListCell<M.Customer>> cf =
                lv -> new ListCell<>() {
                    @Override protected void updateItem(M.Customer c, boolean empty) {
                        super.updateItem(c, empty);
                        setText(empty || c == null ? null : c.display());
                    }
                };
        customer.setCellFactory(cf);
        customer.setButtonCell(cf.call(null));

        ComboBox<M.Supplier> supplier = new ComboBox<>();
        for (Map<String, Object> row : Database.rows("SELECT * FROM suppliers ORDER BY name"))
            supplier.getItems().add(M.Supplier.from(row));
        supplier.setPromptText("انتخاب تأمین‌کننده");
        supplier.setMaxWidth(280);
        javafx.util.Callback<ListView<M.Supplier>, ListCell<M.Supplier>> sf =
                lv -> new ListCell<>() {
                    @Override protected void updateItem(M.Supplier s, boolean empty) {
                        super.updateItem(s, empty);
                        setText(empty || s == null ? null : s.name);
                    }
                };
        supplier.setCellFactory(sf);
        supplier.setButtonCell(sf.call(null));

        HBox partyBox = new HBox(customer);
        partyBox.setAlignment(Pos.CENTER_RIGHT);
        direction.setOnAction(e -> {
            boolean received = "دریافتی".equals(direction.getValue());
            partyBox.getChildren().setAll(received ? customer : supplier);
        });

        TextField note = Ui.field("توضیحات");
        Button save = Ui.btnPrimary("ثبت چک");

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "نوع چک", direction);
        r = Ui.row(g, r, "شماره چک", number);
        r = Ui.row(g, r, "بانک", bank);
        r = Ui.row(g, r, "مبلغ", amount);
        r = Ui.row(g, r, "سررسید", due);
        r = Ui.row(g, r, "طرف حساب", partyBox);
        r = Ui.row(g, r, "توضیح", note);

        save.setOnAction(e -> {
            try {
                boolean received = "دریافتی".equals(direction.getValue());
                String num = number.getText();
                if (num == null || num.isBlank()) { Dialogs.info("شماره چک را وارد کنید."); return; }
                String bk = bank.getText();
                if (bk == null || bk.isBlank()) { Dialogs.info("نام بانک را وارد کنید."); return; }
                long amt = Ui.moneyValue(amount);
                if (amt <= 0) { Dialogs.info("مبلغ چک باید بزرگ‌تر از صفر باشد."); return; }
                if (due.isEmpty() || due.getGregorian() == null) {
                    Dialogs.info("تاریخ سررسید معتبر وارد کنید (مثال: 1403/05/12).");
                    return;
                }
                long partyId;
                String partyName;
                if (received) {
                    M.Customer c = customer.getValue();
                    if (c == null) { Dialogs.info("برای چک دریافتی، مشتری را انتخاب کنید."); return; }
                    partyId = c.id;
                    partyName = c.fullName;
                } else {
                    M.Supplier s = supplier.getValue();
                    if (s == null) { Dialogs.info("برای چک پرداختی، تأمین‌کننده را انتخاب کنید."); return; }
                    partyId = s.id;
                    partyName = s.name;
                }
                ChequeService.register(received ? "received" : "issued",
                        num.trim(), bk.trim(), amt, due.getText(), partyId, partyName, note.getText());
            } catch (Exception ex) {
                Dialogs.error(ex);
                return;
            }
            Dialogs.info("چک با موفقیت ثبت شد.");
            ((Stage) save.getScene().getWindow()).close();
            refresh();
        });

        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        Stage stage = dialog("ثبت چک جدید", v, 540, 560);
        ((Button) btns.getChildren().get(1)).setOnAction(e -> stage.close());
        stage.show();
    }

    /** تغییر وضعیت چک انتخاب‌شده با اثر حسابداری وصول/برگشت/پرداخت */
    private void openStatusDialog() {
        M.Cheque c = selected();
        if (c == null) return;
        if (!ChequeService.IN_CIRCULATION.equals(c.status)) {
            Dialogs.info("فقط چک‌های «در جریان» قابل تغییر وضعیت هستند. وضعیت فعلی این چک: «" + c.status + "».");
            return;
        }
        boolean received = "received".equals(c.direction);
        List<String> options = received
                ? List.of(ChequeService.CLEARED, ChequeService.BOUNCED)
                : List.of(ChequeService.PAID, ChequeService.BOUNCED);
        ComboBox<String> newStatus = new ComboBox<>(FXCollections.observableArrayList(options));
        newStatus.getSelectionModel().selectFirst();

        List<M.Account> cash = AccountingService.cashAccounts();
        ComboBox<M.Account> account = new ComboBox<>(FXCollections.observableArrayList(cash));
        account.setPromptText("انتخاب حساب");
        account.setMaxWidth(280);
        javafx.util.Callback<ListView<M.Account>, ListCell<M.Account>> af =
                lv -> new ListCell<>() {
                    @Override protected void updateItem(M.Account a, boolean empty) {
                        super.updateItem(a, empty);
                        setText(empty || a == null ? null : a.code + " - " + a.name);
                    }
                };
        account.setCellFactory(af);
        account.setButtonCell(af.call(null));

        Label accountLbl = Ui.lbl("حساب وصول/پرداخت:");
        HBox accountRow = new HBox(8, accountLbl, account);
        accountRow.setAlignment(Pos.CENTER_RIGHT);
        Runnable updateAccountRow = () -> {
            String st = newStatus.getValue();
            boolean needs = ChequeService.CLEARED.equals(st) || ChequeService.PAID.equals(st);
            accountRow.setVisible(needs);
            accountRow.setManaged(needs);
        };
        newStatus.setOnAction(e -> updateAccountRow.run());
        updateAccountRow.run();

        Label current = Ui.lbl("وضعیت فعلی: «" + c.status + "»  |  مبلغ: " + Fmt.moneyT(c.amount));
        Button save = Ui.btnPrimary("ثبت وضعیت");

        VBox v = new VBox(14, current, newStatus, accountRow, save);
        v.setPadding(new Insets(16));
        v.setSpacing(12);
        save.setOnAction(e -> {
            try {
                String st = newStatus.getValue();
                boolean needsAccount = ChequeService.CLEARED.equals(st) || ChequeService.PAID.equals(st);
                Long accId = null;
                if (needsAccount) {
                    M.Account a = account.getValue();
                    if (a == null) {
                        Dialogs.info("برای وضعیت «" + st + "» باید حساب صندوق/بانک انتخاب شود.");
                        return;
                    }
                    accId = a.id;
                }
                ChequeService.setStatus(c.id, st, accId);
            } catch (Exception ex) {
                Dialogs.error(ex);
                return;
            }
            Dialogs.info("وضعیت چک با موفقیت به «" + newStatus.getValue() + "» تغییر یافت.");
            ((Stage) save.getScene().getWindow()).close();
            refresh();
        });

        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        v.getChildren().add(btns);
        Stage stage = dialog("تغییر وضعیت چک " + (c.number == null ? "" : Fmt.fa(c.number)), v, 480, 360);
        ((Button) btns.getChildren().get(1)).setOnAction(e -> stage.close());
        stage.show();
    }

    // ================= خروجی اکسل =================

    private void exportExcel() {
        List<M.Cheque> items = table.getItems();
        if (items.isEmpty()) {
            Dialogs.info("داده‌ای برای خروجی وجود ندارد.");
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی Excel");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Workbook", "*.xlsx"));
        fc.setInitialFileName("چک‌ها-" + LocalDate.now() + ".xlsx");
        File f = fc.showSaveDialog(null);
        if (f == null) return;
        try {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (M.Cheque c : items) {
                Map<String, Object> m = new HashMap<>();
                m.put("direction", "received".equals(c.direction) ? "چک دریافتی" : "چک پرداختی");
                m.put("number", c.number);
                m.put("bank", c.bank);
                m.put("amount", c.amount);
                m.put("due", c.dueDateJ);
                m.put("status", c.status);
                m.put("party", c.partyName);
                m.put("note", c.note);
                rows.add(m);
            }
            Set<String> moneyKeys = new HashSet<>(Set.of("amount"));
            ExportService.excel(rows,
                    new String[]{"نوع", "شماره", "بانک", "مبلغ", "سررسید", "وضعیت", "طرف حساب", "توضیح"},
                    new String[]{"direction", "number", "bank", "amount", "due", "status", "party", "note"},
                    moneyKeys, f, "چک‌ها");
            Dialogs.info("خروجی اکسل در مسیر زیر ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) {
            Dialogs.error(ex);
        }
    }
}
