package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.service.AccountingService;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import com.firecrm.ui.components.Ui;
import javafx.scene.chart.*;
import javafx.scene.control.Label;
import javafx.scene.layout.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** داشبورد مدیریتی: شاخص‌های کلیدی، نمودار فروش، درآمد/هزینه و هشدارها */
public class DashboardView extends VBox {

    private final GridPane cards = new GridPane();
    private final HBox charts = new HBox(16);
    private final HBox alerts = new HBox(16);

    public DashboardView() {
        getStyleClass().add("page");
        setSpacing(14);
        getChildren().addAll(Ui.h1("داشبورد مدیریتی"), cards, charts, alerts);
        cards.getStyleClass().add("cards-grid");
        refresh();
    }

    public void refresh() {
        String todayG = LocalDate.now().toString();
        String ym = String.format("%04d/%02d", Jalali.currentJalaliYear(), Jalali.currentJalaliMonth());

        Map<String, Object> today = Database.row(
                "SELECT COUNT(*) AS cnt, COALESCE(SUM(total),0) AS total FROM invoices WHERE type='sale' AND status='active' AND date_g=?", todayG);
        Map<String, Object> month = Database.row(
                "SELECT COUNT(*) AS cnt, COALESCE(SUM(total),0) AS total, COALESCE(SUM(total-cogs),0) AS profit FROM invoices WHERE type='sale' AND status='active' AND substr(date_j,1,7)=?", ym);
        long arDebt = Math.max(0, AccountingService.balance(AccountingService.accountId(AccountingService.AR)));
        long apDebt = Math.max(0, -AccountingService.balance(AccountingService.accountId(AccountingService.AP)));
        long invValue = Database.scalarLong(
                "SELECT COALESCE(SUM(stock*buy_price),0) FROM products WHERE is_service=0");
        long lowStock = Database.scalarLong(
                "SELECT COUNT(*) FROM products WHERE is_service=0 AND min_stock>0 AND stock<=min_stock");
        long dueServices = Database.scalarLong(
"""

                SELECT COUNT(*) FROM extinguishers WHERE next_service_date_g IS NOT NULL
                AND next_service_date_g<=date('now','+30 days')
""");
        long cheques = Database.scalarLong(
                "SELECT COUNT(*) FROM cheques WHERE status='در جریان'");

        cards.getChildren().clear();
        addCard(0, 0, "فروش امروز", Fmt.money(num(today, "total")) + " تومان", "c-green");
        addCard(0, 1, "فروش ماه جاری", Fmt.money(num(month, "total")) + " تومان", "c-green");
        addCard(0, 2, "سود تقریبی ماه", Fmt.money(num(month, "profit")) + " تومان", "c-orange");
        addCard(0, 3, "فاکتورهای ماه", Fmt.fa(String.valueOf(num(month, "cnt").intValue())) + " فاکتور", "c-navy");
        addCard(1, 0, "مجموع بدهی مشتریان", Fmt.money(arDebt) + " تومان", "c-red");
        addCard(1, 1, "بدهی به تأمین‌کنندگان", Fmt.money(apDebt) + " تومان", "c-red");
        addCard(1, 2, "ارزش موجودی انبار", Fmt.money(invValue) + " تومان", "c-navy");
        addCard(1, 3, "هشدارها", lowStock + " کالای کم‌موجود، " + dueServices + " سرویس موعددار", "c-orange");

        charts.getChildren().clear();
        charts.getChildren().addAll(salesChart(), incomeExpenseChart());

        alerts.getChildren().clear();
        alerts.getChildren().addAll(lowStockList(), dueServicesList(), chequeAlert(cheques));
    }

    private void addCard(int r, int c, String title, String value, String color) {
        VBox card = Ui.statCard(title, value, color);
        cards.add(card, c, r);
        GridPane.setHgrow(card, Priority.ALWAYS);
    }

