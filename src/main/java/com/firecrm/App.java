package com.firecrm;

import com.firecrm.service.AuthService;
import com.firecrm.service.BackupService;
import com.firecrm.ui.LoginView;
import com.firecrm.ui.MainView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

/** کلاس اصلی برنامه FireCRM */
public class App extends Application {

    private static Stage primaryStage;
    public static boolean darkMode = false;

    @Override
    public void init() {
        // بارگذاری فونت فارسی از داخل JAR برای استفاده JavaFX (بدون نیاز به نصب فونت در ویندوز)
        for (String f : new String[]{"/fonts/Vazirmatn-Regular.ttf", "/fonts/Vazirmatn-Bold.ttf",
                "/fonts/Vazirmatn-FD-Regular.ttf", "/fonts/Vazirmatn-FD-Bold.ttf"}) {
            try (java.io.InputStream is = App.class.getResourceAsStream(f)) {
                if (is != null) javafx.scene.text.Font.loadFont(is, 13);
            } catch (Exception ignored) { }
        }
    }

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        try {
            showLogin();
            stage.setTitle("فروشگاه طاها ایمن گستر شمال | سیستم جامع مدیریت فروش و حسابداری");
            stage.setMinWidth(1100);
            stage.setMinHeight(680);
            stage.setWidth(1280);
            stage.setHeight(800);
            stage.centerOnScreen();
            stage.show();
        } catch (Exception e) {
            e.printStackTrace();
            Alert a = new Alert(Alert.AlertType.ERROR, "خطا در راه‌اندازی برنامه: " + e.getMessage());
            a.showAndWait();
            Platform.exit();
        }
        stage.setOnCloseRequest(e -> {
            BackupService.autoBackup(); // پشتیبان خودکار هنگام بستن برنامه
            AuthService.logout();
            Platform.exit();
        });
    }

    /** نمایش صفحه ورود */
    public static void showLogin() {
        Scene scene = new Scene(new LoginView(), 460, 420);
        applyTheme(scene);
        primaryStage.setScene(scene);
        primaryStage.centerOnScreen();
    }

    /** نمایش پوسته اصلی برنامه */
    public static void showMain() {
        Scene scene = new Scene(new MainView(), 1280, 800);
        applyTheme(scene);
        primaryStage.setScene(scene);
        primaryStage.setMaximized(true);
        primaryStage.centerOnScreen();
    }

    public static void toggleTheme() {
        darkMode = !darkMode;
        applyTheme(primaryStage.getScene());
    }

    public static void applyTheme(Scene scene) {
        String css = App.class.getResource("/css/firecrm.css").toExternalForm();
        scene.getStylesheets().clear();
        scene.getStylesheets().add(css);
        if (darkMode) scene.getStylesheets().add(App.class.getResource("/css/dark.css").toExternalForm());
        scene.getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
    }

    public static Stage stage() { return primaryStage; }

    @Override
    public void stop() {
        BackupService.autoBackup();
    }

    public static void main(String[] args) { launch(args); }
}
