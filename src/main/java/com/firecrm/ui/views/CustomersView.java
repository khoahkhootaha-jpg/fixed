package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.AuthService;
import com.firecrm.service.ExportService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** نمای مدیریت مشتریان: ثبت، ویرایش، حذف، سوابق خرید و سرویس، خروجی اکسل */
public class CustomersView extends VBox {

    /** ردیف نمایش جدول: مشتری + مانده حساب + تعداد خریدها */
    public static class Row {
        public final M.Customer c;
        public final long balance;
        public final long purchases;
        Row(M.Customer c, long balance, long purchases) {
            this.c = c; this.balance = balance; this.purchases = purchases;
        }
        public String balanceText() {
            String m = Fmt.money(balance);
            if (balance > 0) return m + " (بدهکار)";
            if (balance < 0) return m + " (بستانکار)";
            return m;
        }
        public String searchText() {
            return (nz(c.code) + " " + nz(c.fullName) + " " + nz(c.company) + " " + nz(c.phone)).toLowerCase();
        }
    }

    private final TableView<Row> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجو بر اساس کد، نام، شرکت یا تلفن");
    private final Label summary = Ui.hint("");
    private final List<Row> all = new ArrayList<>();
    private final ObservableList<Row> source = FXCollections.observableArrayList();
    private final FilteredList<Row> filtered = new FilteredList<>(source);

