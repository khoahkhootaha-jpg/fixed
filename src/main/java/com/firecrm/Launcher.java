package com.firecrm;

import javafx.application.Application;

/** راه‌انداز بدون وابستگی به ماژول JavaFX برای اجرای فایل JAR با shades */
public class Launcher {
    public static void main(String[] args) {
        System.setProperty("file.encoding", "UTF-8");
        Application.launch(App.class, args);
    }
}
