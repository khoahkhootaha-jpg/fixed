package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.InvoiceService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.JDateField;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.ObservableList;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** مدیریت فاکتور فروش و پیش‌فاکتور: صدور، پرداخت، چاپ، PDF، ویرایش و ابطال */
public class SalesView extends VBox {

    private final TableView<M.Invoice> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجوی شماره فاکتور یا نام مشتری");
    private final ComboBox<String> typeFilter = new ComboBox<>(FXCollections.observableArrayList("همه", "فاکتور فروش", "پیش‌فاکتور"));
    private final ComboBox<String> statusFilter = new ComboBox<>(FXCollections.observableArrayList("همه", "active", "void", "converted"));
    private final JDateField from = new JDateField(null);
    private final JDateField to = new JDateField(null);
    private final Label summary = Ui.hint("");

    public SalesView() {
        getChildren().addAll(Ui.h1("فاکتور فروش و پیش‌فاکتور"), buildToolbar(), summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        typeFilter.getSelectionModel().selectFirst();
        statusFilter.getSelectionModel().selectFirst();
        statusFilter.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(item == null || empty ? null
                        : switch (item) { case "active" -> "فعال"; case "void" -> "ابطال‌شده"; case "converted" -> "تبدیل‌شده"; default -> item; });
            }
        });
        search.textProperty().addListener((o, a, b) -> reload());
        typeFilter.setOnAction(e -> reload());
        statusFilter.setOnAction(e -> reload());
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {});
        reload();
    }

    public void refresh() { reload(); }

    private Node buildToolbar() {
        Button newSale = Ui.btnPrimary("فاکتور فروش جدید");
        newSale.setOnAction(e -> openNewSale());
        Button newProforma = Ui.btn("پیش‌فاکتور جدید");
        newProforma.setOnAction(e -> openProformaEditor());
        Button details = Ui.btn("جزئیات فاکتور");
        details.setOnAction(e -> showDetails());
        Button pay = Ui.btn("ثبت دریافت وجه");
        pay.setOnAction(e -> openPayment());
        Button print = Ui.btn("چاپ");
        print.setOnAction(e -> doPrint());
        Button pdf = Ui.btn("خروجی PDF");
        pdf.setOnAction(e -> doPdf());
        Button editBtn = Ui.btn("ویرایش");
        editBtn.setOnAction(e -> openEdit());
        Button voidBtn = Ui.btnDanger("ابطال فاکتور");
        voidBtn.setOnAction(e -> voidInvoice());
        Button convertBtn = Ui.btn("تبدیل به فاکتور فروش");
        convertBtn.setOnAction(e -> convertProforma());
        Button refresh = Ui.btnGhost("به‌روزرسانی");
        refresh.setOnAction(e -> reload());

        HBox filters = Ui.toolbar(search, typeFilter, statusFilter,
                new Label("از:"), from, new Label("تا:"), to, refresh);
        HBox actions = Ui.toolbar(newSale, newProforma, details, pay, editBtn, print, pdf, convertBtn, voidBtn);
        typeFilter.setPrefWidth(120);
        statusFilter.setPrefWidth(120);
        search.setPrefWidth(220);
        VBox v = new VBox(8, filters, actions);
        v.getStyleClass().add("toolbar");
        return v;
    }

    private void buildColumns() {
        table.getColumns().add(Ui.centerCol("شماره فاکتور", i -> i.number, 120));
        table.getColumns().add(Ui.centerCol("نوع", i -> i.isProforma() ? "پیش‌فاکتور" : "فاکتور فروش", 90));
        table.getColumns().add(Ui.col("مشتری", i -> i.customerName == null ? "متفرقه" : i.customerName, 170));
        table.getColumns().add(Ui.centerCol("تاریخ", i -> Fmt.fa(i.dateJ), 90));
        table.getColumns().add(Ui.moneyCol("مبلغ کل", i -> i.total, 120));
        table.getColumns().add(Ui.moneyCol("پرداخت‌شده", i -> i.paid, 120));
        table.getColumns().add(Ui.moneyCol("مانده", i -> i.balance, 120));
        table.getColumns().add(Ui.centerCol("وضعیت", i -> switch (i.status) {
            case "active" -> "فعال"; case "void" -> "ابطال‌شده"; case "converted" -> "تبدیل‌شده"; default -> i.status; }, 80));
        table.getColumns().add(Ui.centerCol("روش پرداخت", i -> methodLabel(i.paymentMethod), 90));
        table.getColumns().add(Ui.centerCol("ثبت‌کننده", i -> i.createdBy == null ? "" : i.createdBy, 80));
    }

    private String methodLabel(String m) {
        if (m == null) return "-";
        return switch (m) { case "cash" -> "نقدی"; case "card" -> "کارت‌خوان";
            case "transfer" -> "انتقال بانکی"; case "cheque" -> "چک"; default -> m; };
    }

    public void reload() {
        String type = switch (typeFilter.getValue() == null ? "همه" : typeFilter.getValue()) {
            case "فاکتور فروش" -> "sale"; case "پیش‌فاکتور" -> "proforma"; default -> null; };
        String status = statusFilter.getValue() == null || "همه".equals(statusFilter.getValue()) ? null : statusFilter.getValue();
        List<M.Invoice> list = new ArrayList<>();
        for (Map<String, Object> r : InvoiceService.search(search.getText(), type, status,
                from.isEmpty() ? null : from.getText(), to.isEmpty() ? null : to.getText(), 500)) {
            list.add(M.Invoice.from(r));
        }
        table.setItems(FXCollections.observableArrayList(list));
        long total = list.stream().filter(i -> "active".equals(i.status) && !i.isProforma()).mapToLong(i -> i.total).sum();
        summary.setText("تعداد نتایج: " + list.size() + " | جمع فروش فعال: " + Fmt.money(total) + " تومان");
    }

    private M.Invoice selected() {
        M.Invoice i = table.getSelectionModel().getSelectedItem();
        if (i == null) Dialogs.info("ابتدا یک فاکتور از جدول انتخاب کنید.");
        return i;
    }

    // ================= صدور فاکتور =================

    private void openNewSale() {
        Stage stage = new Stage();
        stage.setTitle("صدور فاکتور فروش");
        stage.setScene(new Scene(buildEditorPane(null, false, stage), 900, 680));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private void openEdit() {
        M.Invoice sel = selected();
        if (sel == null) return;
        if (sel.isProforma()) { Dialogs.info("پیش‌فاکتور قابل ویرایش نیست؛ آن را به فاکتور تبدیل کنید یا پیش‌فاکتور جدید بزنید."); return; }
        if (!"active".equals(sel.status)) { Dialogs.info("فاکتور ابطال‌شده قابل ویرایش نیست."); return; }
        if (sel.paid > 0) { Dialogs.info("فاکتوری که پرداخت دارد قابل ویرایش نیست؛ فاکتور را ابطال و مجدد صادر کنید."); return; }
        Stage stage = new Stage();
        stage.setTitle("ویرایش فاکتور " + sel.number);
        stage.setScene(new Scene(buildEditorPane(sel, false, stage), 900, 680));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private void openProformaEditor() {
        Stage stage = new Stage();
        stage.setTitle("صدور پیش‌فاکتور");
        stage.setScene(new Scene(buildEditorPane(null, true, stage), 900, 680));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    /** رکورد داخلی اقلام ویرایشگر */
    static class Row {
        final M.InvoiceItem item;
        Row(M.InvoiceItem it) { this.item = it; }
        String name() { return item.name; }
        Integer qty() { return item.qty; }
        Long price() { return item.unitPrice; }
        Long total() { return item.lineTotal; }
    }

    /** پنل ویرایشگر: editing=null و proforma=false => فاکتور فروش جدید | proforma=true => پیش‌فاکتور جدید */
    private VBox buildEditorPane(M.Invoice editing, boolean proforma, Stage stage) {
        GridPane form = Ui.form();
        int row = 0;

        // مشتری با جست‌وجو
        ComboBox<M.Customer> cust = new ComboBox<>();
        cust.setPrefWidth(280);
        TextField custSearch = Ui.field("جست‌وجوی مشتری (نام، شرکت، تلفن)");
        List<M.Customer> allCustomers = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM customers ORDER BY full_name")) allCustomers.add(M.Customer.from(r));
        cust.setItems(FXCollections.observableArrayList(allCustomers));
        cust.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Customer c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty || c == null ? null : c.display());
            }
        });
        cust.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Customer c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty || c == null ? "مشتری متفرقه" : c.display());
            }
        });
        cust.getSelectionModel().selectFirst();
        custSearch.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim();
            List<M.Customer> f = new ArrayList<>();
            for (M.Customer c : allCustomers) {
                if (q.isEmpty() || (c.fullName != null && c.fullName.contains(q))
                        || (c.company != null && c.company.contains(q)) || (c.phone != null && c.phone.contains(q))) f.add(c);
            }
            cust.setItems(FXCollections.observableArrayList(f));
        });
        form.add(Ui.lbl("مشتری:"), 0, row);
        VBox custBox = new VBox(4, cust, custSearch);
        form.add(custBox, 1, row++);

        JDateField date = new JDateField(editing != null ? editing.dateJ : com.firecrm.util.Jalali.today());
        row = Ui.row(form, row, "تاریخ:", date);

        // افزودن کالا
        TextField prodSearch = Ui.field("جست‌وجوی کالا (کد، نام یا بارکد)");
        ComboBox<M.Product> prodCombo = new ComboBox<>();
        prodCombo.setPrefWidth(280);
        List<M.Product> allProducts = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM products ORDER BY code")) allProducts.add(M.Product.from(r));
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
        TextField price = Ui.moneyField("قیمت واحد");
        Button addBtn = Ui.btnPrimary("افزودن به فاکتور");
        Label prodHint = Ui.hint("");
        HBox addRow = new HBox(8, prodCombo, qty, price, addBtn);
        addRow.setAlignment(Pos.CENTER_RIGHT);

        ObservableList<Row> rows = FXCollections.observableArrayList();
        if (editing != null) {
            for (M.InvoiceItem it : InvoiceService.items(editing.id)) rows.add(new Row(it));
        }
        TableView<Row> itemsTable = Ui.table();
        itemsTable.setPrefHeight(180);
        itemsTable.getColumns().add(Ui.col("کالا / خدمات", Row::name, 260));
        itemsTable.getColumns().add(Ui.centerCol("تعداد", r -> String.valueOf(r.qty()), 70));
        itemsTable.getColumns().add(Ui.moneyCol("قیمت واحد", Row::price, 120));
        itemsTable.getColumns().add(Ui.moneyCol("مبلغ کل", Row::total, 130));
        Button delBtn = Ui.btnDanger("حذف قلم");
        delBtn.setOnAction(e -> {
            Row r = itemsTable.getSelectionModel().getSelectedItem();
            if (r != null) rows.remove(r);
        });
        HBox delRow = new HBox(8, delBtn);
        delRow.setAlignment(Pos.CENTER_RIGHT);
        itemsTable.setItems(rows);

        // انتخاب کالا: پر کردن قیمت پیشنهادی
        Runnable fillPrice = () -> {
            M.Product p = prodCombo.getSelectionModel().getSelectedItem();
            if (p != null) {
                price.setText(Fmt.money(p.sellPrice));
                prodHint.setText(p.isService == 1 ? "خدمات - بدون کاهش موجودی"
                        : "موجودی فعلی: " + p.stock + (p.stock <= 0 ? " | هشدار: موجودی صفر است" : ""));
            }
        };
        prodCombo.setOnAction(e -> fillPrice.run());
        addBtn.setOnAction(e -> {
            M.Product p = prodCombo.getSelectionModel().getSelectedItem();
            int q;
            long pr;
            try { q = Integer.parseInt(Fmt.latin(qty.getText())); } catch (Exception ex) { Dialogs.info("تعداد را وارد کنید."); return; }
            pr = Ui.moneyValue(price);
            if (p == null || q <= 0 || pr < 0) { Dialogs.info("کالا، تعداد و قیمت را کامل کنید."); return; }
            M.InvoiceItem it = new M.InvoiceItem();
            it.productId = p.id;
            it.name = p.name;
            it.qty = q;
            it.unitPrice = pr;
            it.lineTotal = (long) q * pr;
            rows.add(new Row(it));
            qty.setText("");
        });

        TextField discount = Ui.moneyField("تخفیف (تومان)");
        discount.setText("0");
        CheckBox taxCheck = new CheckBox("محاسبه مالیات و عوارض (" + InvoiceService.taxRate() + "٪)");
        taxCheck.setSelected(InvoiceService.taxEnabled());

        Label totals = new Label();
        totals.getStyleClass().add("h2");
        Runnable recalc = () -> {
            long sub = rows.stream().mapToLong(r -> (long) r.qty() * r.price()).sum();
            long disc = Ui.moneyValue(discount);
            long tax = taxCheck.isSelected() ? Math.round((sub - disc) * InvoiceService.taxRate() / 100.0) : 0;
            totals.setText("جمع کالاها: " + Fmt.money(sub) + " | تخفیف: " + Fmt.money(disc)
                    + " | مالیات: " + Fmt.money(tax) + " | مبلغ نهایی: " + Fmt.money(Math.max(0, sub - disc + tax)) + " تومان");
        };
        rows.addListener((ListChangeListener<Row>) c -> recalc.run());
        discount.textProperty().addListener((o, a, b) -> recalc.run());
        taxCheck.setOnAction(e -> recalc.run());

        // پرداخت — فقط برای فاکتور فروش
        ComboBox<String> method = new ComboBox<>(FXCollections.observableArrayList("نقدی", "کارت‌خوان", "انتقال بانکی", "چک"));
        method.getSelectionModel().selectFirst();
        ComboBox<M.Account> payAcc = new ComboBox<>(FXCollections.observableArrayList(com.firecrm.service.AccountingService.cashAccounts()));
        payAcc.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        payAcc.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? "انتخاب صندوق/بانک" : a.code + " - " + a.name);
            }
        });
        payAcc.getSelectionModel().selectFirst();
        TextField paid = Ui.moneyField("مبلغ پرداخت‌شده (تومان)");
        paid.setText("0");
        HBox chequeBox = new HBox(8);
        TextField chNum = Ui.field("شماره چک");
        TextField chBank = Ui.field("بانک");
        JDateField chDue = new JDateField(null);
        chequeBox.getChildren().addAll(new Label("چک:"), chNum, chBank, new Label("سررسید:"), chDue);
        chequeBox.setVisible(false);
        chequeBox.setManaged(false);
        method.setOnAction(e -> {
            boolean isChk = "چک".equals(method.getValue());
            chequeBox.setVisible(isChk);
            chequeBox.setManaged(isChk);
        });

        TextArea notes = new TextArea();
        notes.setPromptText("توضیحات فاکتور");
        notes.setPrefRowCount(2);
        notes.setText(editing != null && editing.notes != null ? editing.notes : "");

        form.add(Ui.lbl("روش پرداخت:"), 0, row);
        form.add(method, 1, row++);
        row = Ui.row(form, row, "مبلغ پرداخت‌شده:", paid);
        row = Ui.row(form, row, "حساب دریافت:", payAcc);
        form.add(chequeBox, 1, row++);
        row = Ui.row(form, row, "تخفیف:", discount);
        form.add(taxCheck, 1, row++);
        row = Ui.row(form, row, "توضیحات:", notes);

        HBox totalsBox = new HBox(totals);
        totalsBox.setAlignment(Pos.CENTER_RIGHT);

        Button save = Ui.btnPrimary(editing != null ? "ثبت اصلاحات" : (proforma ? "صدور پیش‌فاکتور" : "صدور فاکتور فروش"));
        Button cancel = Ui.btnGhost("بستن");
        cancel.setOnAction(e -> stage.close());

        save.setOnAction(e -> {
            try {
                if (rows.isEmpty()) { Dialogs.info("حداقل یک قلم کالا اضافه کنید."); return; }
                if (date.isEmpty() || com.firecrm.util.Jalali.parse(date.getText()) == null) {
                    Dialogs.info("تاریخ معتبر وارد کنید."); return;
                }
                M.Customer c = cust.getValue();
                long custId = c != null ? c.id : 0;
                List<InvoiceService.ItemInput> items = new ArrayList<>();
                for (Row r : rows) items.add(new InvoiceService.ItemInput(r.item.productId, r.item.name, r.item.qty, r.item.unitPrice));
                long disc = Ui.moneyValue(discount);
                long payAmt = Ui.moneyValue(paid);
                String mth = switch (method.getValue() == null ? "نقدی" : method.getValue()) {
                    case "کارت‌خوان" -> "card"; case "انتقال بانکی" -> "transfer"; case "چک" -> "cheque"; default -> "cash"; };
                Long accId = payAcc.getValue() != null ? payAcc.getValue().id : null;

                if (editing != null) {
                    InvoiceService.editInvoice(editing.id, date.getText(), items, disc, taxCheck.isSelected(), notes.getText());
                    Dialogs.info("اصلاحات فاکتور " + editing.number + " ثبت شد.");
                    stage.close();
                    reload();
                    return;
                }
                InvoiceService.ChequeInfo ci = "cheque".equals(mth)
                        ? new InvoiceService.ChequeInfo(chNum.getText(), chBank.getText(), payAmt, chDue.getText(),
                            c != null ? c.fullName : "متفرقه")
                        : null;
                long id = InvoiceService.create(proforma ? "proforma" : "sale", custId, date.getText(), items,
                        disc, taxCheck.isSelected(), proforma ? null : mth, proforma ? 0 : payAmt,
                        proforma ? null : accId, ci, notes.getText());
                Object numObj = Database.scalar("SELECT number FROM invoices WHERE id=?", id);
                stage.close();
                reload();
                afterSaveDialog(String.valueOf(numObj), id);
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });

        if (proforma) {
            // پیش‌فاکتور: پرداخت ندارد
            method.setDisable(true);
            paid.setDisable(true);
            payAcc.setDisable(true);
            chequeBox.setVisible(false);
            chequeBox.setManaged(false);
        }
        if (editing != null) {
            method.setDisable(true);
            paid.setDisable(true);
            payAcc.setDisable(true);
            M.Customer cur = allCustomers.stream().filter(x -> x.id == editing.customerId).findFirst().orElse(null);
            if (cur != null) cust.getSelectionModel().select(cur);
            if (editing.taxRate > 0) taxCheck.setSelected(true);
            discount.setText(Fmt.money(editing.discount));
        }

        HBox buttons = new HBox(10, save, cancel);
        buttons.setAlignment(Pos.CENTER);

        VBox v = new VBox(10, form, prodSearch, addRow, prodHint, itemsTable, delRow, totalsBox, buttons);
        v.setPadding(new Insets(14));
        v.setSpacing(8);
        return v;
    }

    private void afterSaveDialog(String number, long invoiceId) {
        Alert a = new Alert(Alert.AlertType.INFORMATION,
                "فاکتور " + number + " با موفقیت ثبت شد؛ موجودی انبار و اسناد حسابداری به‌صورت خودکار به‌روزرسانی شد.",
                ButtonType.OK);
        Dialogs.style(a);
        a.showAndWait();
        reload();
    }

    // ================= عملیات روی فاکتور انتخاب‌شده =================

    private void showDetails() {
        M.Invoice inv = selected();
        if (inv == null) return;
        Stage stage = new Stage();
        stage.setTitle("جزئیات فاکتور " + inv.number);
        TableView<M.InvoiceItem> t = Ui.table();
        t.getColumns().add(Ui.col("کالا / خدمات", i -> i.name, 280));
        t.getColumns().add(Ui.centerCol("تعداد", i -> String.valueOf(i.qty), 70));
        t.getColumns().add(Ui.moneyCol("قیمت واحد", i -> i.unitPrice, 120));
        t.getColumns().add(Ui.moneyCol("مبلغ کل", i -> i.lineTotal, 130));
        t.setItems(FXCollections.observableArrayList(InvoiceService.items(inv.id)));

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "مشتری:", Ui.lbl(inv.customerName == null ? "متفرقه" : inv.customerName));
        r = Ui.row(g, r, "تاریخ:", Ui.lbl(Fmt.fa(inv.dateJ)));
        r = Ui.row(g, r, "جمع کالاها:", Ui.money(inv.subtotal));
        r = Ui.row(g, r, "تخفیف:", Ui.money(inv.discount));
        r = Ui.row(g, r, "مالیات (" + inv.taxRate + "٪):", Ui.money(inv.taxAmount));
        r = Ui.row(g, r, "مبلغ نهایی:", Ui.money(inv.total));
        r = Ui.row(g, r, "پرداخت‌شده:", Ui.money(inv.paid));
        r = Ui.row(g, r, "مانده:", Ui.money(inv.balance));
        if (inv.voidReason != null) r = Ui.row(g, r, "علت ابطال:", Ui.lbl(inv.voidReason));

        // سوابق پرداخت
        TableView<Map<String, Object>> pays = Ui.table();
        TableColumn<Map<String, Object>, String> d1 = new TableColumn<>("تاریخ");
        d1.setCellValueFactory(cd -> new SimpleStringProperty(Fmt.fa(String.valueOf(cd.getValue().get("date_j")))));
        TableColumn<Map<String, Object>, String> d2 = new TableColumn<>("مبلغ");
        d2.setCellValueFactory(cd -> new SimpleStringProperty(Fmt.money(Fmt.parseMoney(String.valueOf(cd.getValue().get("amount"))))));
        TableColumn<Map<String, Object>, String> d3 = new TableColumn<>("روش");
        d3.setCellValueFactory(cd -> new SimpleStringProperty(methodLabel((String) cd.getValue().get("method"))));
        pays.getColumns().addAll(d1, d2, d3);
        pays.setPrefHeight(140);
        pays.setItems(FXCollections.observableArrayList(Database.rows(
                "SELECT date_j, amount, method FROM payments WHERE ref_type='invoice' AND ref_id=? ORDER BY id", inv.id)));

        VBox v = new VBox(10, t, g, Ui.h2("سوابق پرداخت"), pays);
        v.setPadding(new Insets(14));
        stage.setScene(new Scene(v, 640, 640));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.show();
    }

    private void openPayment() {
        M.Invoice inv = selected();
        if (inv == null) return;
        if (inv.isProforma()) { Dialogs.info("پیش‌فاکتور قابل پرداخت نیست؛ ابتدا آن را به فاکتور فروش تبدیل کنید."); return; }
        if (!"active".equals(inv.status)) { Dialogs.info("فاکتور ابطال‌شده قابل پرداخت نیست."); return; }
        if (inv.balance <= 0) { Dialogs.info("این فاکتور تسویه‌شده است."); return; }

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "فاکتور:", Ui.lbl(inv.number + " | مانده: " + Fmt.money(inv.balance) + " تومان"));
        TextField amount = Ui.moneyField("مبلغ دریافت");
        amount.setText(Fmt.money(inv.balance));
        r = Ui.row(g, r, "مبلغ:", amount);
        ComboBox<String> method = new ComboBox<>(FXCollections.observableArrayList("نقدی", "کارت‌خوان", "انتقال بانکی", "چک"));
        method.getSelectionModel().selectFirst();
        r = Ui.row(g, r, "روش پرداخت:", method);
        ComboBox<M.Account> acc = new ComboBox<>(FXCollections.observableArrayList(com.firecrm.service.AccountingService.cashAccounts()));
        acc.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        acc.getSelectionModel().selectFirst();
        r = Ui.row(g, r, "حساب دریافت:", acc);
        HBox chequeBox = new HBox(8);
        TextField chNum = Ui.field("شماره چک");
        TextField chBank = Ui.field("بانک");
        JDateField chDue = new JDateField(null);
        chequeBox.getChildren().addAll(new Label("چک:"), chNum, chBank, new Label("سررسید:"), chDue);
        chequeBox.setVisible(false);
        chequeBox.setManaged(false);
        method.setOnAction(e -> {
            boolean isChk = "چک".equals(method.getValue());
            chequeBox.setVisible(isChk);
            chequeBox.setManaged(isChk);
        });
        g.add(chequeBox, 1, r++);
        TextField note = Ui.field("توضیحات");
        r = Ui.row(g, r, "توضیحات:", note);

        Button save = Ui.btnPrimary("ثبت دریافت");
        save.setOnAction(e -> {
            try {
                long amt = Ui.moneyValue(amount);
                String mth = switch (method.getValue() == null ? "نقدی" : method.getValue()) {
                    case "کارت‌خوان" -> "card"; case "انتقال بانکی" -> "transfer"; case "چک" -> "cheque"; default -> "cash"; };
                Long accId = acc.getValue() != null ? acc.getValue().id : null;
                InvoiceService.ChequeInfo ci = "cheque".equals(mth)
                        ? new InvoiceService.ChequeInfo(chNum.getText(), chBank.getText(), amt, chDue.getText(),
                            inv.customerName != null ? inv.customerName : "متفرقه")
                        : null;
                InvoiceService.addPayment(inv.id, amt, mth, accId, ci, note.getText());
                Dialogs.info("دریافت وجه ثبت شد.");
                ((Stage) save.getScene().getWindow()).close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        Stage stage = new Stage();
        stage.setTitle("ثبت دریافت وجه - فاکتور " + inv.number);
        stage.setScene(new Scene(v, 520, 460));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.show();
    }

    private void voidInvoice() {
        M.Invoice inv = selected();
        if (inv == null) return;
        if (!com.firecrm.service.AuthService.isAdmin()) {
            Dialogs.info("ابطال فاکتور فقط توسط مدیر سیستم مجاز است.");
            return;
        }
        if (!"active".equals(inv.status)) { Dialogs.info("این فاکتور قبلاً ابطال شده است."); return; }
        if (!inv.isProforma() && inv.paid > 0) {
            Dialogs.info("این فاکتور پرداخت دارد. برای حفظ صحت حسابداری، ابطال آن توسط مدیر با آگاهی از پیامد مالی انجام شود؛ دریافتی‌ها به حساب مشتری باقی می‌مانند.");
        }
        String reason = Dialogs.ask("ابطال فاکتور " + inv.number, "علت ابطال:", "");
        if (reason == null || reason.isBlank()) { Dialogs.info("تعیین علت ابطال الزامی است."); return; }
        if (!Dialogs.confirm("فاکتور " + inv.number + " ابطال شود؟ موجودی انبار برگشت می‌خورد و سند معکوس ثبت می‌شود.")) return;
        try {
            InvoiceService.voidInvoice(inv.id, reason);
            Dialogs.info("فاکتور ابطال شد.");
            reload();
        } catch (Exception ex) { Dialogs.error(ex); }
    }

    private void convertProforma() {
        M.Invoice inv = selected();
        if (inv == null) return;
        if (!inv.isProforma()) { Dialogs.info("این گزینه فقط برای پیش‌فاکتور است."); return; }
        if (!"active".equals(inv.status)) { Dialogs.info("این پیش‌فاکتور فعال نیست."); return; }
        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "پیش‌فاکتور:", Ui.lbl(inv.number + " | مبلغ: " + Fmt.money(inv.total) + " تومان"));
        JDateField date = new JDateField(com.firecrm.util.Jalali.today());
        r = Ui.row(g, r, "تاریخ فاکتور:", date);
        ComboBox<String> method = new ComboBox<>(FXCollections.observableArrayList("نقدی", "کارت‌خوان", "انتقال بانکی", "چک"));
        method.getSelectionModel().selectFirst();
        r = Ui.row(g, r, "روش پرداخت:", method);
        TextField paid = Ui.moneyField("مبلغ پرداخت‌شده");
        paid.setText("0");
        r = Ui.row(g, r, "پرداخت‌شده:", paid);
        ComboBox<M.Account> acc = new ComboBox<>(FXCollections.observableArrayList(com.firecrm.service.AccountingService.cashAccounts()));
        acc.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        acc.getSelectionModel().selectFirst();
        r = Ui.row(g, r, "حساب دریافت:", acc);
        Button save = Ui.btnPrimary("تبدیل و صدور فاکتور");
        save.setOnAction(e -> {
            try {
                long amt = Ui.moneyValue(paid);
                String mth = switch (method.getValue() == null ? "نقدی" : method.getValue()) {
                    case "کارت‌خوان" -> "card"; case "انتقال بانکی" -> "transfer"; case "چک" -> "cheque"; default -> "cash"; };
                Long accId = acc.getValue() != null ? acc.getValue().id : null;
                long newId = InvoiceService.convertProforma(inv.id, date.getText(), mth, amt, accId, null);
                Object numObj = Database.scalar("SELECT number FROM invoices WHERE id=?", newId);
                Dialogs.info("فاکتور فروش " + numObj + " از پیش‌فاکتور صادر شد.");
                ((Stage) save.getScene().getWindow()).close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox btns = new HBox(10, save, Ui.btnGhost("بستن"));
        btns.setAlignment(Pos.CENTER);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        Stage stage = new Stage();
        stage.setTitle("تبدیل پیش‌فاکتور به فاکتور فروش");
        stage.setScene(new Scene(v, 520, 460));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.show();
    }

    private void doPrint() {
        M.Invoice inv = selected();
        if (inv == null) return;
        try {
            com.firecrm.service.ReportService.print(inv, InvoiceService.items(inv.id));
        } catch (Exception ex) { Dialogs.error(ex); }
    }

    private void doPdf() {
        M.Invoice inv = selected();
        if (inv == null) return;
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره PDF فاکتور");
        fc.setInitialFileName(inv.number + ".pdf");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File f = fc.showSaveDialog(AppStage());
        if (f == null) return;
        // تضمین پسوند .pdf حتی اگر کاربر آن را تایپ نکرده باشد
        if (!f.getName().toLowerCase().endsWith(".pdf"))
            f = new File(f.getParentFile(), f.getName() + ".pdf");
        File dest = f;
        try {
            String path = com.firecrm.service.ReportService.exportPdf(inv, InvoiceService.items(inv.id), dest);
            boolean opened = false;
            try {
                java.awt.Desktop.getDesktop().open(dest);
                opened = true;
            } catch (Throwable ignored) { }
            Dialogs.info("PDF ذخیره شد در:\n" + path
                    + (opened ? "\n\nفایل الان برای شما باز است."
                              : "\n\nاگر فایل را نمی‌بینید، در آن پوشه F5 بزنید."));
        } catch (Exception ex) {
            Dialogs.error("ذخیره PDF انجام نشد.\nمقصد: " + dest.getAbsolutePath()
                    + "\n(اگر پوشه در OneDrive یا پوشه‌های محافظت‌شده است، ذخیره در "
                    + "دسکتاپ یا درایو D را امتحان کنید)", ex);
        }
    }

    private static javafx.stage.Window AppStage() {
        return com.firecrm.App.stage().getScene().getWindow();
    }
}
