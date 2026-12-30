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
import javafx.collections.ObservableList;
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

/** ماژول کپسول آتش‌نشانی: ثبت کپسول، سرویس و شارژ، یادآور موعد سرویس و خروجی اکسل */
public class ExtinguisherView extends VBox {

    private static final String[] TYPES = {"پودر و گاز (ABC)", "CO2", "فوم (AFF)", "آب و گاز", "هالوژنه", "کلاس K آشپزخانه"};
    private static final String[] STATUSES = {"فعال", "نیاز به سرویس", "در تعمیر", "منقضی"};

    private final TableView<M.Extinguisher> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجوی سریال، مشتری یا نوع کپسول");
    private final ComboBox<String> statusFilter =
            new ComboBox<>(FXCollections.observableArrayList("همه", "فعال", "نیاز به سرویس", "در تعمیر", "منقضی"));
    private final Spinner<Integer> days = new Spinner<>(1, 365, 30);
    private final Label summary = Ui.hint("");

    public ExtinguisherView() {
        getChildren().addAll(Ui.h1("کپسول‌های آتش‌نشانی"), buildToolbar(), summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        statusFilter.getSelectionModel().selectFirst();
        days.setEditable(true);
        search.textProperty().addListener((o, a, b) -> reload());
        statusFilter.setOnAction(e -> reload());
        days.valueProperty().addListener((o, a, b) -> table.refresh());
        table.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(M.Extinguisher e, boolean empty) {
                super.updateItem(e, empty);
                if (empty || e == null) { setStyle(""); return; }
                try {
                    LocalDate next = LocalDate.parse(e.nextServiceDateG);
                    LocalDate limit = LocalDate.now().plusDays(days.getValue());
                    if (!next.isAfter(limit)) setStyle("-fx-text-fill:#A32B2B;");
                    else setStyle("");
                } catch (Exception ex) { setStyle(""); }
            }
        });
        reload();
    }

    public void refresh() { reload(); }

    private Node buildToolbar() {
        Button newBtn = Ui.btnPrimary("ثبت کپسول");
        newBtn.setOnAction(e -> openEditor(null));
        Button editBtn = Ui.btn("ویرایش");
        editBtn.setOnAction(e -> openEditor(selected()));
        Button serviceBtn = Ui.btn("ثبت سرویس/شارژ");
        serviceBtn.setOnAction(e -> registerService());
        Button historyBtn = Ui.btn("سوابق سرویس");
        historyBtn.setOnAction(e -> showServiceHistory());
        Button delBtn = Ui.btnDanger("حذف");
        delBtn.setOnAction(e -> deleteExtinguisher());
        Button excelBtn = Ui.btn("خروجی Excel");
        excelBtn.setOnAction(e -> doExcel());
        Button refresh = Ui.btnGhost("به‌روزرسانی");
        refresh.setOnAction(e -> reload());

        HBox filters = Ui.toolbar(search, statusFilter,
                new Label("یادآور سرویس (روز):"), days, refresh);
        HBox actions = Ui.toolbar(newBtn, editBtn, serviceBtn, historyBtn, delBtn, excelBtn);
        search.setPrefWidth(240);
        statusFilter.setPrefWidth(130);
        days.setPrefWidth(80);
        VBox v = new VBox(8, filters, actions);
        v.getStyleClass().add("toolbar");
        return v;
    }

    private void buildColumns() {
        table.getColumns().add(Ui.centerCol("شماره سریال", e -> e.serial, 130));
        table.getColumns().add(Ui.col("نوع", e -> e.type == null ? "" : e.type, 140));
        table.getColumns().add(Ui.centerCol("ظرفیت", e -> e.capacity == null ? "" : e.capacity, 100));
        table.getColumns().add(Ui.centerCol("وزن", e -> e.weight == null ? "" : e.weight, 90));
        table.getColumns().add(Ui.centerCol("تاریخ تولید", e -> e.manufactureDateJ == null ? "" : Fmt.fa(e.manufactureDateJ), 100));
        table.getColumns().add(Ui.centerCol("تاریخ شارژ", e -> e.chargeDateJ == null ? "" : Fmt.fa(e.chargeDateJ), 100));
        table.getColumns().add(Ui.centerCol("موعد سرویس بعدی", e -> e.nextServiceDateJ == null ? "" : Fmt.fa(e.nextServiceDateJ), 110));
        table.getColumns().add(Ui.centerCol("وضعیت", e -> e.status == null ? "" : e.status, 100));
        table.getColumns().add(Ui.col("مشتری", e -> e.customerName == null ? "بدون مشتری" : e.customerName, 170));
        table.getColumns().add(Ui.col("محل استقرار", e -> e.location == null ? "" : e.location, 140));
    }

    public void reload() {
        String q = search.getText() == null ? "" : search.getText().trim();
        String like = "%" + q + "%";
        String status = statusFilter.getValue() == null || "همه".equals(statusFilter.getValue())
                ? null : statusFilter.getValue();
        List<M.Extinguisher> list = new ArrayList<>();
        for (Map<String, Object> r : Database.rows(
"""

                SELECT e.*, c.full_name AS customer_name FROM extinguishers e
                LEFT JOIN customers c ON c.id=e.customer_id
                WHERE (?='' OR e.serial LIKE ? OR e.type LIKE ? OR c.full_name LIKE ?)
                  AND (? IS NULL OR e.status=?)
                ORDER BY e.id DESC
""", q, like, like, like, status, status)) {
            list.add(M.Extinguisher.from(r));
        }
        table.setItems(FXCollections.observableArrayList(list));
        long due = list.stream().filter(this::isDueSoon).count();
        summary.setText("تعداد کپسول: " + list.size()
                + " | موعد سرویس گذشته یا نزدیک تا " + days.getValue() + " روز آینده: " + due + " مورد");
    }

    private boolean isDueSoon(M.Extinguisher e) {
        try {
            LocalDate next = LocalDate.parse(e.nextServiceDateG);
            return !next.isAfter(LocalDate.now().plusDays(days.getValue()));
        } catch (Exception ex) { return false; }
    }

    private M.Extinguisher selected() {
        M.Extinguisher e = table.getSelectionModel().getSelectedItem();
        if (e == null) Dialogs.info("ابتدا یک کپسول از جدول انتخاب کنید.");
        return e;
    }

    private String userName() { return AuthService.current != null ? AuthService.current.username : "system"; }

    // ================= ثبت / ویرایش کپسول =================

    private void openEditor(M.Extinguisher editing) {
        boolean edit = editing != null;
        Stage stage = new Stage();
        stage.setTitle(edit ? "ویرایش کپسول " + editing.serial : "ثبت کپسول جدید");

        GridPane form = Ui.form();
        TextField serial = Ui.field("شماره سریال یکتا (مثال: EX-2024-001)");
        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList(TYPES));
        type.setMaxWidth(280);
        TextField capacity = Ui.field("ظرفیت (مثال: 6 کیلوگرم)");
        TextField weight = Ui.field("وزن (مثال: 14 کیلوگرم)");
        JDateField manufacture = new JDateField(edit && editing.manufactureDateJ != null ? editing.manufactureDateJ : null);
        JDateField charge = new JDateField(edit && editing.chargeDateJ != null ? editing.chargeDateJ : Jalali.today());
        JDateField nextService = new JDateField(edit && editing.nextServiceDateJ != null
                ? editing.nextServiceDateJ
                : Jalali.toJalaliStr(Jalali.parse(Jalali.today()).plusYears(1)));
        // پیش‌فرض خودکار: شارژ + یک سال (کاربر می‌تواند ویرایش کند)
        ((TextField) charge.getChildren().get(0)).textProperty().addListener((o, a, b) -> {
            LocalDate g = Jalali.parse(charge.getText());
            if (g != null) nextService.setText(Jalali.toJalaliStr(g.plusYears(1)));
        });
        ComboBox<String> status = new ComboBox<>(FXCollections.observableArrayList(STATUSES));
        status.setMaxWidth(280);
        status.getSelectionModel().selectFirst();

        ComboBox<M.Customer> customer = new ComboBox<>();
        customer.setMaxWidth(280);
        List<M.Customer> allCustomers = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM customers ORDER BY full_name")) allCustomers.add(M.Customer.from(r));
        ObservableList<M.Customer> custItems = FXCollections.observableArrayList();
        custItems.add(null); // «بدون مشتری»
        custItems.addAll(allCustomers);
        customer.setItems(custItems);
        customer.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Customer c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty ? null : (c == null ? "بدون مشتری" : c.display()));
            }
        });
        customer.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Customer c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty ? null : (c == null ? "بدون مشتری" : c.display()));
            }
        });
        customer.getSelectionModel().selectFirst();

        TextField location = Ui.field("محل استقرار");
        TextArea notes = new TextArea();
        notes.setPromptText("یادداشت");
        notes.setPrefRowCount(2);

        if (edit) {
            serial.setText(editing.serial);
            type.getSelectionModel().select(editing.type);
            capacity.setText(editing.capacity == null ? "" : editing.capacity);
            weight.setText(editing.weight == null ? "" : editing.weight);
            status.getSelectionModel().select(editing.status);
            location.setText(editing.location == null ? "" : editing.location);
            notes.setText(editing.notes == null ? "" : editing.notes);
            for (M.Customer c : allCustomers) {
                if (c.id == editing.customerId) { customer.getSelectionModel().select(c); break; }
            }
        }

        int r = 0;
        r = Ui.row(form, r, "شماره سریال:", serial);
        r = Ui.row(form, r, "نوع:", type);
        r = Ui.row(form, r, "ظرفیت:", capacity);
        r = Ui.row(form, r, "وزن:", weight);
        r = Ui.row(form, r, "تاریخ تولید:", manufacture);
        r = Ui.row(form, r, "تاریخ شارژ:", charge);
        r = Ui.row(form, r, "موعد سرویس بعدی:", nextService);
        r = Ui.row(form, r, "وضعیت:", status);
        r = Ui.row(form, r, "مشتری:", customer);
        r = Ui.row(form, r, "محل استقرار:", location);
        r = Ui.row(form, r, "یادداشت:", notes);

        Label err = Ui.hint("");
        Button save = Ui.btnPrimary(edit ? "ذخیره تغییرات" : "ثبت کپسول");
        save.setOnAction(e -> {
            String sr = serial.getText() == null ? "" : serial.getText().trim();
            if (sr.isEmpty()) { err.setText("شماره سریال الزامی است."); return; }
            long dup = Database.scalarLong("SELECT COUNT(*) FROM extinguishers WHERE serial=? AND id<>?",
                    sr, edit ? editing.id : -1);
            if (dup > 0) { err.setText("شماره سریال «" + sr + "» قبلاً ثبت شده است و باید یکتا باشد."); return; }
            String tp = type.getValue();
            if (tp == null) { err.setText("نوع کپسول را انتخاب کنید."); return; }
            String nextJ = nextService.getText();
            LocalDate nextG = Jalali.parse(nextJ);
            if (nextG == null) { err.setText("موعد سرویس بعدی را به‌صورت 1403/05/12 وارد کنید."); return; }
            String st = status.getValue();
            if (st == null) { err.setText("وضعیت کپسول را انتخاب کنید."); return; }
            M.Customer cust = customer.getSelectionModel().getSelectedItem();
            Long custId = cust != null ? Long.valueOf(cust.id) : null;
            String chargeJ = charge.getText();
            String manJ = manufacture.getText();
            try {
                Database.begin();
                try {
                    if (edit) {
                        Database.update(
"""
UPDATE extinguishers SET serial=?, type=?, capacity=?, weight=?,
                                manufacture_date_j=?, charge_date_j=?, next_service_date_j=?, next_service_date_g=?,
                                status=?, customer_id=?, location=?, notes=? WHERE id=?
""",
                                sr, tp, capacity.getText(), weight.getText(), manJ, chargeJ,
                                nextJ, nextG.toString(), st,
                                custId, location.getText(), notes.getText(), editing.id);
                        AuthService.log("ویرایش کپسول", "کپسول " + sr + " ویرایش شد");
                    } else {
                        Database.insert(
"""
INSERT INTO extinguishers(serial,type,capacity,weight,manufacture_date_j,
                                charge_date_j,next_service_date_j,next_service_date_g,status,customer_id,location,notes,created_at)
                                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,datetime('now','localtime'))
""",
                                sr, tp, capacity.getText(), weight.getText(), manJ, chargeJ,
                                nextJ, nextG.toString(), st,
                                custId, location.getText(), notes.getText());
                        AuthService.log("ثبت کپسول", "کپسول " + sr + " از نوع " + tp + " ثبت شد");
                    }
                    Database.commit();
                } catch (Exception ex) {
                    Database.rollback();
                    throw ex;
                }
                stage.close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox saveRow = new HBox(8, err, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(14, form, saveRow);
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 560, 660);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    // ================= ثبت سرویس / شارژ =================

    private void registerService() {
        M.Extinguisher sel = selected();
        if (sel == null) return;
        Stage stage = new Stage();
        stage.setTitle("ثبت سرویس/شارژ کپسول " + sel.serial);

        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList("شارژ", "تعمیر", "تست و بازرسی"));
        type.setMaxWidth(280);
        type.getSelectionModel().selectFirst();
        JDateField date = new JDateField(Jalali.today());
        TextField cost = Ui.moneyField("هزینه سرویس (تومان)");
        cost.setText("0");
        JDateField nextDate = new JDateField(Jalali.toJalaliStr(Jalali.parse(Jalali.today()).plusYears(1)));
        TextField note = Ui.field("توضیح");
        CheckBox postCheck = new CheckBox("ثبت هزینه سرویس در حسابداری (درآمد)");

        ComboBox<M.Account> accCombo = accountCombo();
        HBox accBox = new HBox(8, new Label("حساب دریافت:"), accCombo);
        accBox.setAlignment(Pos.CENTER_RIGHT);
        accBox.setVisible(false);
        accBox.setManaged(false);
        postCheck.setOnAction(e -> {
            accBox.setVisible(postCheck.isSelected());
            accBox.setManaged(postCheck.isSelected());
        });

        GridPane form = Ui.form();
        int r = 0;
        r = Ui.row(form, r, "نوع سرویس:", type);
        r = Ui.row(form, r, "تاریخ:", date);
        r = Ui.row(form, r, "هزینه:", cost);
        r = Ui.row(form, r, "موعد سرویس بعدی:", nextDate);
        r = Ui.row(form, r, "توضیح:", note);
        r = Ui.row(form, r, "حسابداری:", postCheck);
        form.add(accBox, 1, r++);

        Label err = Ui.hint("");
        Button save = Ui.btnPrimary("ثبت سرویس");
        save.setOnAction(e -> {
            String tp = type.getValue();
            String dateJ = date.getText();
            if (dateJ == null || dateJ.isBlank() || Jalali.parse(dateJ) == null) { err.setText("تاریخ سرویس را وارد کنید."); return; }
            LocalDate dateG = Jalali.parse(dateJ);
            String nextJ = nextDate.getText();
            LocalDate nextG = Jalali.parse(nextJ);
            if (nextG == null) { err.setText("موعد سرویس بعدی را به‌صورت 1403/05/12 وارد کنید."); return; }
            long cst = Ui.moneyValue(cost);
            M.Account acc = null;
            if (postCheck.isSelected() && cst > 0) {
                acc = accCombo.getValue();
                if (acc == null) { err.setText("حساب دریافت هزینه را انتخاب کنید."); return; }
            }
            String user = userName();
            try {
                Database.begin();
                try {
                    long sid = Database.insert(
"""
INSERT INTO ext_services(extinguisher_id,type,date_j,date_g,cost,
                                       next_date_j,next_date_g,note,created_by) VALUES(?,?,?,?,?,?,?,?,?)
""",
                            sel.id, tp, dateJ, dateG.toString(), cst, nextJ, nextG.toString(),
                            note.getText(), user);
                    if ("شارژ".equals(tp)) {
                        Database.update(
"""
UPDATE extinguishers SET charge_date_j=?, next_service_date_j=?,
                                           next_service_date_g=?, status='فعال' WHERE id=?
""",
                                dateJ, nextJ, nextG.toString(), sel.id);
                    } else {
                        Database.update(
"""
UPDATE extinguishers SET next_service_date_j=?,
                                           next_service_date_g=?, status='فعال' WHERE id=?
""",
                                nextJ, nextG.toString(), sel.id);
                    }
                    if (acc != null && cst > 0) {
                        long otherIncome = AccountingService.accountId(AccountingService.OTHER_INCOME);
                        AccountingService.post(dateG.toString(), dateJ,
                                "درآمد خدمات سرویس کپسول " + sel.serial, "ext_service", sid,
                                List.of(new AccountingService.Line(acc.id, cst, 0),
                                        new AccountingService.Line(otherIncome, 0, cst)),
                                user);
                    }
                    AuthService.log("ثبت سرویس کپسول",
                            "سرویس " + tp + " برای کپسول " + sel.serial + " به هزینه " + cst + " تومان ثبت شد");
                    Database.commit();
                } catch (Exception ex) {
                    Database.rollback();
                    throw ex;
                }
                Dialogs.info("سرویس " + tp + " کپسول " + sel.serial + " ثبت شد و موعد سرویس بعدی به "
                        + Fmt.fa(nextJ) + " به‌روزرسانی گردید.");
                stage.close();
                reload();
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        HBox saveRow = new HBox(8, err, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(14, form, saveRow);
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 520, 560);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    private ComboBox<M.Account> accountCombo() {
        ComboBox<M.Account> combo = new ComboBox<>();
        List<M.Account> cashAccounts = AccountingService.cashAccounts();
        combo.setItems(FXCollections.observableArrayList(cashAccounts));
        combo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? null : a.code + " - " + a.name);
            }
        });
        combo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Account a, boolean empty) {
                super.updateItem(a, empty);
                setText(empty || a == null ? "حساب نقدی" : a.code + " - " + a.name);
            }
        });
        if (!cashAccounts.isEmpty()) combo.getSelectionModel().selectFirst();
        return combo;
    }

    // ================= سوابق سرویس =================

    private void showServiceHistory() {
        M.Extinguisher sel = selected();
        if (sel == null) return;
        Stage stage = new Stage();
        stage.setTitle("سوابق سرویس کپسول " + sel.serial);

        TableView<Map<String, Object>> tv = Ui.table();
        tv.setPrefHeight(320);
        tv.getColumns().add(Ui.centerCol("تاریخ", m -> Fmt.fa(M.str(m, "date_j")), 100));
        tv.getColumns().add(Ui.centerCol("نوع", m -> M.str(m, "type"), 110));
        tv.getColumns().add(Ui.moneyCol("هزینه", m -> M.lng(m, "cost"), 130));
        tv.getColumns().add(Ui.centerCol("موعد بعدی", m -> Fmt.fa(M.str(m, "next_date_j")), 100));
        tv.getColumns().add(Ui.col("توضیح", m -> M.str(m, "note") == null ? "" : M.str(m, "note"), 220));
        tv.getColumns().add(Ui.centerCol("ثبت‌کننده", m -> M.str(m, "created_by"), 100));
        List<Map<String, Object>> rows = Database.rows(
                "SELECT * FROM ext_services WHERE extinguisher_id=? ORDER BY id DESC", sel.id);
        tv.setItems(FXCollections.observableArrayList(rows));
        long totalCost = rows.stream().mapToLong(m -> M.lng(m, "cost")).sum();

        VBox root = new VBox(12, tv, Ui.hint("تعداد سرویس‌ها: " + rows.size()
                + " | جمع هزینه سرویس‌ها: " + Fmt.moneyT(totalCost)));
        root.setPadding(new javafx.geometry.Insets(14));
        Scene scene = new Scene(root, 780, 480);
        scene.getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.setScene(scene);
        stage.showAndWait();
    }

    // ================= حذف =================

    private void deleteExtinguisher() {
        M.Extinguisher sel = selected();
        if (sel == null) return;
        long services = Database.scalarLong("SELECT COUNT(*) FROM ext_services WHERE extinguisher_id=?", sel.id);
        if (services > 0) {
            Dialogs.error("حذف کپسول امکان‌پذیر نیست", new RuntimeException(
                    "کپسول «" + sel.serial + "» دارای " + services + " رکورد سرویس/شارژ ثبت‌شده است.\n"
                    + "برای حفظ تاریخچه سرویس و گزارش‌های آتش‌نشانی، کپسول دارای سابقه سرویس حذف نمی‌شود.\n"
                    + "در صورت نیاز می‌توانید وضعیت کپسول را به «منقضی» تغییر دهید."));
            return;
        }
        if (!Dialogs.confirm("کپسول «" + sel.serial + "» حذف شود؟")) return;
        try {
            Database.update("DELETE FROM extinguishers WHERE id=?", sel.id);
            AuthService.log("حذف کپسول", "کپسول " + sel.serial + " حذف شد");
            reload();
        } catch (Exception ex) { Dialogs.error(ex); }
    }

    // ================= خروجی اکسل =================

    private void doExcel() {
        List<M.Extinguisher> list = table.getItems();
        if (list == null || list.isEmpty()) { Dialogs.info("داده‌ای برای خروجی اکسل وجود ندارد."); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی اکسل");
        fc.setInitialFileName("extinguishers-" + Jalali.today().replace('/', '-') + ".xlsx");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File f = fc.showSaveDialog(getScene() != null && getScene().getWindow() != null
                ? getScene().getWindow() : null);
        if (f == null) return;
        try {
            String[] headers = {"شماره سریال", "نوع", "ظرفیت", "وزن", "تاریخ تولید", "تاریخ شارژ",
                    "موعد سرویس بعدی", "وضعیت", "مشتری", "محل استقرار"};
            String[][] data = new String[list.size()][headers.length];
            for (int i = 0; i < list.size(); i++) {
                M.Extinguisher e = list.get(i);
                data[i] = new String[]{e.serial, e.type == null ? "" : e.type,
                        e.capacity == null ? "" : e.capacity, e.weight == null ? "" : e.weight,
                        e.manufactureDateJ == null ? "" : e.manufactureDateJ,
                        e.chargeDateJ == null ? "" : e.chargeDateJ,
                        e.nextServiceDateJ == null ? "" : e.nextServiceDateJ,
                        e.status == null ? "" : e.status,
                        e.customerName == null ? "" : e.customerName,
                        e.location == null ? "" : e.location};
            }
            ExportService.excel(data, headers, f, "کپسول‌های آتش‌نشانی");
            Dialogs.info("خروجی اکسل ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception ex) { Dialogs.error(ex); }
    }
}
