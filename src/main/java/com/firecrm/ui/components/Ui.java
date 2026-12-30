package com.firecrm.ui.components;

import com.firecrm.util.Fmt;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.function.Function;

/** سازنده‌های مشترک رابط کاربری با ظاهر یکسان در همه ماژول‌ها */
public final class Ui {

    private Ui() {}

    public static Button btn(String text) {
        Button b = new Button(text);
        b.getStyleClass().add("btn");
        return b;
    }

    public static Button btnPrimary(String text) {
        Button b = btn(text);
        b.getStyleClass().add("btn-primary");
        return b;
    }

    public static Button btnDanger(String text) {
        Button b = btn(text);
        b.getStyleClass().add("btn-danger");
        return b;
    }

    public static Button btnGhost(String text) {
        Button b = btn(text);
        b.getStyleClass().add("btn-ghost");
        return b;
    }

    public static Label h1(String s) { Label l = new Label(s); l.getStyleClass().add("h1"); return l; }
    public static Label h2(String s) { Label l = new Label(s); l.getStyleClass().add("h2"); return l; }
    public static Label lbl(String s) { Label l = new Label(s); l.getStyleClass().add("lbl"); return l; }
    public static Label hint(String s) { Label l = new Label(s); l.getStyleClass().add("hint"); return l; }

    public static Label money(long v) {
        Label l = lbl(Fmt.money(v) + " تومان");
        l.getStyleClass().add("money");
        return l;
    }

    /** صفحه با عنوان و نوار ابزار اختیاری */
    public static VBox page(String title, Node toolbar, Node content) {
        VBox v = new VBox(12);
        v.getStyleClass().add("page");
        HBox head = new HBox(h1(title));
        head.setAlignment(Pos.CENTER_RIGHT);
        v.getChildren().add(head);
        if (toolbar != null) {
            toolbar.getStyleClass().add("toolbar");
            v.getChildren().add(toolbar);
        }
        if (content != null) {
            VBox.setVgrow(content, Priority.ALWAYS);
            v.getChildren().add(content);
        }
        return v;
    }

    /** فرم دو ستونه با برچسب‌ها */
    public static GridPane form() {
        GridPane g = new GridPane();
        g.getStyleClass().add("form");
        g.setHgap(10);
        g.setVgap(10);
        return g;
    }

    public static int row(GridPane g, int r, String label, Node field) {
        g.add(lbl(label), 0, r);
        if (field instanceof TextField tf) tf.setMaxWidth(280);
        g.add(field, 1, r);
        return r + 1;
    }

    public static TextField field(String prompt) {
        TextField t = new TextField();
        t.setPromptText(prompt);
        return t;
    }

    /** فیلد مبلغ با قالب‌بندی زنده هزارگان */
    public static TextField moneyField(String prompt) {
        TextField t = field(prompt);
        t.textProperty().addListener((o, oldV, nv) -> {
            if (nv == null || nv.isEmpty()) return;
            String lat = Fmt.latin(nv);
            String digits = lat.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) { t.setText(""); return; }
            String pretty;
            try { pretty = Fmt.money(Long.parseLong(digits)); } catch (Exception e) { return; }
            if (!pretty.equals(nv)) {
                t.setText(pretty);
                t.positionCaret(pretty.length());
            }
        });
        return t;
    }

    public static long moneyValue(TextField t) { return Fmt.parseMoney(t.getText()); }

    /** جدول با کلاس استایل سرمه‌ای */
    public static <T> TableView<T> table() {
        TableView<T> tv = new TableView<>();
        tv.getStyleClass().add("data-table");
        tv.setPlaceholder(new Label("داده‌ای برای نمایش وجود ندارد"));
        return tv;
    }

    public static <T> TableColumn<T, String> col(String title, Function<T, String> fn, double width) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cd -> new javafx.beans.property.SimpleStringProperty(fn.apply(cd.getValue())));
        if (width > 0) c.setPrefWidth(width);
        c.setStyle("-fx-alignment: CENTER-RIGHT;");
        return c;
    }

    public static <T> TableColumn<T, String> moneyCol(String title, Function<T, Long> fn, double width) {
        TableColumn<T, String> c = col(title, t -> Fmt.money(fn.apply(t) == null ? 0 : fn.apply(t)), width);
        c.setStyle("-fx-alignment: CENTER;");
        return c;
    }

    public static <T> TableColumn<T, String> centerCol(String title, Function<T, String> fn, double width) {
        TableColumn<T, String> c = col(title, fn, width);
        c.setStyle("-fx-alignment: CENTER;");
        return c;
    }

    public static HBox toolbar(Node... items) {
        HBox h = new HBox(8, items);
        h.setAlignment(Pos.CENTER_RIGHT);
        return h;
    }

    public static Separator sep() { return new Separator(); }

    /** کارت آماری داشبورد */
    public static VBox statCard(String title, String value, String colorClass) {
        Label t = lbl(title);
        t.getStyleClass().add("card-title");
        Label v = new Label(value);
        v.getStyleClass().addAll("card-value", colorClass);
        v.setWrapText(true);
        VBox box = new VBox(6, t, v);
        box.getStyleClass().add("stat-card");
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(12));
        return box;
    }
}
