package com.firecrm.ui;

import com.firecrm.App;
import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AuthService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import com.firecrm.ui.views.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** پوسته اصلی: منوی کناری RTL + پانل مرکزی ماژول‌ها */
public class MainView extends BorderPane {

    private final VBox sidebar = new VBox(6);
    private final StackPane content = new StackPane();
    private final Map<String, Supplier<javafx.scene.Node>> modules = new LinkedHashMap<>();
    private final Map<String, javafx.scene.Node> built = new LinkedHashMap<>();
    private final Map<String, Button> menuButtons = new LinkedHashMap<>();

    public MainView() {
        Database.get();
        buildModules();

        setPrefSize(1280, 800);
        buildSidebar();
        buildHeader();

        content.getStyleClass().add("content-pane");
        setCenter(new ScrollPane(content));
        select("داشبورد");
    }

    private void buildModules() {
        modules.put("داشبورد", () -> new DashboardView());
        modules.put("فاکتور فروش و پیش‌فاکتور", () -> new SalesView());
        modules.put("مشتریان (CRM)", () -> new CustomersView());
        modules.put("کالا و انبار", () -> new ProductsView());
        modules.put("خرید و تأمین‌کنندگان", () -> new PurchasesView());
        modules.put("حسابداری", () -> new AccountingView());
        modules.put("چک‌ها", () -> new ChequesView());
        modules.put("تجهیزات آتش‌نشانی", () -> new ExtinguisherView());
        modules.put("گزارش‌ها", () -> new ReportsView());
        modules.put("تنظیمات و امنیت", () -> new SettingsView());
    }

    private void buildSidebar() {
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(240);
        sidebar.setPadding(new Insets(14, 10, 14, 10));

        ImageView logo = null;
        try {
            logo = new ImageView(new Image("/img/logo.png"));
            logo.setFitWidth(64);
            logo.setFitHeight(64);
        } catch (Exception ignored) {}
        VBox brand = new VBox(4);
        brand.setAlignment(Pos.CENTER);
        Label name = new Label(storeName());
        name.getStyleClass().add("brand-name");
        name.setWrapText(true);
        Label desc = new Label("مدیریت فروش و حسابداری");
        desc.getStyleClass().add("brand-desc");
        if (logo != null) brand.getChildren().add(logo);
        brand.getChildren().addAll(name, desc);
        sidebar.getChildren().add(brand);

        sidebar.getChildren().add(Ui.sep());
        for (String title : modules.keySet()) {
            Button b = Ui.btnGhost(title);
            b.getStyleClass().add("menu-btn");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setOnAction(e -> select(title));
            menuButtons.put(title, b);
            sidebar.getChildren().add(b);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        sidebar.getChildren().add(spacer);

        M.User u = AuthService.current;
        Label userLbl = new Label(u != null ? u.fullName + " (" + (u.isAdmin() ? "مدیر" : "کارمند") + ")" : "");
        userLbl.getStyleClass().add("brand-desc");
        userLbl.setWrapText(true);
        Button themeBtn = Ui.btnGhost("حالت تاریک/روشن");
        themeBtn.getStyleClass().add("menu-btn");
        themeBtn.setMaxWidth(Double.MAX_VALUE);
        themeBtn.setOnAction(e -> App.toggleTheme());
        Button logout = Ui.btnDanger("خروج از حساب");
        logout.setMaxWidth(Double.MAX_VALUE);
        logout.setOnAction(e -> {
            if (Dialogs.confirm("از برنامه خارج می‌شوید؟")) {
                AuthService.logout();
                App.showLogin();
            }
        });
        sidebar.getChildren().addAll(userLbl, themeBtn, logout);

        // در چیدمان RTL، ستون راست منو است
        setLeft(sidebar);
    }

    private void buildHeader() {
        HBox header = new HBox(10);
        header.getStyleClass().add("header-bar");
        header.setAlignment(Pos.CENTER_RIGHT);
        header.setPadding(new Insets(8, 16, 8, 16));
        try {
            ImageView logo = new ImageView(new Image("/img/logo_full.png"));
            logo.setFitHeight(36);
            logo.setFitWidth(36);
            header.getChildren().add(logo);
        } catch (Exception ignored) {}
        Label store = new Label(storeName());
        store.getStyleClass().add("header-store");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button backupBtn = Ui.btnGhost("تهیه نسخه پشتیبان");
        backupBtn.setOnAction(e -> {
            try {
                String path = com.firecrm.service.BackupService.autoBackupNow();
                Dialogs.info("نسخه پشتیبان تهیه شد:\n" + path);
            } catch (Exception ex) { Dialogs.error(ex); }
        });
        header.getChildren().addAll(store, spacer, backupBtn);
        setTop(header);
    }

    private String storeName() {
        try {
            Object v = Database.scalar("SELECT value FROM settings WHERE key='store_name'");
            return v != null && !String.valueOf(v).isBlank()
                    ? String.valueOf(v) : "فروشگاه طاها ایمن گستر شمال";
        } catch (Exception e) { return "فروشگاه طاها ایمن گستر شمال"; }
    }

    private void select(String title) {
        try {
            javafx.scene.Node view = built.get(title);
            if (view == null) {
                view = modules.get(title).get();
                built.put(title, view);
            }
            // تازه‌سازی داشبورد هنگام مراجعه مجدد
            if (view instanceof DashboardView dv) dv.refresh();
            if (view instanceof SalesView sv) sv.refresh();
            content.getChildren().setAll(view);
            menuButtons.values().forEach(b -> b.getStyleClass().remove("menu-active"));
            Button active = menuButtons.get(title);
            if (active != null) active.getStyleClass().add("menu-active");
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }
}
