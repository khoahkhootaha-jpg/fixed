package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AuthService;
import com.firecrm.service.BackupService;
import com.firecrm.service.InvoiceService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * نمای تنظیمات: اطلاعات فروشگاه، مالیات و عوارض، پیش‌شماره اسناد، مدیریت کاربران (مدیر),
 * پشتیبان‌گیری و بازیابی، تاریخچه فعالیت کاربران.
 */
public class SettingsView extends VBox {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy/MM/dd  HH:mm");

    private final TextField storeName = Ui.field("نام فروشگاه");
    private final TextField storePhone = Ui.field("تلفن فروشگاه");
    private final TextField storeAddress = Ui.field("آدرس فروشگاه");
    private final TextField storeEconomicCode = Ui.field("کد اقتصادی");

    private final CheckBox taxEnabled = new CheckBox("فعال‌سازی محاسبه مالیات");
    private final TextField taxRate = Ui.field("درصد مالیات (۰ تا ۱۰۰)");

    private final TextField invoicePrefix = Ui.field("پیش‌شماره فاکتور فروش");
    private final TextField proformaPrefix = Ui.field("پیش‌شماره پیش‌فاکتور");
    private final TextField purchasePrefix = Ui.field("پیش‌شماره فاکتور خرید");

    private final TableView<M.User> usersTable = Ui.table();
    private final TableView<File> backupsTable = Ui.table();
    private final TableView<Map<String, Object>> activityTable = Ui.table();
    private final Label backupPath = Ui.hint("");

    public SettingsView() {
        getStyleClass().add("page");
        setSpacing(12);

        VBox body = new VBox(14);
        body.getStyleClass().add("page");

        body.getChildren().add(header());
        body.getChildren().add(section("اطلاعات فروشگاه", storeSection()));
        body.getChildren().add(section("مالیات و عوارض", taxSection()));
        body.getChildren().add(section("پیش‌شماره اسناد", prefixSection()));
        body.getChildren().add(section("مدیریت کاربران", usersSection()));
        body.getChildren().add(section("پشتیبان‌گیری و بازیابی", backupSection()));
        body.getChildren().add(section("تاریخچه فعالیت کاربران", activitySection()));

        ScrollPane sp = new ScrollPane(body);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(sp, Priority.ALWAYS);
        getChildren().add(sp);

        refreshUsers();
        refreshBackups();
        refreshActivity();
    }

    /** سربرگ با لوگوی فروشگاه (فقط در همین نما نمایش داده می‌شود) */
    private Node header() {
        Label title = Ui.h1("تنظیمات");
        try (InputStream is = getClass().getResourceAsStream("/img/logo.png")) {
            if (is != null) {
                ImageView logo = new ImageView(new Image(is, 48, 48, true, true));
                HBox h = new HBox(12, logo, title);
                h.setAlignment(Pos.CENTER_RIGHT);
                return h;
            }
        } catch (Exception ignored) {}
        return title;
    }