    public CustomersView() {
        getChildren().addAll(Ui.h1("مدیریت مشتریان"), buildToolbar(), search, summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        search.textProperty().addListener((o, ov, nv) -> applyFilter());
        refresh();
    }

    private HBox buildToolbar() {
        Button add = Ui.btnPrimary("ثبت مشتری جدید");
        add.setOnAction(e -> showEditor(null));
        Button edit = Ui.btn("ویرایش");
        edit.setOnAction(e -> { Row r = selected(); if (r != null) showEditor(r.c); else Dialogs.info("ابتدا یک مشتری را از جدول انتخاب کنید."); });
        Button history = Ui.btn("سوابق مشتری");
        history.setOnAction(e -> { Row r = selected(); if (r != null) showHistory(r.c); else Dialogs.info("ابتدا یک مشتری را از جدول انتخاب کنید."); });
        Button del = Ui.btnDanger("حذف");
        del.setOnAction(e -> deleteSelected());
        Button excel = Ui.btnGhost("خروجی Excel");
        excel.setOnAction(e -> exportExcel());
        return Ui.toolbar(add, edit, history, del, Ui.sep(), excel);
    }

    private void buildColumns() {
        TableColumn<Row, String> code = Ui.col("کد", r -> nz(r.c.code), 80);
        TableColumn<Row, String> name = Ui.col("نام و نام خانوادگی", r -> nz(r.c.fullName), 170);
        TableColumn<Row, String> company = Ui.col("شرکت", r -> nz(r.c.company), 150);
        TableColumn<Row, String> phone = Ui.col("تلفن", r -> Fmt.fa(nz(r.c.phone)), 120);
        TableColumn<Row, String> address = Ui.col("آدرس", r -> nz(r.c.address), 200);
        TableColumn<Row, String> balance = Ui.moneyCol("مانده حساب", r -> r.balance, 140);
        balance.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().balanceText()));
        TableColumn<Row, String> purchases = Ui.centerCol("خریدها", r -> Fmt.fa(String.valueOf(r.purchases)), 70);
        TableColumn<Row, String> notes = Ui.col("یادداشت", r -> nz(r.c.notes), 160);
        table.getColumns().addAll(code, name, company, phone, address, balance, purchases, notes);
        table.setItems(filtered);
        table.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(Row r, boolean empty) {
                super.updateItem(r, empty);
                setOnMouseClicked(ev -> {
                    if (ev.getClickCount() == 2 && !empty && r != null) showHistory(r.c);
                });
            }
        });
    }

    public void refresh() {
        all.clear();
        try {
            List<M.Customer> list = new ArrayList<>();
            for (Map<String, Object> r : Database.rows("SELECT * FROM customers ORDER BY id")) list.add(M.Customer.from(r));
            for (M.Customer c : list) {
                long balance = AccountingService.customerBalance(c.id);
                long purchases = Database.scalarLong(
                        "SELECT COUNT(*) FROM invoices WHERE customer_id=? AND type='sale' AND status='active'", c.id);
                all.add(new Row(c, balance, purchases));
            }
        } catch (Exception e) {
            Dialogs.error(e);
        }
        applyFilter();
    }

    private void applyFilter() {
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        source.setAll(all);
        filtered.setPredicate(r -> q.isEmpty() || r.searchText().contains(q));
        long debt = all.stream().mapToLong(r -> Math.max(0, r.balance)).sum();
        summary.setText("تعداد مشتریان: " + Fmt.fa(String.valueOf(all.size()))
                + "   |   مجموع مطالبات (بدهی مشتریان): " + Fmt.money(debt) + " تومان");
    }

    private Row selected() {
        return table.getSelectionModel().getSelectedItem();
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** پیشنهاد کد بعدی مشتری به شکل C-#### */
    private String nextCode() {
        int max = 0;
        for (Map<String, Object> r : Database.rows("SELECT code FROM customers WHERE code LIKE 'C-%'")) {
            String code = nz(M.str(r, "code"));
            try { max = Math.max(max, Integer.parseInt(code.substring(2).trim())); } catch (Exception ignored) {}
        }
        return "C-" + String.format("%04d", max + 1);
    }

    // ================= فرم ثبت / ویرایش =================

    private void showEditor(M.Customer existing) {
        Stage stage = new Stage();
        stage.setTitle(existing == null ? "ثبت مشتری جدید" : "ویرایش مشتری");
        GridPane g = Ui.form();
        TextField code = Ui.field("مثلاً C-1001");
        code.setText(existing != null ? nz(existing.code) : nextCode());
        TextField fullName = Ui.field("نام و نام خانوادگی");
        fullName.setText(existing != null ? nz(existing.fullName) : "");
        TextField company = Ui.field("نام شرکت");
        company.setText(existing != null ? nz(existing.company) : "");
        TextField phone = Ui.field("تلفن تماس");
        phone.setText(existing != null ? nz(existing.phone) : "");
        TextField address = Ui.field("آدرس");
        address.setText(existing != null ? nz(existing.address) : "");
        TextArea notes = new TextArea(nz(existing != null ? existing.notes : ""));
        notes.setPrefRowCount(3);

        int r = 0;
        r = Ui.row(g, r, "کد:", code);
        r = Ui.row(g, r, "نام و نام خانوادگی:", fullName);
        r = Ui.row(g, r, "شرکت:", company);
        r = Ui.row(g, r, "تلفن:", phone);
        r = Ui.row(g, r, "آدرس:", address);
        r = Ui.row(g, r, "یادداشت:", notes);

        Button save = Ui.btnPrimary("ذخیره");
        Button cancel = Ui.btn("انصراف");
        cancel.setOnAction(e -> stage.close());
        save.setOnAction(e -> {
            String nameV = fullName.getText() == null ? "" : fullName.getText().trim();
            if (nameV.isEmpty()) { Dialogs.info("وارد کردن نام و نام خانوادگی الزامی است."); return; }
            String codeV = code.getText() == null ? "" : code.getText().trim();
            if (codeV.isEmpty()) codeV = nextCode();
            try {
                long dup = Database.scalarLong("SELECT COUNT(*) FROM customers WHERE code=? AND id<>?",
                        codeV, existing == null ? -1 : existing.id);
                if (dup > 0) { Dialogs.error("کد تکراری", new RuntimeException("کد «" + codeV + "» قبلاً برای مشتری دیگری ثبت شده است.")); return; }
                if (existing == null) {
                    Database.insert(
"""
INSERT INTO customers(code,full_name,company,phone,address,notes,created_at)
                                       VALUES(?,?,?,?,?,?,?)
""",
                            codeV, nameV, company.getText().trim(), phone.getText().trim(),
                            address.getText().trim(), notes.getText(), LocalDate.now().toString());
                    AuthService.log("ثبت مشتری", "مشتری جدید: " + codeV + " - " + nameV);
                } else {
                    Database.update(
"""
UPDATE customers SET code=?, full_name=?, company=?, phone=?, address=?, notes=?
                                       WHERE id=?
""",
                            codeV, nameV, company.getText().trim(), phone.getText().trim(),
                            address.getText().trim(), notes.getText(), existing.id);
                    AuthService.log("ویرایش مشتری", "ویرایش مشتری " + codeV + " - " + nameV);
                }
                stage.close();
                refresh();
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });
        HBox btns = new HBox(8, save, cancel);
        btns.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        stage.setScene(new Scene(v, 520, 480));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    // ================= حذف =================

    private void deleteSelected() {
        Row r = selected();
        if (r == null) { Dialogs.info("ابتدا یک مشتری را از جدول انتخاب کنید."); return; }
        M.Customer c = r.c;
        long invCount = 0, jlCount = 0;
        try {
            invCount = Database.scalarLong("SELECT COUNT(*) FROM invoices WHERE customer_id=?", c.id);
            jlCount = Database.scalarLong("SELECT COUNT(*) FROM journal_lines WHERE customer_id=?", c.id);
        } catch (Exception e) { Dialogs.error(e); return; }
        if (invCount > 0 || jlCount > 0) {
            Dialogs.error("حذف مشتری امکان‌پذیر نیست", new RuntimeException(
                    "مشتری «" + nz(c.code) + " - " + nz(c.fullName) + "» دارای سوابق حسابداری است ("
                            + Fmt.fa(String.valueOf(invCount)) + " فاکتور و "
                            + Fmt.fa(String.valueOf(jlCount)) + " سطر سند حسابداری). "
                            + "برای حفظ صحت اسناد حسابداری، حذف مشتریانی که سابقه فاکتور یا سند دارند مجاز نیست."));
            return;
        }
        if (!Dialogs.confirm("آیا از حذف مشتری «" + nz(c.code) + " - " + nz(c.fullName) + "» مطمئن هستید؟")) return;
        try {
            Database.update("DELETE FROM customers WHERE id=?", c.id);
            AuthService.log("حذف مشتری", "حذف مشتری " + nz(c.code) + " - " + nz(c.fullName));
            refresh();
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }

    // ================= سوابق مشتری =================

    private static String statusLabel(String s) {
        if (s == null) return "";
        return switch (s) {
            case "active" -> "فعال";
            case "void" -> "ابطال‌شده";
            case "converted" -> "تبدیل‌شده به فاکتور";
            default -> s;
        };
    }

    private void showHistory(M.Customer c) {
        Stage stage = new Stage();
        stage.setTitle("سوابق مشتری " + nz(c.code));

        Label head = Ui.h2(nz(c.fullName) + (c.company != null && !c.company.isEmpty() ? " (" + c.company + ")" : ""));
        Label info = Ui.hint("کد: " + nz(c.code) + "   |   تلفن: " + Fmt.fa(nz(c.phone))
                + "   |   مانده حساب: " + Fmt.money(AccountingService.customerBalance(c.id)) + " تومان");

        // سوابق فاکتورها
        Label t1 = Ui.h2("سوابق خرید (فاکتورها)");
        TableView<Map<String, Object>> invoices = Ui.table();
        invoices.getColumns().addAll(
                Ui.col("شماره فاکتور", m -> nz(M.str(m, "number")), 110),
                Ui.centerCol("تاریخ", m -> Fmt.fa(nz(M.str(m, "date_j"))), 90),
                Ui.moneyCol("مبلغ کل", m -> M.lng(m, "total"), 120),
                Ui.moneyCol("مانده", m -> M.lng(m, "balance"), 120),
                Ui.centerCol("وضعیت", m -> statusLabel(M.str(m, "status")), 120));
        List<Map<String, Object>> invRows = Database.rows(
                "SELECT number, date_j, total, balance, status FROM invoices WHERE customer_id=? ORDER BY id DESC", c.id);
        invoices.setItems(FXCollections.observableArrayList(invRows));
        invoices.setPrefHeight(200);

        // سوابق سرویس کپسول‌ها
        VBox servicesBox = new VBox(8);
        List<Map<String, Object>> svcRows = Database.rows(
"""

                SELECT e.serial, es.type, es.date_j, es.cost, es.next_date_j
                FROM ext_services es JOIN extinguishers e ON e.id = es.extinguisher_id
                WHERE e.customer_id=? ORDER BY es.id DESC
""", c.id);
        if (!svcRows.isEmpty()) {
            Label t2 = Ui.h2("سوابق سرویس کپسول‌های آتش‌نشانی");
            TableView<Map<String, Object>> services = Ui.table();
            services.getColumns().addAll(
                    Ui.centerCol("سریال کپسول", m -> Fmt.fa(nz(M.str(m, "serial"))), 120),
                    Ui.col("نوع سرویس", m -> nz(M.str(m, "type")), 150),
                    Ui.centerCol("تاریخ سرویس", m -> Fmt.fa(nz(M.str(m, "date_j"))), 100),
                    Ui.moneyCol("هزینه", m -> M.lng(m, "cost"), 110),
                    Ui.centerCol("سرویس بعدی", m -> Fmt.fa(nz(M.str(m, "next_date_j"))), 100));
            services.setItems(FXCollections.observableArrayList(svcRows));
            services.setPrefHeight(150);
            servicesBox.getChildren().addAll(t2, services);
        }

        // ویرایشگر یادداشت
        Label t3 = Ui.h2("یادداشت‌ها");
        TextArea notes = new TextArea(nz(c.notes));
        notes.setPrefRowCount(3);
        Button saveNotes = Ui.btnPrimary("ذخیره یادداشت");
        saveNotes.setOnAction(e -> {
            try {
                Database.update("UPDATE customers SET notes=? WHERE id=?", notes.getText(), c.id);
                c.notes = notes.getText();
                AuthService.log("یادداشت مشتری", "به‌روزرسانی یادداشت مشتری " + nz(c.code));
                Dialogs.info("یادداشت با موفقیت ذخیره شد.");
                refresh();
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });
        HBox notesBtn = new HBox(saveNotes);
        notesBtn.setAlignment(Pos.CENTER_LEFT);

        VBox v = new VBox(10, head, info, t1, invoices, servicesBox, t3, notes, notesBtn);
        v.setPadding(new Insets(14));
        ScrollPane sp = new ScrollPane(v);
        sp.setFitToWidth(true);
        stage.setScene(new Scene(sp, 720, 680));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    // ================= خروجی اکسل =================

    private void exportExcel() {
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی اکسل مشتریان");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("فایل اکسل (*.xlsx)", "*.xlsx"));
        fc.setInitialFileName("customers.xlsx");
        File f = fc.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (f == null) return;
        try {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> r : Database.rows("SELECT id, code, full_name, company, phone, address, notes FROM customers ORDER BY id")) {
                long id = M.lng(r, "id");
                r.put("balance", AccountingService.customerBalance(id));
                r.put("purchases", Database.scalarLong(
                        "SELECT COUNT(*) FROM invoices WHERE customer_id=? AND type='sale' AND status='active'", id));
                rows.add(r);
            }
            ExportService.excel(rows,
                    new String[]{"کد", "نام و نام خانوادگی", "شرکت", "تلفن", "آدرس", "مانده حساب", "خریدها", "یادداشت"},
                    new String[]{"code", "full_name", "company", "phone", "address", "balance", "purchases", "notes"},
                    new HashSet<>(List.of("balance")), f, "customers");
            Dialogs.info("خروجی اکسل با موفقیت ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }
}
