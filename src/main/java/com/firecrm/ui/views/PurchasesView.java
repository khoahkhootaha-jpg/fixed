package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.AuthService;
import com.firecrm.service.ExportService;
import com.firecrm.service.InvoiceService;
import com.firecrm.service.PurchaseService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.JDateField;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** مدیریت فاکتور خرید: ثبت خرید از تأمین‌کننده، پرداخت، جزئیات، ابطال و خروجی اکسل */
public class PurchasesView extends VBox {

    private final TableView<M.Purchase> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجوی شماره فاکتور یا نام تأمین‌کننده");
    private final ComboBox<String> statusFilter =
            new ComboBox<>(FXCollections.observableArrayList("همه", "فعال", "ابطال‌شده"));
    private final JDateField from = new JDateField(null);
    private final JDateField to = new JDateField(null);
    private final Label summary = Ui.hint("");

    public PurchasesView() {
        getChildren().addAll(Ui.h1("فاکتور خرید"), buildToolbar(), summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        statusFilter.getSelectionModel().selectFirst();
        search.textProperty().addListener((o, a, b) -> reload());
        statusFilter.setOnAction(e -> reload());
        reload();
    }

    public void refresh() { reload(); }

    private Node buildToolbar() {
        Button newBtn = Ui.btnPrimary("فاکتور خرید جدید");
        newBtn.setOnAction(e -> openNewPurchase());
        Button payBtn = Ui.btn("ثبت پرداخت");
        payBtn.setOnAction(e -> openPayment());
        Button detailsBtn = Ui.btn("جزئیات");
        detailsBtn.setOnAction(e -> showDetails());
        Button voidBtn = Ui.btnDanger("ابطال");
        voidBtn.setOnAction(e -> voidPurchase());
        Button excelBtn = Ui.btn("خروجی Excel");
        excelBtn.setOnAction(e -> doExcel());
        Button refresh = Ui.btnGhost("به‌روزرسانی");
        refresh.setOnAction(e -> reload());

        HBox filters = Ui.toolbar(search, statusFilter, new Label("از:"), from, new Label("تا:"), refresh);
        HBox actions = Ui.toolbar(newBtn, payBtn, detailsBtn, voidBtn, excelBtn);
        search.setPrefWidth(230);
        statusFilter.setPrefWidth(120);
        VBox v = new VBox(8, filters, actions);
        v.getStyleClass().add("toolbar");
        return v;
    }

    private void buildColumns() {
        table.getColumns().add(Ui.centerCol("شماره", p -> p.number, 110));
        table.getColumns().add(Ui.col("تأمین‌کننده", p -> p.supplierName == null ? "-" : p.supplierName, 180));
        table.getColumns().add(Ui.centerCol("تاریخ", p -> Fmt.fa(p.dateJ), 100));
        table.getColumns().add(Ui.moneyCol("جمع کل", p -> p.total, 120));
        table.getColumns().add(Ui.moneyCol("پرداخت‌شده", p -> p.paid, 120));
        table.getColumns().add(Ui.moneyCol("مانده", p -> p.balance, 120));
        table.getColumns().add(Ui.centerCol("وضعیت", p -> "void".equals(p.status) ? "ابطال‌شده" : "فعال", 90));
        table.getColumns().add(Ui.centerCol("ثبت‌کننده", p -> p.createdBy == null ? "" : p.createdBy, 90));
    }

    public void reload() {
        String status = switch (statusFilter.getValue() == null ? "همه" : statusFilter.getValue()) {
            case "فعال" -> "active"; case "ابطال‌شده" -> "void"; default -> null; };
        List<M.Purchase> list = new ArrayList<>();
        for (Map<String, Object> r : PurchaseService.search(search.getText(), status,
                from.isEmpty() ? null : from.getText(), to.isEmpty() ? null : to.getText(), 500)) {
            list.add(M.Purchase.from(r));
        }
        table.setItems(FXCollections.observableArrayList(list));
        long activeTotal = list.stream().filter(p -> "active".equals(p.status)).mapToLong(p -> p.total).sum();
        long activeBalance = list.stream().filter(p -> "active".equals(p.status)).mapToLong(p -> p.balance).sum();
        summary.setText("تعداد نتایج: " + list.size()
                + " | جمع خرید فعال بازه: " + Fmt.money(activeTotal) + " تومان"
                + " | مانده پرداخت خریدهای فعال: " + Fmt.money(activeBalance) + " تومان");
    }

    private M.Purchase selected() {
        M.Purchase p = table.getSelectionModel().getSelectedItem();
        if (p == null) Dialogs.info("ابتدا یک فاکتور خرید از جدول انتخاب کنید.");
        return p;
    }

    // ================= فاکتور خرید جدید =================

    private void openNewPurchase() {
        Stage stage = new Stage();
        stage.setTitle("فاکتور خرید جدید");
        stage.setScene(new Scene(buildEditorPane(stage), 940, 700));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private VBox buildEditorPane(Stage stage) {
        GridPane form = Ui.form();
        int row = 0;

        // تأمین‌کننده با جست‌وجو
        ComboBox<M.Supplier> supCombo = new ComboBox<>();
        supCombo.setPrefWidth(280);
        TextField supSearch = Ui.field("جست‌وجوی تأمین‌کننده (نام، کد یا تلفن)");
        List<M.Supplier> allSuppliers = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM suppliers ORDER BY name")) allSuppliers.add(M.Supplier.from(r));
        supCombo.setItems(FXCollections.observableArrayList(allSuppliers));
        supCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Supplier s, boolean empty) {
                super.updateItem(s, empty);
                setText(empty || s == null ? null : (s.code == null ? "" : s.code + " - ") + s.name);
            }
        });
        supCombo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Supplier s, boolean empty) {
                super.updateItem(s, empty);
                setText(empty || s == null ? "تأمین‌کننده را انتخاب کنید" : (s.code == null ? "" : s.code + " - ") + s.name);
            }
        });
        supSearch.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim();
            List<M.Supplier> f = new ArrayList<>();
            for (M.Supplier s : allSuppliers) {
                if (q.isEmpty() || (s.name != null && s.name.contains(q))
                        || (s.code != null && s.code.contains(q)) || (s.phone != null && s.phone.contains(q))) f.add(s);
            }
            supCombo.setItems(FXCollections.observableArrayList(f));
        });
        form.add(Ui.lbl("تأمین‌کننده:"), 0, row);
        VBox supBox = new VBox(4, supCombo, supSearch);
        form.add(supBox, 1, row++);

        JDateField date = new JDateField(Jalali.today());
        row = Ui.row(form, row, "تاریخ:", date);

        // افزودن کالا
        TextField prodSearch = Ui.field("جست‌وجوی کالا (کد، نام یا بارکد)");
        ComboBox<M.Product> prodCombo = new ComboBox<>();
        prodCombo.setPrefWidth(280);
        List<M.Product> allProducts = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM products WHERE is_service=0 ORDER BY code")) allProducts.add(M.Product.from(r));
        prodCombo.setItems(FXCollections.observableArrayList(allProducts));
        prodCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? null : p.code + " - " + p.name + " | موجودی: " + p.stock);
            }
        });
        prodSearch.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim();
            List<M.Product> f = new ArrayList<>();
            for (M.Product p : allProducts) {
                if (q.isEmpty() || (p.name != null && p.name.contains(q)) || (p.code != null && p.code.contains(q))
                        || (p.barcode != null && !p.barcode.isBlank() && p.barcode.contains(q))) f.add(p);
            }
            prodCombo.setItems(FXCollections.observableArrayList(f));
        });
        TextField qty = Ui.field("تعداد");
        TextField cost = Ui.moneyField("بهای واحد (تومان)");
        Button addBtn = Ui.btnPrimary("افزودن");
        HBox addRow = new HBox(8, prodCombo, qty, cost, addBtn);
        addRow.setAlignment(Pos.CENTER_RIGHT);
        form.add(Ui.lbl("افزودن قلم:"), 0, row);
        form.add(addRow, 1, row++);

        // جدول اقلام
        ObservableList<M.InvoiceItem> rows = FXCollections.observableArrayList();
        TableView<M.InvoiceItem> itemsTable = Ui.table();
        itemsTable.setPrefHeight(190);
        itemsTable.getColumns().add(Ui.col("کالا", i -> i.name, 300));
        itemsTable.getColumns().add(Ui.centerCol("تعداد", i -> String.valueOf(i.qty), 80));
        itemsTable.getColumns().add(Ui.moneyCol("بهای واحد", i -> i.unitPrice, 130));
        itemsTable.getColumns().add(Ui.moneyCol("مبلغ کل", i -> i.lineTotal, 140));
        itemsTable.setItems(rows);
        Button delBtn = Ui.btnDanger("حذف قلم");
        delBtn.setOnAction(e -> {
            M.InvoiceItem it = itemsTable.getSelectionModel().getSelectedItem();
            if (it != null) rows.remove(it);
        });
        HBox delRow = new HBox(8, delBtn);
        delRow.setAlignment(Pos.CENTER_RIGHT);

        // انتخاب کالا: پر کردن بهای پیشنهادی
        prodCombo.setOnAction(e -> {
            M.Product p = prodCombo.getSelectionModel().getSelectedItem();
            if (p != null) cost.setText(Fmt.money(p.buyPrice));
        });
        addBtn.setOnAction(e -> {
            M.Product p = prodCombo.getSelectionModel().getSelectedItem();
            if (p == null) { Dialogs.info("ابتدا کالا را انتخاب کنید."); return; }
            int q;
            try { q = Integer.parseInt(Fmt.latin(qty.getText()).trim()); } catch (Exception ex) { Dialogs.info("تعداد را وارد کنید."); return; }
            if (q <= 0) { Dialogs.info("تعداد باید بزرگ‌تر از صفر باشد."); return; }
            long c = Ui.moneyValue(cost);
            if (c < 0) { Dialogs.info("بهای واحد نامعتبر است."); return; }
            M.InvoiceItem it = new M.InvoiceItem();
            it.productId = p.id;
            it.name = p.name;
            it.qty = q;
            it.unitPrice = c;
            it.lineTotal = (long) q * c;
            rows.add(it);
            qty.setText("");
            prodCombo.getSelectionModel().clearSelection();
            cost.setText("");
        });

        Label totals = Ui.hint("");
        TextField paidField = Ui.moneyField("مبلغ پرداخت اولیه (تومان)");
        paidField.setText("0");
        Runnable updateTotals = () -> {
            long total = rows.stream().mapToLong(i -> i.lineTotal).sum();
            long paid = Ui.moneyValue(paidField);
            totals.setText("جمع اقلام: " + Fmt.money(total) + " تومان | پرداخت: " + Fmt.money(paid)
                    + " تومان | مانده: " + Fmt.money(Math.max(0, total - paid)) + " تومان");
        };
        rows.addListener((ListChangeListener<M.InvoiceItem>) c -> updateTotals.run());
        paidField.textProperty().addListener((o, a, b) -> updateTotals.run());

        ComboBox<M.Account> accCombo = new ComboBox<>();
        List<M.Account> cashAccounts = AccountingService.cashAccounts();
        accCombo.setItems(FXCollections.observableArrayList(cashAccounts));
        accCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        accCombo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? "حساب پرداخت" : a.code + " - " + a.name);
            }
        });
        if (!cashAccounts.isEmpty()) accCombo.getSelectionModel().selectFirst();

        TextArea notes = new TextArea();
        notes.setPromptText("یادداشت فاکتور خرید");
        notes.setPrefRowCount(2);

        row = Ui.row(form, row, "پرداخت:", paidField);
        row = Ui.row(form, row, "حساب پرداخت:", accCombo);
        row = Ui.row(form, row, "یادداشت:", notes);

        Label err = Ui.hint("");
        Button save = Ui.btnPrimary("ثبت خرید");
        save.setOnAction(e -> {
            M.Supplier sup = supCombo.getSelectionModel().getSelectedItem();
            if (sup == null) { err.setText("تأمین‌کننده را انتخاب کنید."); return; }
            String dateJ = date.getText();
            if (dateJ == null || dateJ.isBlank() || Jalali.parse(dateJ) == null) { err.setText("تاریخ فاکتور را به‌صورت 1403/05/12 وارد کنید."); return; }
            if (rows.isEmpty()) { err.setText("حداقل یک قلم کالا به فاکتور اضافه کنید."); return; }
            long paid = Ui.moneyValue(paidField);
            if (paid < 0) { err.setText("مبلغ پرداخت نامعتبر است."); return; }
            Long payAcc = null;
            if (paid > 0) {
                M.Account acc = accCombo.getSelectionModel().getSelectedItem();
                if (acc == null) { err.setText("برای پرداخت، حساب صندوق/بانک را انتخاب کنید."); return; }
                payAcc = acc.id;
            }
            List<InvoiceService.ItemInput> items = new ArrayList<>();
            for (M.InvoiceItem it : rows) items.add(new InvoiceService.ItemInput(it.productId, it.name, it.qty, it.unitPrice));
            try {
                long id = PurchaseService.create(sup.id, dateJ, items, paid, payAcc, notes.getText());
                Object num = Database.scalar("SELECT number FROM purchases WHERE id=?", id);
                Dialogs.info("فاکتور خرید شماره " + num + " با موفقیت ثبت شد.\nموجودی انبار اقلام خریداری‌شده به‌صورت خودکار افزایش یافت.");
                stage.close();
                reload();
            } catch (Exception ex) {
                err.setText("ثبت خرید انجام نشد: " + (ex.getMessage() == null ? ex.toString() : ex.getMessage()));
            }
        });
        HBox saveRow = new HBox(8, err, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(12, form, itemsTable, delRow, totals, saveRow);
        root.setPadding(new javafx.geometry.Insets(14));
        return root;
    }

    // ================= ثبت پرداخت =================

    private void openPayment() {
        M.Purchase sel = selected();
        if (sel == null) return;
        if (!"active".equals(sel.status)) { Dialogs.info("فاکتور خرید ابطال‌شده قابل پرداخت نیست."); return; }
        if (sel.balance <= 0) { Dialogs.info("این فاکتور خرید کاملاً پرداخت شده است."); return; }

        Stage stage = new Stage();
        stage.setTitle("ثبت پرداخت بابت خرید " + sel.number);
        GridPane form = Ui.form();
        TextField amount = Ui.moneyField("مبلغ پرداخت (تومان)");
        amount.setText(Fmt.money(sel.balance));
        ComboBox<M.Account> accCombo = new ComboBox<>();
        List<M.Account> cashAccounts = AccountingService.cashAccounts();
        accCombo.setItems(FXCollections.observableArrayList(cashAccounts));
        accCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        accCombo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? "حساب پرداخت" : a.code + " - " + a.name);
            }
        });
        if (!cashAccounts.isEmpty()) accCombo.getSelectionModel().selectFirst();
        TextField note = Ui.field("توضیح (اختیاری)");
        int r = 0;
        r = Ui.row(form, r, "تأمین‌کننده:", Ui.lbl(sel.supplierName == null ? "-" : sel.supplierName));
        r = Ui.row(form, r, "مانده فاکتور:", Ui.lbl(Fmt.moneyT(sel.balance)));
        r = Ui.row(form, r, "مبلغ پرداخت:", amount);
        r = Ui.row(form, r, "حساب پرداخت:", accCombo);
        r = Ui.row(form, r, "توضیح:", note);
        Label err = Ui.hint("");
        Button save = Ui.btnPrimary("ثبت پرداخت");
        save.setOnAction(e -> {
            long amt = Ui.moneyValue(amount);
            if (amt <= 0) { err.setText("مبلغ پرداخت را وارد کنید."); return; }
            if (amt > sel.balance) { err.setText("مبلغ بیشتر از مانده فاکتور است."); return; }
            M.Account acc = accCombo.getSelectionModel().getSelectedItem();
            if (acc == null) { err.setText("حساب صندوق/بانک را انتخاب کنید."); return; }
            try {
                PurchaseService.addPayment(sel.id, amt, acc.id, note.getText());
                Dialogs.info("پرداخت " + Fmt.moneyT(amt) + " بابت فاکتور خرید " + sel.number + " ثبت شد.");
                stage.close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox saveRow = new HBox(8, err, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);
        VBox root = new VBox(14, form, saveRow);
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 460, 340);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    // ================= جزئیات فاکتور =================

    private void showDetails() {
        M.Purchase sel = selected();
        if (sel == null) return;

        Stage stage = new Stage();
        stage.setTitle("جزئیات فاکتور خرید " + sel.number);
        GridPane head = Ui.form();
        int r = 0;
        r = Ui.row(head, r, "تأمین‌کننده:", Ui.lbl(sel.supplierName == null ? "-" : sel.supplierName));
        r = Ui.row(head, r, "تاریخ:", Ui.lbl(Fmt.fa(sel.dateJ)));
        r = Ui.row(head, r, "وضعیت:", Ui.lbl("void".equals(sel.status) ? "ابطال‌شده" : "فعال"));
        r = Ui.row(head, r, "جمع کل:", Ui.lbl(Fmt.moneyT(sel.total)));
        r = Ui.row(head, r, "پرداخت‌شده:", Ui.lbl(Fmt.moneyT(sel.paid)));
        r = Ui.row(head, r, "مانده:", Ui.lbl(Fmt.moneyT(sel.balance)));
        r = Ui.row(head, r, "ثبت‌کننده:", Ui.lbl(sel.createdBy == null ? "-" : sel.createdBy));
        if (sel.notes != null && !sel.notes.isBlank()) r = Ui.row(head, r, "یادداشت:", Ui.lbl(sel.notes));
        String voidReason = M.str(Database.row("SELECT void_reason FROM purchases WHERE id=?", sel.id), "void_reason");
        if ("void".equals(sel.status) && voidReason != null && !voidReason.isBlank())
            Ui.row(head, r, "علت ابطال:", Ui.lbl(voidReason));

        TableView<Map<String, Object>> items = Ui.table();
        items.setPrefHeight(260);
        items.getColumns().add(Ui.centerCol("کد کالا", m -> M.str(m, "pcode") == null ? "-" : M.str(m, "pcode"), 110));
        items.getColumns().add(Ui.col("کالا", m -> M.str(m, "name"), 260));
        items.getColumns().add(Ui.centerCol("تعداد", m -> Fmt.fa(String.valueOf(M.ing(m, "qty"))), 80));
        items.getColumns().add(Ui.moneyCol("بهای واحد", m -> M.lng(m, "unit_cost"), 130));
        items.getColumns().add(Ui.moneyCol("مبلغ کل", m -> M.lng(m, "line_total"), 140));
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT pi.*, p.code AS pcode FROM purchase_items pi
                LEFT JOIN products p ON p.id=pi.product_id
                WHERE pi.purchase_id=? ORDER BY pi.id
""", sel.id);
        items.setItems(FXCollections.observableArrayList(rows));
        long total = rows.stream().mapToLong(m -> M.lng(m, "line_total")).sum();

        VBox root = new VBox(12, head, items, Ui.hint("جمع اقلام: " + Fmt.moneyT(total)));
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 760, 560);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    // ================= ابطال فاکتور =================

    private void voidPurchase() {
        M.Purchase sel = selected();
        if (sel == null) return;
        if (!"active".equals(sel.status)) { Dialogs.info("این فاکتور قبلاً ابطال شده است."); return; }
        if (!AuthService.isAdmin()) {
            Dialogs.error("دسترسی غیرمجاز", new RuntimeException("ابطال فاکتور خرید فقط توسط مدیر سیستم امکان‌پذیر است."));
            return;
        }
        String reason = Dialogs.ask("علت ابطال", "علت ابطال فاکتور خرید " + sel.number + " را وارد کنید:", "");
        if (reason == null) return;
        if (reason.isBlank()) { Dialogs.info("علت ابطال نمی‌تواند خالی باشد."); return; }
        if (!Dialogs.confirm("فاکتور خرید " + sel.number + " ابطال شود؟\nموجودی انبار اقلام برگشت می‌خورد و سند حسابداری معکوس ثبت می‌شود.")) return;
        try {
            PurchaseService.voidPurchase(sel.id, reason.trim());
            Dialogs.info("فاکتور خرید " + sel.number + " ابطال شد.");
            reload();
        } catch (Exception ex) { Dialogs.error(ex); }
    }

    // ================= خروجی اکسل =================

    private void doExcel() {
        List<M.Purchase> list = table.getItems();
        if (list == null || list.isEmpty()) { Dialogs.info("داده‌ای برای خروجی اکسل وجود ندارد."); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی اکسل");
        fc.setInitialFileName("purchases-" + Jalali.today().replace('/', '-') + ".xlsx");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File f = fc.showSaveDialog(getScene() != null && getScene().getWindow() != null
                ? getScene().getWindow() : null);
        if (f == null) return;
        try {
            String[] headers = {"شماره", "تأمین‌کننده", "تاریخ", "جمع کل", "پرداخت‌شده", "مانده", "وضعیت", "ثبت‌کننده"};
            String[][] data = new String[list.size()][headers.length];
            for (int i = 0; i < list.size(); i++) {
                M.Purchase p = list.get(i);
                data[i] = new String[]{
                        p.number, p.supplierName == null ? "" : p.supplierName, p.dateJ,
                        Fmt.money(p.total), Fmt.money(p.paid), Fmt.money(p.balance),
                        "void".equals(p.status) ? "ابطال‌شده" : "فعال",
                        p.createdBy == null ? "" : p.createdBy};
            }
            ExportService.excel(data, headers, f, "فاکتور خرید");
            Dialogs.info("خروجی اکسل ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) { Dialogs.error(ex); }
    }
}