    /** کادر بخش با عنوان سرمه‌ای */
    private VBox section(String title, Node... content) {
        VBox v = new VBox(10, Ui.h2(title));
        v.getChildren().addAll(content);
        v.getStyleClass().add("stat-card");
        v.setPadding(new Insets(12));
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    private static void saveSetting(String key, String value) {
        Database.update("INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)", key, value);
    }

    // ================= 1) اطلاعات فروشگاه =================

    private Node storeSection() {
        storeName.setText(InvoiceService.setting("store_name", ""));
        storePhone.setText(InvoiceService.setting("store_phone", ""));
        storeAddress.setText(InvoiceService.setting("store_address", ""));
        storeEconomicCode.setText(InvoiceService.setting("store_economic_code", ""));

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "نام فروشگاه:", storeName);
        r = Ui.row(g, r, "تلفن:", storePhone);
        r = Ui.row(g, r, "آدرس:", storeAddress);
        r = Ui.row(g, r, "کد اقتصادی:", storeEconomicCode);

        Button save = Ui.btnPrimary("ذخیره");
        save.setOnAction(e -> {
            try {
                if (storeName.getText() == null || storeName.getText().isBlank())
                    throw new RuntimeException("نام فروشگاه نمی‌تواند خالی باشد.");
                saveSetting("store_name", storeName.getText().trim());
                saveSetting("store_phone", storePhone.getText().trim());
                saveSetting("store_address", storeAddress.getText().trim());
                saveSetting("store_economic_code", storeEconomicCode.getText().trim());
                AuthService.log("تنظیمات", "اطلاعات فروشگاه به‌روزرسانی شد");
                Dialogs.info("اطلاعات فروشگاه ذخیره شد.");
            } catch (Exception ex) {
                Dialogs.error("خطا در ذخیره اطلاعات فروشگاه", ex);
            }
        });

        Label note = Ui.hint("نماد فروشگاه از فایل img/logo.png خوانده می‌شود و فقط در سربرگ نمایش داده می‌شود.");
        VBox v = new VBox(10, g, save, note);
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    // ================= 2) مالیات و عوارض =================

    private Node taxSection() {
        taxEnabled.setSelected("1".equals(InvoiceService.setting("tax_enabled", "1")));
        taxRate.setText(InvoiceService.setting("tax_rate", "10"));

        Button save = Ui.btnPrimary("ذخیره تنظیمات مالیاتی");
        save.setOnAction(e -> {
            try {
                String rate = Fmt.latin(taxRate.getText());
                if (rate == null || rate.isBlank())
                    throw new RuntimeException("درصد مالیات نمی‌تواند خالی باشد.");
                long v;
                try {
                    v = Long.parseLong(rate.trim());
                } catch (NumberFormatException ex) {
                    throw new RuntimeException("درصد مالیات باید عدد صحیح باشد.");
                }
                if (v < 0 || v > 100)
                    throw new RuntimeException("درصد مالیات باید بین ۰ تا ۱۰۰ باشد.");
                saveSetting("tax_enabled", taxEnabled.isSelected() ? "1" : "0");
                saveSetting("tax_rate", String.valueOf(v));
                AuthService.log("تنظیمات", "تنظیمات مالیاتی ذخیره شد (فعال: "
                        + taxEnabled.isSelected() + "، نرخ: " + v + "٪)");
                Dialogs.info("تنظیمات مالیاتی ذخیره شد.");
            } catch (Exception ex) {
                Dialogs.error("خطا در ذخیره تنظیمات مالیاتی", ex);
            }
        });

        GridPane taxGrid = Ui.form();
        int tr = 0;
        tr = Ui.row(taxGrid, tr, "وضعیت:", taxEnabled);
        tr = Ui.row(taxGrid, tr, "درصد مالیات:", taxRate);
        VBox v = new VBox(10, taxGrid, save);
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    // ================= 3) پیش‌شماره اسناد =================

    private Node prefixSection() {
        invoicePrefix.setText(InvoiceService.setting("invoice_prefix", "FS"));
        proformaPrefix.setText(InvoiceService.setting("proforma_prefix", "PF"));
        purchasePrefix.setText(InvoiceService.setting("purchase_prefix", "PO"));

        Button save = Ui.btnPrimary("ذخیره پیش‌شماره‌ها");
        save.setOnAction(e -> {
            try {
                String inv = prefixValue(invoicePrefix, "فاکتور فروش");
                String pro = prefixValue(proformaPrefix, "پیش‌فاکتور");
                String pur = prefixValue(purchasePrefix, "فاکتور خرید");
                saveSetting("invoice_prefix", inv);
                saveSetting("proforma_prefix", pro);
                saveSetting("purchase_prefix", pur);
                AuthService.log("تنظیمات", "پیش‌شماره اسناد ذخیره شد: " + inv + " / " + pro + " / " + pur);
                Dialogs.info("پیش‌شماره اسناد ذخیره شد.");
            } catch (Exception ex) {
                Dialogs.error("خطا در ذخیره پیش‌شماره‌ها", ex);
            }
        });

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "فاکتور فروش:", invoicePrefix);
        r = Ui.row(g, r, "پیش‌فاکتور:", proformaPrefix);
        r = Ui.row(g, r, "فاکتور خرید:", purchasePrefix);

        VBox v = new VBox(10, g, save, Ui.hint("پیش‌شماره حروفی است که در ابتدای شماره اسناد درج می‌شود، مثل FS-101."));
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    private static String prefixValue(TextField t, String title) {
        String s = t.getText() == null ? "" : t.getText().trim();
        if (s.isEmpty()) throw new RuntimeException("پیش‌شماره " + title + " نمی‌تواند خالی باشد.");
        return s;
    }

    // ================= 4) مدیریت کاربران =================

    private Node usersSection() {
        usersTable.getColumns().addAll(
                Ui.col("نام کاربری", u -> u.username, 140),
                Ui.col("نام کامل", u -> u.fullName == null ? "" : u.fullName, 190),
                Ui.centerCol("نقش", u -> u.isAdmin() ? "مدیر" : "کارمند", 100),
                Ui.centerCol("وضعیت", u -> u.active == 1 ? "فعال" : "غیرفعال", 100));
        VBox.setVgrow(usersTable, Priority.ALWAYS);
        usersTable.setPrefHeight(260);

        boolean admin = AuthService.isAdmin();

        Button add = Ui.btnPrimary("افزودن کاربر");
        add.setOnAction(e -> showAddUserDialog());

        Button changePass = Ui.btn("تغییر رمز");
        changePass.setOnAction(e -> showChangePasswordDialog());

        Button toggle = Ui.btn("فعال/غیرفعال‌سازی");
        toggle.setOnAction(e -> toggleActive());

        HBox buttons = new HBox(8, add, changePass, toggle);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox v = new VBox(10, buttons, usersTable);
        v.setAlignment(Pos.TOP_RIGHT);

        if (!admin) {
            v.getChildren().add(0, Ui.hint("مدیریت کاربران فقط برای مدیر سیستم مجاز است. برای استفاده، با حساب مدیر وارد شوید."));
            add.setDisable(true);
            changePass.setDisable(true);
            toggle.setDisable(true);
            usersTable.setDisable(true);
        }
        return v;
    }

    private void refreshUsers() {
        try {
            usersTable.setItems(FXCollections.observableArrayList(AuthService.users()));
        } catch (Exception ex) {
            Dialogs.error("خطا در بارگذاری کاربران", ex);
        }
    }

    private void showAddUserDialog() {
        try {
            AuthService.requireAdmin();
        } catch (Exception ex) {
            Dialogs.error("خطا", ex);
            return;
        }
        TextField username = Ui.field("نام کاربری");
        PasswordField pass = new PasswordField();
        pass.setPromptText("رمز عبور");
        pass.setMaxWidth(280);
        TextField fullName = Ui.field("نام کامل");
        ComboBox<String> role = new ComboBox<>(FXCollections.observableArrayList("کارمند", "مدیر"));
        role.getSelectionModel().selectFirst();
        role.setPrefWidth(280);

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "نام کاربری:", username);
        r = Ui.row(g, r, "رمز عبور:", pass);
        r = Ui.row(g, r, "نام کامل:", fullName);
        r = Ui.row(g, r, "نقش:", role);

        Button save = Ui.btnPrimary("ثبت کاربر");
        Button cancel = Ui.btnGhost("انصراف");
        cancel.setOnAction(e -> ((Stage) cancel.getScene().getWindow()).close());
        save.setOnAction(e -> {
            try {
                AuthService.requireAdmin();
                String u = username.getText() == null ? "" : username.getText().trim();
                String p = pass.getText() == null ? "" : pass.getText();
                String f = fullName.getText() == null ? "" : fullName.getText().trim();
                if (u.isEmpty()) throw new RuntimeException("نام کاربری نمی‌تواند خالی باشد.");
                if (p.length() < 4) throw new RuntimeException("رمز عبور باید حداقل ۴ کاراکتر باشد.");
                if (f.isEmpty()) throw new RuntimeException("نام کامل نمی‌تواند خالی باشد.");
                AuthService.addUser(u, p, f, "مدیر".equals(role.getValue()) ? "admin" : "employee");
                refreshUsers();
                Dialogs.info("کاربر با موفقیت ثبت شد.");
                ((Stage) save.getScene().getWindow()).close();
            } catch (Exception ex) {
                Dialogs.error("خطا در ثبت کاربر", ex);
            }
        });

        HBox actions = new HBox(8, cancel, save);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(14, Ui.h2("افزودن کاربر جدید"), g, actions);
        v.getStyleClass().add("page");
        v.setPadding(new Insets(16));

        Stage stage = new Stage();
        stage.setTitle("افزودن کاربر");
        stage.setScene(new Scene(v, 440, 360));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private void showChangePasswordDialog() {
        M.User sel = usersTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            Dialogs.info("ابتدا یک کاربر از جدول انتخاب کنید.");
            return;
        }
        try {
            AuthService.requireAdmin();
        } catch (Exception ex) {
            Dialogs.error("خطا", ex);
            return;
        }
        PasswordField p1 = new PasswordField();
        p1.setPromptText("رمز عبور جدید");
        p1.setMaxWidth(280);
        PasswordField p2 = new PasswordField();
        p2.setPromptText("تکرار رمز عبور جدید");
        p2.setMaxWidth(280);

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "کاربر:", new Label(sel.username + " (" + (sel.fullName == null ? "" : sel.fullName) + ")"));
        r = Ui.row(g, r, "رمز جدید:", p1);
        r = Ui.row(g, r, "تکرار رمز:", p2);

        Button save = Ui.btnPrimary("تغییر رمز");
        Button cancel = Ui.btnGhost("انصراف");
        cancel.setOnAction(e -> ((Stage) cancel.getScene().getWindow()).close());
        save.setOnAction(e -> {
            try {
                AuthService.requireAdmin();
                String a = p1.getText() == null ? "" : p1.getText();
                String b = p2.getText() == null ? "" : p2.getText();
                if (a.length() < 4) throw new RuntimeException("رمز عبور باید حداقل ۴ کاراکتر باشد.");
                if (!a.equals(b)) throw new RuntimeException("رمز عبور و تکرار آن یکسان نیستند.");
                AuthService.changePassword(sel.id, a);
                Dialogs.info("رمز عبور کاربر " + sel.username + " تغییر یافت.");
                ((Stage) save.getScene().getWindow()).close();
            } catch (Exception ex) {
                Dialogs.error("خطا در تغییر رمز", ex);
            }
        });

        HBox actions = new HBox(8, cancel, save);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(14, Ui.h2("تغییر رمز عبور"), g, actions);
        v.getStyleClass().add("page");
        v.setPadding(new Insets(16));

        Stage stage = new Stage();
        stage.setTitle("تغییر رمز عبور");
        stage.setScene(new Scene(v, 440, 320));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private void toggleActive() {
        M.User sel = usersTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            Dialogs.info("ابتدا یک کاربر از جدول انتخاب کنید.");
            return;
        }
        if (sel.id == 1) {
            Dialogs.error("عملیات مجاز نیست", new RuntimeException("حساب مدیر اصلی (شناسه ۱) قابل غیرفعال‌سازی نیست."));
            return;
        }
        if (AuthService.current != null && sel.id == AuthService.current.id) {
            Dialogs.error("عملیات مجاز نیست", new RuntimeException("نمی‌توانید حساب کاربری خود را غیرفعال کنید."));
            return;
        }
        boolean activate = sel.active != 1;
        String verb = activate ? "فعال" : "غیرفعال";
        if (!Dialogs.confirm("وضعیت کاربر «" + sel.username + "» به " + verb + " تغییر کند؟")) return;
        try {
            AuthService.requireAdmin();
            AuthService.setActive(sel.id, activate);
            AuthService.log("مدیریت کاربر", "کاربر " + sel.username + " " + verb + " شد");
            refreshUsers();
            Dialogs.info("وضعیت کاربر با موفقیت تغییر یافت.");
        } catch (Exception ex) {
            Dialogs.error("خطا در تغییر وضعیت کاربر", ex);
        }
    }