    private static Long num(Map<String, Object> row, String key) {
        if (row == null) return 0L;
        Object o = row.get(key);
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    private BarChart<String, Number> salesChart() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        y.setLabel("تومان");
        BarChart<String, Number> ch = new BarChart<>(x, y);
        ch.setTitle("فروش ۶ ماه اخیر");
        ch.getStyleClass().add("chart");
        ch.setLegendVisible(false);
        ch.setMaxWidth(560);
        XYChart.Series<String, Number> s = new XYChart.Series<>();
        List<Map<String, Object>> rows = AccountingService.monthlySales();
        for (int i = rows.size() - 1; i >= 0; i--) {
            Map<String, Object> r = rows.get(i);
            String ymm = String.valueOf(r.get("ym"));
            String label = Jalali.monthName(Integer.parseInt(ymm.split("/")[1])) + " " + ymm.split("/")[0].substring(2);
            s.getData().add(new XYChart.Data<>(label, num(r, "amount")));
        }
        ch.getData().add(s);
        return ch;
    }

    private LineChart<String, Number> incomeExpenseChart() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        LineChart<String, Number> ch = new LineChart<>(x, y);
        ch.setTitle("درآمد و هزینه (۱۲ ماه اخیر)");
        ch.getStyleClass().add("chart");
        ch.setMaxWidth(560);
        XYChart.Series<String, Number> inc = new XYChart.Series<>();
        inc.setName("درآمد");
        XYChart.Series<String, Number> exp = new XYChart.Series<>();
        exp.setName("هزینه");
        List<Map<String, Object>> rows = AccountingService.monthlyIncomeExpense();
        for (int i = rows.size() - 1; i >= 0; i--) {
            Map<String, Object> r = rows.get(i);
            String ymm = String.valueOf(r.get("ym"));
            String label = Jalali.monthName(Integer.parseInt(ymm.split("/")[1])) + " " + ymm.split("/")[0].substring(2);
            inc.getData().add(new XYChart.Data<>(label, num(r, "income")));
            exp.getData().add(new XYChart.Data<>(label, num(r, "expense")));
        }
        ch.getData().addAll(inc, exp);
        return ch;
    }

    private VBox lowStockList() {
        VBox box = new VBox(6);
        box.getStyleClass().add("alert-box");
        box.getChildren().add(Ui.h2("کالاهای کم‌موجود"));
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT name, code, stock, min_stock FROM products
                WHERE is_service=0 AND min_stock>0 AND stock<=min_stock
                ORDER BY stock-min_stock LIMIT 6
""");
        if (rows.isEmpty()) box.getChildren().add(Ui.hint("وضعیت موجودی مناسب است"));
        for (Map<String, Object> r : rows) {
            Label l = new Label("• " + r.get("code") + " - " + r.get("name") + " | موجودی: "
                    + r.get("stock") + " (حداقل: " + r.get("min_stock") + ")");
            l.getStyleClass().add("alert-item");
            box.getChildren().add(l);
        }
        return box;
    }

    private VBox dueServicesList() {
        VBox box = new VBox(6);
        box.getStyleClass().add("alert-box");
        box.getChildren().add(Ui.h2("سرویس‌ها و شارژهای نزدیک به موعد (۳۰ روز آینده)"));
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT serial, type, next_service_date_j FROM extinguishers
                WHERE next_service_date_g IS NOT NULL AND next_service_date_g<=date('now','+30 days')
                ORDER BY next_service_date_g LIMIT 6
""");
        if (rows.isEmpty()) box.getChildren().add(Ui.hint("سرویس موعدداری وجود ندارد"));
        for (Map<String, Object> r : rows) {
            Label l = new Label("• " + r.get("serial") + " (" + r.get("type") + ") | موعد سرویس: " + r.get("next_service_date_j"));
            l.getStyleClass().add("alert-item");
            box.getChildren().add(l);
        }
        return box;
    }

    private VBox chequeAlert(long count) {
        VBox box = new VBox(6);
        box.getStyleClass().add("alert-box");
        box.getChildren().add(Ui.h2("چک‌های در جریان"));
        List<Map<String, Object>> rows = Database.rows(
"""

                SELECT number, party_name, due_date_j, amount FROM cheques
                WHERE status='در جریان' ORDER BY due_date_g LIMIT 6
""");
        if (rows.isEmpty()) box.getChildren().add(Ui.hint("چکی در جریان نیست"));
        for (Map<String, Object> r : rows) {
            Label l = new Label("• چک " + r.get("number") + " | " + r.get("party_name") + " | سررسید: "
                    + r.get("due_date_j") + " | " + Fmt.money(Fmt.parseMoney(String.valueOf(r.get("amount")))) + " تومان");
            l.getStyleClass().add("alert-item");
            box.getChildren().add(l);
        }
        return box;
    }
}
