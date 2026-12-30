package com.firecrm.ui.components;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextInputDialog;

import java.util.Optional;

/** دیالوگ‌های پیام، تأیید و ورودی */
public final class Dialogs {

    private Dialogs() {}

    public static void info(String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        a.setHeaderText(null);
        style(a);
        a.showAndWait();
    }

    public static void error(String title, Exception e) {
        String msg = e.getMessage() != null ? e.getMessage() : e.toString();
        Alert a = new Alert(Alert.AlertType.ERROR, msg, ButtonType.OK);
        a.setHeaderText(title);
        style(a);
        a.showAndWait();
    }

    public static void error(Exception e) { error("خطا", e); }

    public static boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, msg, ButtonType.YES, ButtonType.NO);
        a.setHeaderText("تأیید عملیات");
        style(a);
        Optional<ButtonType> r = a.showAndWait();
        return r.isPresent() && r.get() == ButtonType.YES;
    }

    public static boolean warn(String msg) {
        Alert a = new Alert(Alert.AlertType.WARNING, msg, ButtonType.YES, ButtonType.NO);
        a.setHeaderText("هشدار");
        style(a);
        Optional<ButtonType> r = a.showAndWait();
        return r.isPresent() && r.get() == ButtonType.YES;
    }

    /** ورودی متن ساده (مثل علت ابطال) */
    public static String ask(String title, String msg, String initial) {
        TextInputDialog d = new TextInputDialog(initial == null ? "" : initial);
        d.setHeaderText(title);
        d.setContentText(msg);
        style(d);
        Optional<String> r = d.showAndWait();
        return r.orElse(null);
    }

    public static void style(Dialog<?> d) {
        d.getDialogPane().getStylesheets().add(Dialogs.class.getResource("/css/firecrm.css").toExternalForm());
        d.getDialogPane().getStyleClass().add("dialog-root");
        d.getDialogPane().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
    }
}
