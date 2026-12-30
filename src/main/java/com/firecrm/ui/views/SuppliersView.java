package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AccountingService;
import com.firecrm.service.AuthService;
import com.firecrm.service.ExportService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.collections.FXCollections;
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

/** مدیریت تأمین‌کنندگان: ثبت، ویرایش، سوابق خرید، حذف و خروجی اکسل */
public class SuppliersView extends VBox {

    private final TableView<SupRow> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجوی نام، کد یا تلفن تأمین‌کننده");
    private final Label summary = Ui.hint("");

    /** ردیف نمایش جدول: تأمین‌کننده + مانده بدهی ما + تعداد خرید */
    static class SupRow {
        final M.Supplier s;
        final long balance;
        final long count;
        SupRow(M.Supplier s, long balance, long count) { this.s = s; this.balance = balance; this.count = count; }
        String code() { return s.code == null ? "" : s.code; }
        String name() { return s.name == null ? "" : s.name; }
        String phone() { return s.phone == null ? "" : s.phone; }
        String address() { return s.address == null ? "" : s.address; }
        String notes() { return s.notes == null ? "" : s.notes; }
    }

    public SuppliersView() {
        getChildren().addAll(Ui.h1("تأمین‌کنندگان"), buildToolbar(), summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        search.textProperty().addListener((o, a, b) -> reload());
        reload();
    }

    public void refresh() { reload(); }

    private Node buildToolbar() {
        Button newBtn = Ui.btnPrimary("ثبت تأمین‌کننده");
        newBtn.setOnAction(e -> openEditor(null));
        Button editBtn = Ui.btn("ویرایش");
        editBtn.setOnAction(e -> openEditor(selected()));
        Button historyBtn = Ui.btn("سوابق خرید");
        historyBtn.setOnAction(e -> showHistory());
        Button delBtn = Ui.btnDanger("حذف");
        delBtn.setOnAction(e -> deleteSupplier());
        Button excelBtn = Ui.btn("خروجی Excel");
        excelBtn.setOnAction(e -> doExcel());
        Button refresh = Ui.btnGhost("به‌روزرسانی");
        refresh.setOnAction(e -> reload());

        HBox filters = Ui.toolbar(search, refresh);
        HBox actions = Ui.toolbar(newBtn, editBtn, historyBtn, delBtn, excelBtn);
        search.setPrefWidth(260);
        VBox v = new VBox(8, filters, actions);
        v.getStyleClass().add("toolbar");
        return v;
    }

    private void buildColumns() {
        table.getColumns().add(Ui.centerCol("کد", SupRow::code, 100));
        table.getColumns().add(Ui.col("نام", SupRow::name, 190));
        table.getColumns().add(Ui.centerCol("تلفن", SupRow::phone, 130));
        table.getColumns().add(Ui.col("آدرس", SupRow::address, 210));
        table.getColumns().add(Ui.moneyCol("مانده بدهی ما", r -> r.balance, 140));
        table.getColumns().add(Ui.centerCol("تعداد خرید", r -> Fmt.fa(String.valueOf(r.count)), 90));
        table.getColumns().add(Ui.col("یادداشت", SupRow::notes, 170));
    }

    public void reload() {
        String q = search.getText() == null ? "" : search.getText().trim();
        String like = "%" + q + "%";
        List<SupRow> list = new ArrayList<>();
        for (Map<String, Object> r : Database.rows(
"""

                SELECT * FROM suppliers
                WHERE (?='' OR name LIKE ? OR code LIKE ? OR phone LIKE ?)
                ORDER BY name
""", q, like, like, like)) {
            M.Supplier s = M.Supplier.from(r);
            long balance = AccountingService.supplierBalance(s.id);
            long count = Database.scalarLong("SELECT COUNT(*) FROM purchases WHERE supplier_id=?", s.id);
            list.add(new SupRow(s, balance, count));
        }
        table.setItems(FXCollections.observableArrayList(list));
        long totalDebt = list.stream().mapToLong(r -> r.balance).sum();
        summary.setText("تعداد تأمین‌کننده: " + list.size()
                + " | جمع بدهی ما به تأمین‌کنندگان: " + Fmt.money(totalDebt) + " تومان");
    }

    private SupRow selected() {
        SupRow r = table.getSelectionModel().getSelectedItem();
        if (r == null) Dialogs.info("ابتدا یک تأمین‌کننده از جدول انتخاب کنید.");
        return r;
    }

    // ================= ثبت / ویرایش =================

    private void openEditor(SupRow existing) {
        boolean edit = existing != null;
        Stage stage = new Stage();
        stage.setTitle(edit ? "ویرایش تأمین‌کننده " + existing.name() : "ثبت تأمین‌کننده جدید");

        GridPane form = Ui.form();
        TextField code = Ui.field("خودکار (S-####)");
        TextField name = Ui.field("نام تأمین‌کننده");
        TextField phone = Ui.field("تلفن");
        TextField address = Ui.field("آدرس");
        TextArea notes = new TextArea();
        notes.setPromptText("یادداشت");
        notes.setPrefRowCount(2);
        if (edit) {
            code.setText(existing.code());
            name.setText(existing.name());
            phone.setText(existing.phone());
            address.setText(existing.address());
            notes.setText(existing.notes());
        }
        int r = 0;
        r = Ui.row(form, r, "کد:", code);
        r = Ui.row(form, r, "نام:", name);
        r = Ui.row(form, r, "تلفن:", phone);
        r = Ui.row(form, r, "آدرس:", address);
        r = Ui.row(form, r, "یادداشت:", notes);

        Label err = Ui.hint("");
        Button save = Ui.btnPrimary(edit ? "ذخیره تغییرات" : "ثبت تأمین‌کننده");
        save.setOnAction(e -> {
            String nm = name.getText() == null ? "" : name.getText().trim();
            if (nm.isEmpty()) { err.setText("نام تأمین‌کننده الزامی است."); return; }
            String cd = code.getText() == null ? "" : code.getText().trim();
            if (cd.isEmpty()) cd = suggestCode();
            long dup = Database.scalarLong("SELECT COUNT(*) FROM suppliers WHERE code=? AND id<>?",
                    cd, edit ? existing.s.id : -1);
            if (dup > 0) { err.setText("کد تأمین‌کننده «" + cd + "» قبلاً استفاده شده است."); return; }
            try {
                if (edit) {
                    Database.update("UPDATE suppliers SET code=?, name=?, phone=?, address=?, notes=? WHERE id=?",
                            cd, nm, phone.getText(), address.getText(), notes.getText(), existing.s.id);
                    AuthService.log("ویرایش تأمین‌کننده", "تأمین‌کننده " + nm + " ویرایش شد");
                } else {
                    Database.insert(
"""
INSERT INTO suppliers(code,name,phone,address,notes,created_at)
                                       VALUES(?,?,?,?,?,datetime('now','localtime'))
""",
                            cd, nm, phone.getText(), address.getText(), notes.getText());
                    AuthService.log("ثبت تأمین‌کننده", "تأمین‌کننده " + nm + " با کد " + cd + " ثبت شد");
                }
                stage.close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox saveRow = new HBox(8, err, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(14, form, saveRow);
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 480, 520);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    /** پیشنهاد خودکار کد S-#### بر اساس بزرگ‌ترین کد موجود */
    private String suggestCode() {
        Object o = Database.scalar("SELECT MAX(CAST(SUBSTR(code,3) AS INTEGER)) FROM suppliers WHERE code LIKE 'S-%'");
        long max = o instanceof Number n ? n.longValue() : 0;
        return String.format("S-%04d", max + 1);
    }

    // ================= سوابق خرید =================

    private void showHistory() {
        SupRow sel = selected();
        if (sel == null) return;
        Stage stage = new Stage();
        stage.setTitle("سوابق خرید تأمین‌کننده " + sel.name());

        TableView<Map<String, Object>> tv = Ui.table();
        tv.setPrefHeight(360);
        tv.getColumns().add(Ui.centerCol("شماره", m -> M.str(m, "number"), 110));
        tv.getColumns().add(Ui.centerCol("تاریخ", m -> Fmt.fa(M.str(m, "date_j")), 100));
        tv.getColumns().add(Ui.moneyCol("جمع کل", m -> M.lng(m, "total"), 130));
        tv.getColumns().add(Ui.moneyCol("پرداخت‌شده", m -> M.lng(m, "paid"), 130));
        tv.getColumns().add(Ui.moneyCol("مانده", m -> M.lng(m, "balance"), 130));
        tv.getColumns().add(Ui.centerCol("وضعیت", m -> "void".equals(M.str(m, "status")) ? "ابطال‌شده" : "فعال", 90));
        List<Map<String, Object>> rows = Database.rows(
                "SELECT number, date_j, total, paid, balance, status FROM purchases WHERE supplier_id=? ORDER BY id DESC", sel.s.id);
        tv.setItems(FXCollections.observableArrayList(rows));
        long total = rows.stream().mapToLong(m -> M.lng(m, "total")).sum();
        long paid = rows.stream().mapToLong(m -> M.lng(m, "paid")).sum();

        VBox root = new VBox(12,
                Ui.hint("مانده بدهی ما به «" + sel.name() + "»: " + Fmt.moneyT(sel.balance)),
                tv,
                Ui.hint("جمع کل خریدها: " + Fmt.moneyT(total) + " | جمع پرداخت‌شده: " + Fmt.moneyT(paid)));
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 760, 520);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    // ================= حذف =================

    private void deleteSupplier() {
        SupRow sel = selected();
        if (sel == null) return;
        long purchases = Database.scalarLong("SELECT COUNT(*) FROM purchases WHERE supplier_id=?", sel.s.id);
        long journal = Database.scalarLong("SELECT COUNT(*) FROM journal_lines WHERE supplier_id=?", sel.s.id);
        if (purchases > 0 || journal > 0) {
            Dialogs.error("حذف تأمین‌کننده امکان‌پذیر نیست", new RuntimeException(
                    "تأمین‌کننده «" + sel.name() + "» دارای سابقه است و حذف آن مجاز نیست.\n"
                    + "تعداد فاکتور خرید: " + purchases + "\n"
                    + "تعداد سطرهای سند حسابداری مرتبط: " + journal + "\n"
                    + "برای حفظ صحت حسابداری، تأمین‌کننده دارای سابقه حذف نمی‌شود."));
            return;
        }
        if (!Dialogs.confirm("تأمین‌کننده «" + sel.name() + "» حذف شود؟")) return;
        try {
            Database.update("DELETE FROM suppliers WHERE id=?", sel.s.id);
            AuthService.log("حذف تأمین‌کننده", "تأمین‌کننده " + sel.name() + " حذف شد");
            reload();
        } catch (Exception ex) { Dialogs.error(ex); }
    }

    // ================= خروجی اکسل =================

    private void doExcel() {
        List<SupRow> list = table.getItems();
        if (list == null || list.isEmpty()) { Dialogs.info("داده‌ای برای خروجی اکسل وجود ندارد."); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی اکسل");
        fc.setInitialFileName("suppliers-" + Jalali.today().replace('/', '-') + ".xlsx");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File f = fc.showSaveDialog(getScene() != null && getScene().getWindow() != null
                ? getScene().getWindow() : null);
        if (f == null) return;
        try {
            String[] headers = {"کد", "نام", "تلفن", "آدرس", "مانده بدهی ما", "تعداد خرید", "یادداشت"};
            String[][] data = new String[list.size()][headers.length];
            for (int i = 0; i < list.size(); i++) {
                SupRow r = list.get(i);
                data[i] = new String[]{r.code(), r.name(), r.phone(), r.address(),
                        Fmt.money(r.balance), String.valueOf(r.count), r.notes()};
            }
            ExportService.excel(data, headers, f, "تأمین‌کنندگان");
            Dialogs.info("خروجی اکسل ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) { Dialogs.error(ex); }
    }
}