    // ================= 5) پشتیبان‌گیری و بازیابی =================

    private Node backupSection() {
        backupsTable.getColumns().addAll(
                fileNameCol(),
                Ui.centerCol("حجم", f -> Fmt.fa(String.valueOf(f.length() / 1024)) + " کیلوبایت", 130),
                Ui.centerCol("تاریخ", f -> fileDate(f), 160));
        backupsTable.setPrefHeight(240);
        backupsTable.setPlaceholder(new Label("هنوز نسخه پشتیبانی تهیه نشده است"));

        Button manual = Ui.btnPrimary("تهیه نسخه پشتیبان در پوشه انتخابی");
        manual.setOnAction(e -> {
            try {
                FileChooser fc = new FileChooser();
                fc.setTitle("ذخیره نسخه پشتیبان");
                fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("پایگاه داده", "*.db"));
                fc.setInitialFileName("firecrm-backup-" + com.firecrm.util.Jalali.today().replace("/", "-") + ".db");
                File f = fc.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
                if (f == null) return;
                String path = BackupService.backupTo(f);
                refreshBackups();
                Dialogs.info("نسخه پشتیبان با موفقیت ذخیره شد:\n" + path);
            } catch (Exception ex) {
                Dialogs.error("خطا در تهیه نسخه پشتیبان", ex);
            }
        });

