package com.firecrm.ui.components;

import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.*;
import javafx.stage.Popup;

import java.time.LocalDate;

/** فیلد تاریخ با تقویم شمسی (انتخاب‌گر روز) */
public class JDateField extends HBox {

    private final TextField text;
    private final Popup popup = new Popup();
    private final VBox calBox = new VBox(8);
    private final GridPane grid = new GridPane();
    private final Label monthTitle = new Label();
    private int viewYear = Jalali.currentJalaliYear();
    private int viewMonth = Jalali.currentJalaliMonth();

    public JDateField() {
        this(Jalali.today());
    }

    public JDateField(String initialJalali) {
        this.text = new TextField(initialJalali == null ? "" : initialJalali);
        text.setPromptText("مثال: 1403/05/12");
        text.setPrefWidth(110);
        this.text.getStyleClass().add("date-field");
        Button cal = Ui.btnGhost("تقویم");
        cal.getStyleClass().add("cal-btn");
        cal.setOnAction(e -> showCalendar());
        // اصلاح خودکار تاریخ در از دست دادن فوکوس
        text.focusedProperty().addListener((o, was, now) -> {
            if (!now) normalize();
        });
        this.getChildren().addAll(text, cal);
        this.setAlignment(Pos.CENTER_LEFT);
        this.setSpacing(4);
        buildCalendarView();
        popup.getContent().add(calBox);
        popup.setAutoHide(true);
    }

    private void normalize() {
        String s = Fmt.latin(text.getText());
        if (s == null || s.isBlank()) return;
        LocalDate g = Jalali.parse(s);
        if (g != null) text.setText(Jalali.toJalaliStr(g));
    }

    private void showCalendar() {
        normalize();
        int[] cur = {Jalali.currentJalaliYear(), Jalali.currentJalaliMonth()};
        String t = getText();
        if (t != null && !t.isBlank()) {
            int[] p = parseInts(t);
            if (p != null) { viewYear = p[0]; viewMonth = p[1]; }
        } else { viewYear = cur[0]; viewMonth = cur[1]; }
        refreshGrid();
        if (!popup.isShowing()) {
            popup.show(this,
                    this.localToScreen(this.getBoundsInLocal()).getMinX(),
                    this.localToScreen(this.getBoundsInLocal()).getMaxY());
        }
    }

    private int[] parseInts(String s) {
        try {
            String[] p = Fmt.latin(s).split("/");
            if (p.length != 3) return null;
            return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
        } catch (Exception e) { return null; }
    }

    private void buildCalendarView() {
        calBox.getStyleClass().add("calendar");
        calBox.setPadding(new Insets(10));
        HBox nav = new HBox(8);
        nav.setAlignment(Pos.CENTER);
        Button prev = Ui.btnGhost("ماه قبل");
        Button next = Ui.btnGhost("ماه بعد");
        monthTitle.getStyleClass().add("h2");
        prev.setOnAction(e -> {
            viewMonth--; if (viewMonth < 1) { viewMonth = 12; viewYear--; }
            refreshGrid();
        });
        next.setOnAction(e -> {
            viewMonth++; if (viewMonth > 12) { viewMonth = 1; viewYear++; }
            refreshGrid();
        });
        nav.getChildren().addAll(prev, monthTitle, next);
        grid.setHgap(4);
        grid.setVgap(4);
        calBox.getChildren().addAll(nav, grid);
    }

    private void refreshGrid() {
        grid.getChildren().clear();
        monthTitle.setText(Jalali.monthName(viewMonth) + " " + Fmt.fa(String.valueOf(viewYear)));
        String[] days = {"ش", "ی", "د", "س", "چ", "پ", "ج"};
        for (int i = 0; i < 7; i++) {
            Label l = new Label(days[i]);
            l.getStyleClass().add("cal-dow");
            grid.add(l, i, 0);
        }
        // روز اول ماه شمسی: شنبه‌شمار
        LocalDate first = Jalali.toGregorian(viewYear, viewMonth, 1);
        int dow = (first.getDayOfWeek().getValue() + 1) % 7; // Saturday=0
        int len = Jalali.monthLength(viewYear, viewMonth);
        int row = 1, col = dow;
        for (int d = 1; d <= len; d++) {
            final int day = d;
            Button b = new Button(Fmt.fa(String.valueOf(day)));
            b.getStyleClass().add("cal-day");
            b.setPrefSize(34, 30);
            b.setOnAction(e -> {
                text.setText(Jalali.format(viewYear, viewMonth, day));
                popup.hide();
            });
            grid.add(b, col, row);
            col++;
            if (col > 6) { col = 0; row++; }
        }
        calBox.applyCss();
        calBox.layout();
    }

    public String getText() { return Fmt.latin(text.getText()); }

    public void setText(String jalaliDate) { text.setText(jalaliDate == null ? "" : jalaliDate); }

    public LocalDate getGregorian() { return Jalali.parse(getText()); }

    public boolean isEmpty() { return getText() == null || getText().isBlank(); }
}
