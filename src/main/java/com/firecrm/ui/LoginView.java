package com.firecrm.ui;

import com.firecrm.App;
import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AuthService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;

/** صفحه ورود با کنترل نام کاربری و رمز عبور */
public class LoginView extends VBox {

    private final TextField username = Ui.field("نام کاربری");
    private final PasswordField password = new PasswordField();

    public LoginView() {
        getStyleClass().add("login-root");
        setAlignment(Pos.CENTER);
        setSpacing(14);
        setPadding(new Insets(30));

        ImageView logo = null;
        try {
            Image img = new Image("/img/logo.png");
            logo = new ImageView(img);
            logo.setFitWidth(90);
            logo.setFitHeight(90);
        } catch (Exception ignored) {}

        var title = Ui.h1("فروشگاه طاها ایمن گستر شمال");
        title.getStyleClass().add("login-title");
        var sub = Ui.hint("سیستم جامع CRM، حسابداری و مدیریت فروش تجهیزات آتش‌نشانی");

        username.setPrefWidth(300);
        password.setPromptText("رمز عبور");
        password.setPrefWidth(300);

        var loginBtn = Ui.btnPrimary("ورود به برنامه");
        loginBtn.setPrefWidth(300);
        loginBtn.setDefaultButton(true);
        loginBtn.setOnAction(e -> doLogin());

        var hint = Ui.hint("نام کاربری پیش‌فرض: admin | رمز: admin123");

        if (logo != null) getChildren().add(logo);
        getChildren().addAll(title, sub, username, password, loginBtn, hint);
    }

    private void doLogin() {
        try {
            Database.get(); // آماده‌سازی پایگاه داده
            String u = username.getText() == null ? "" : username.getText().trim();
            String p = password.getText() == null ? "" : password.getText();
            if (u.isEmpty() || p.isEmpty()) {
                Dialogs.info("نام کاربری و رمز عبور را وارد کنید.");
                return;
            }
            M.User user = AuthService.login(u, p);
            if (user == null) {
                Dialogs.error(new RuntimeException("نام کاربری یا رمز عبور نادرست است."));
                return;
            }
            App.showMain();
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }
}