        Button auto = Ui.btn("تهیه نسخه پشتیبان خودکار");
        auto.setOnAction(e -> {
            try {
                String path = BackupService.autoBackupNow();
                refreshBackups();
                Dialogs.info("نسخه پشتیبان خودکار تهیه شد:\n" + path);
            } catch (Exception ex) {
                Dialogs.error("خطا در تهیه نسخه پشتیبان خودکار", ex);
            }
        });

        Button restore = Ui.btnDanger("بازیابی از فایل");
        restore.setOnAction(e -> {
            try {
                FileChooser fc = new FileChooser();
                fc.setTitle("انتخاب فایل نسخه پشتیبان");
                fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("پایگاه داده", "*.db"));
                File f = fc.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
                if (f == null) return;
                boolean ok = Dialogs.warn(
                        "با بازیابی، تمام داده‌های فعلی با محتوای فایل انتخاب‌شده جایگزین می‌شود و این عملیات قابل بازگشت نیست.\n"
                                + "پیش از بازیابی، یک نسخه پشتیبان ایمنی به‌صورت خودکار تهیه می‌شود.\n"
                                + "پس از بازیابی بهتر است برنامه را بسته و مجدداً اجرا کنید تا همه نماها با داده‌های تازه بارگذاری شوند.\n\n"
                                + "فایل انتخاب‌شده: " + f.getName() + "\n\nآیا ادامه می‌دهید؟");
                if (!ok) return;
                BackupService.restore(f);
                refreshBackups();
                refreshUsers();
                refreshActivity();
                loadStoreFields();
                Dialogs.info("بازیابی با موفقیت انجام شد. توصیه می‌شود برنامه را مجدداً راه‌اندازی کنید.");
            } catch (Exception ex) {
                Dialogs.error("خطا در بازیابی نسخه پشتیبان", ex);
            }
        });

        Button openFolder = Ui.btn("باز کردن پوشه پشتیبان‌ها");
        openFolder.setOnAction(e -> {
            File dir = new File(Database.dir(), "backups");
            if (!dir.exists()) dir.mkdirs();
            try {
                if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                    java.awt.Desktop.getDesktop().open(dir);
                    backupPath.setText("");
                } else {
                    backupPath.setText("مسیر پوشه پشتیبان‌ها: " + dir.getAbsolutePath());
                }
            } catch (Exception ex) {
                backupPath.setText("مسیر پوشه پشتیبان‌ها: " + dir.getAbsolutePath());
            }
        });

        HBox buttons = new HBox(8, manual, auto, restore, openFolder);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox v = new VBox(10, buttons, backupPath, backupsTable);
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    private static TableColumn<File, String> fileNameCol() {
        TableColumn<File, String> c = new TableColumn<>("نام فایل");
        c.setCellValueFactory(cd -> new javafx.beans.property.SimpleStringProperty(cd.getValue().getName()));
        c.setPrefWidth(280);
        c.setStyle("-fx-alignment: CENTER-RIGHT;");
        return c;
    }

    private static String fileDate(File f) {
        try {
            FileTime t = Files.getLastModifiedTime(f.toPath());
            return Fmt.fa(DT.format(t.toInstant().atZone(ZoneId.systemDefault())));
        } catch (Exception e) {
            return "";
        }
    }

    private void refreshBackups() {
        try {
            backupsTable.setItems(FXCollections.observableArrayList(BackupService.backups()));
        } catch (Exception ex) {
            Dialogs.error("خطا در بارگذاری نسخه‌های پشتیبان", ex);
        }
    }

    // ================= 6) تاریخچه فعالیت کاربران =================

    private Node activitySection() {
        activityTable.getColumns().addAll(
                Ui.centerCol("زمان", r -> M.str(r, "at") == null ? "" : Fmt.fa(M.str(r, "at")), 170),
                Ui.col("کاربر", r -> M.str(r, "username") == null ? "" : M.str(r, "username"), 120),
                Ui.col("عملیات", r -> M.str(r, "action") == null ? "" : M.str(r, "action"), 160),
                Ui.col("جزئیات", r -> M.str(r, "details") == null ? "" : M.str(r, "details"), 380));
        activityTable.setPrefHeight(280);
        VBox.setVgrow(activityTable, Priority.ALWAYS);

        Button reload = Ui.btnGhost("به‌روزرسانی");
        reload.setOnAction(e -> refreshActivity());

        VBox v = new VBox(10, reload, activityTable);
        v.setAlignment(Pos.TOP_RIGHT);
        return v;
    }

    private void refreshActivity() {
        try {
            List<Map<String, Object>> rows = AuthService.recentActivity(200);
            activityTable.setItems(FXCollections.observableArrayList(rows));
        } catch (Exception ex) {
            Dialogs.error("خطا در بارگذاری تاریخچه فعالیت", ex);
        }
    }

    /** بازخوانی مقادیر فرم‌ها پس از بازیابی نسخه پشتیبان */
    private void loadStoreFields() {
        storeName.setText(InvoiceService.setting("store_name", ""));
        storePhone.setText(InvoiceService.setting("store_phone", ""));
        storeAddress.setText(InvoiceService.setting("store_address", ""));
        storeEconomicCode.setText(InvoiceService.setting("store_economic_code", ""));
        taxEnabled.setSelected("1".equals(InvoiceService.setting("tax_enabled", "1")));
        taxRate.setText(InvoiceService.setting("tax_rate", "10"));
        invoicePrefix.setText(InvoiceService.setting("invoice_prefix", "FS"));
        proformaPrefix.setText(InvoiceService.setting("proforma_prefix", "PF"));
        purchasePrefix.setText(InvoiceService.setting("purchase_prefix", "PO"));
    }
}
