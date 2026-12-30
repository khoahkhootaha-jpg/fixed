package com.firecrm.ui.views;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.service.AuthService;
import com.firecrm.service.ExportService;
import com.firecrm.ui.components.Dialogs;
import com.firecrm.ui.components.Ui;
import com.firecrm.util.Fmt;
import com.firecrm.util.Jalali;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** نمای کالا و انبار: ثبت کالا، ویرایش، حذف، اصلاح موجودی، تاریخچه انبار و خروجی اکسل */
public class ProductsView extends VBox {

    private final TableView<M.Product> table = Ui.table();
    private final TextField search = Ui.field("جست‌وجو بر اساس کد، نام یا بارکد");
    private final ComboBox<String> category = new ComboBox<>();
    private final Label summary = Ui.hint("");
    private final List<M.Product> all = new ArrayList<>();
    private final ObservableList<M.Product> source = FXCollections.observableArrayList();
    private final FilteredList<M.Product> filtered = new FilteredList<>(source);

    public ProductsView() {
        getChildren().addAll(Ui.h1("کالا و انبار"), buildToolbar(), buildFilterBar(), summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        buildColumns();
        search.textProperty().addListener((o, ov, nv) -> applyFilter());
        category.valueProperty().addListener((o, ov, nv) -> applyFilter());
        refresh();
    }

    private HBox buildToolbar() {
        Button add = Ui.btnPrimary("کالای جدید");
        add.setOnAction(e -> showEditor(null));
        Button edit = Ui.btn("ویرایش");
        edit.setOnAction(e -> { M.Product p = selected(); if (p != null) showEditor(p); else Dialogs.info("ابتدا یک کالا را از جدول انتخاب کنید."); });
        Button del = Ui.btnDanger("حذف");
        del.setOnAction(e -> deleteSelected());
        Button stock = Ui.btn("اصلاح موجودی انبار");
        stock.setOnAction(e -> showStockAdjust());
        Button history = Ui.btn("تاریخچه انبار");
        history.setOnAction(e -> showStockHistory());
        Button excel = Ui.btnGhost("خروجی Excel");
        excel.setOnAction(e -> exportExcel());
        return Ui.toolbar(add, edit, del, stock, history, Ui.sep(), excel);
    }

    private HBox buildFilterBar() {
        category.setItems(FXCollections.observableArrayList("همه دسته‌ها"));
        category.getSelectionModel().selectFirst();
        HBox h = new HBox(8, Ui.lbl("دسته:"), category, Ui.sep(), search);
        h.setAlignment(Pos.CENTER_RIGHT);
        HBox.setHgrow(search, Priority.ALWAYS);
        return h;
    }

    private void buildColumns() {
        TableColumn<M.Product, String> code = Ui.col("کد", p -> nz(p.code), 90);
        TableColumn<M.Product, String> name = Ui.col("نام", p -> nz(p.name), 230);
        TableColumn<M.Product, String> barcode = Ui.col("بارکد", p -> nz(p.barcode), 110);
        TableColumn<M.Product, String> cat = Ui.col("دسته", p -> nz(p.category), 130);
        TableColumn<M.Product, String> unit = Ui.centerCol("واحد", p -> nz(p.unit), 60);
        TableColumn<M.Product, String> buy = Ui.moneyCol("قیمت خرید", p -> p.buyPrice, 110);
        TableColumn<M.Product, String> sell = Ui.moneyCol("قیمت فروش", p -> p.sellPrice, 110);
        TableColumn<M.Product, String> stock = Ui.centerCol("موجودی", p -> Fmt.fa(String.valueOf(p.stock)), 70);
        TableColumn<M.Product, String> minStock = Ui.centerCol("حداقل موجودی", p -> Fmt.fa(String.valueOf(p.minStock)), 90);
        TableColumn<M.Product, String> value = Ui.moneyCol("ارزش موجودی", p -> (long) p.stock * p.buyPrice, 120);
        table.getColumns().addAll(code, name, barcode, cat, unit, buy, sell, stock, minStock, value);
        table.setItems(filtered);
        table.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                getStyleClass().remove("low-stock-row");
                if (!empty && p != null && p.isService == 0 && p.stock <= p.minStock)
                    getStyleClass().add("low-stock-row");
                setOnMouseClicked(ev -> {
                    if (ev.getClickCount() == 2 && !empty && p != null) showEditor(p);
                });
            }
        });
    }

    private M.Product selected() { return table.getSelectionModel().getSelectedItem(); }

    private static String nz(String s) { return s == null ? "" : s; }

    private static int parseIntSafe(String s) {
        String l = Fmt.latin(s == null ? "" : s);
        if (l == null || l.isEmpty()) return 0;
        String d = l.replaceAll("[^0-9\\-]", "");
        try { return Integer.parseInt(d); } catch (Exception e) { return 0; }
    }

    public void refresh() {
        all.clear();
        try {
            for (Map<String, Object> r : Database.rows("SELECT * FROM products ORDER BY code"))
                all.add(M.Product.from(r));
        } catch (Exception e) {
            Dialogs.error(e);
        }
        applyFilter();
    }

    private void applyFilter() {
        List<String> cats = new ArrayList<>();
        cats.add("همه دسته‌ها");
        try {
            for (Map<String, Object> r : Database.rows(
                    "SELECT DISTINCT category FROM products WHERE category IS NOT NULL AND category<>'' ORDER BY category"))
                cats.add(nz(M.str(r, "category")));
        } catch (Exception ignored) {}
        String sel = category.getValue();
        if (!cats.equals(category.getItems())) {
            category.getItems().setAll(cats);
            category.getSelectionModel().select(sel != null && cats.contains(sel) ? sel : "همه دسته‌ها");
        }
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        String c = category.getValue();
        boolean allCats = c == null || "همه دسته‌ها".equals(c);
        source.setAll(all);
        filtered.setPredicate(p -> {
            if (!allCats && !c.equals(nz(p.category))) return false;
            if (q.isEmpty()) return true;
            String s = (nz(p.code) + " " + nz(p.name) + " " + nz(p.barcode)).toLowerCase();
            return s.contains(q);
        });
        long count = 0, value = 0;
        for (M.Product p : all) {
            if (p.isService == 0) { count++; value += (long) p.stock * p.buyPrice; }
        }
        summary.setText("تعداد کالا: " + Fmt.fa(String.valueOf(count))
                + "   |   ارزش کل موجودی: " + Fmt.money(value) + " تومان"
                + "   |   نمایش: " + Fmt.fa(String.valueOf(filtered.size())) + " ردیف");
    }

    // ================= فرم ثبت / ویرایش کالا =================

    private void showEditor(M.Product existing) {
        Stage stage = new Stage();
        stage.setTitle(existing == null ? "ثبت کالای جدید" : "ویرایش کالا");
        GridPane g = Ui.form();
        TextField code = Ui.field("کد کالا");
        code.setText(existing != null ? nz(existing.code) : "");
        TextField name = Ui.field("نام کالا");
        name.setText(existing != null ? nz(existing.name) : "");
        TextField barcode = Ui.field("بارکد");
        barcode.setText(existing != null ? nz(existing.barcode) : "");
        TextField cat = Ui.field("دسته‌بندی");
        cat.setText(existing != null ? nz(existing.category) : "");
        TextField unit = Ui.field("واحد شمارش");
        unit.setText(existing != null && !nz(existing.unit).isEmpty() ? existing.unit : "عدد");
        TextField buy = Ui.moneyField("قیمت خرید (تومان)");
        buy.setText(existing != null ? Fmt.money(existing.buyPrice) : "");
        TextField sell = Ui.moneyField("قیمت فروش (تومان)");
        sell.setText(existing != null ? Fmt.money(existing.sellPrice) : "");
        TextField minStock = Ui.field("حداقل موجودی هشدار");
        minStock.setText(existing != null ? String.valueOf(existing.minStock) : "0");
        CheckBox service = new CheckBox("این آیتم خدمات است (نه کالای انباری)");
        service.setSelected(existing != null && existing.isService == 1);
        TextArea desc = new TextArea(nz(existing != null ? existing.description : ""));
        desc.setPrefRowCount(3);

        int r = 0;
        r = Ui.row(g, r, "کد:", code);
        r = Ui.row(g, r, "نام:", name);
        r = Ui.row(g, r, "بارکد:", barcode);
        r = Ui.row(g, r, "دسته:", cat);
        r = Ui.row(g, r, "واحد:", unit);
        r = Ui.row(g, r, "قیمت خرید:", buy);
        r = Ui.row(g, r, "قیمت فروش:", sell);
        r = Ui.row(g, r, "حداقل موجودی:", minStock);
        r = Ui.row(g, r, "نوع:", service);
        if (existing != null)
            r = Ui.row(g, r, "موجودی فعلی:", Ui.lbl(Fmt.fa(String.valueOf(existing.stock)) + " " + nz(existing.unit)));
        r = Ui.row(g, r, "توضیحات:", desc);

        Button save = Ui.btnPrimary("ذخیره");
        Button cancel = Ui.btn("انصراف");
        cancel.setOnAction(e -> stage.close());
        save.setOnAction(e -> {
            String codeV = code.getText() == null ? "" : code.getText().trim();
            String nameV = name.getText() == null ? "" : name.getText().trim();
            if (codeV.isEmpty()) { Dialogs.info("وارد کردن کد کالا الزامی است."); return; }
            if (nameV.isEmpty()) { Dialogs.info("وارد کردن نام کالا الزامی است."); return; }
            String unitV = unit.getText() == null || unit.getText().trim().isEmpty() ? "عدد" : unit.getText().trim();
            try {
                long dup = Database.scalarLong("SELECT COUNT(*) FROM products WHERE code=? AND id<>?",
                        codeV, existing == null ? -1 : existing.id);
                if (dup > 0) { Dialogs.error("کد تکراری", new RuntimeException("کد «" + codeV + "» قبلاً برای کالای دیگری ثبت شده است.")); return; }
                if (existing == null) {
                    Database.insert(
"""
INSERT INTO products(code,name,barcode,category,unit,buy_price,sell_price,
                                       stock,min_stock,is_service,description)
                                       VALUES(?,?,?,?,?,?,?,?,?,?,?)
""",
                            codeV, nameV, barcode.getText().trim(), cat.getText().trim(), unitV,
                            Ui.moneyValue(buy), Ui.moneyValue(sell), 0, parseIntSafe(minStock.getText()),
                            service.isSelected() ? 1 : 0, desc.getText());
                    AuthService.log("ثبت کالا", "کالای جدید: " + codeV + " - " + nameV);
                } else {
                    Database.update(
"""
UPDATE products SET code=?, name=?, barcode=?, category=?, unit=?,
                                       buy_price=?, sell_price=?, min_stock=?, is_service=?, description=?
                                       WHERE id=?
""",
                            codeV, nameV, barcode.getText().trim(), cat.getText().trim(), unitV,
                            Ui.moneyValue(buy), Ui.moneyValue(sell), parseIntSafe(minStock.getText()),
                            service.isSelected() ? 1 : 0, desc.getText(), existing.id);
                    AuthService.log("ویرایش کالا", "ویرایش کالا " + codeV + " - " + nameV);
                }
                stage.close();
                refresh();
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });
        HBox btns = new HBox(8, save, cancel);
        btns.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        stage.setScene(new Scene(v, 540, 620));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    // ================= حذف =================

    private void deleteSelected() {
        M.Product p = selected();
        if (p == null) { Dialogs.info("ابتدا یک کالا را از جدول انتخاب کنید."); return; }
        long invItems = 0, purItems = 0, moves = 0;
        try {
            invItems = Database.scalarLong("SELECT COUNT(*) FROM invoice_items WHERE product_id=?", p.id);
            purItems = Database.scalarLong("SELECT COUNT(*) FROM purchase_items WHERE product_id=?", p.id);
            moves = Database.scalarLong("SELECT COUNT(*) FROM stock_moves WHERE product_id=?", p.id);
        } catch (Exception e) { Dialogs.error(e); return; }
        if (invItems > 0 || purItems > 0 || moves > 0) {
            Dialogs.error("حذف کالا امکان‌پذیر نیست", new RuntimeException(
                    "کالای «" + nz(p.code) + " - " + nz(p.name) + "» در اسناد قبلی استفاده شده است ("
                            + Fmt.fa(String.valueOf(invItems)) + " ردیف فاکتور، "
                            + Fmt.fa(String.valueOf(purItems)) + " ردیف خرید و "
                            + Fmt.fa(String.valueOf(moves)) + " گردش انبار). "
                            + "برای حفظ صحت اطلاعات حسابداری، کالاهایی که سابقه فاکتور، خرید یا گردش انبار دارند قابل حذف نیستند."));
            return;
        }
        if (!Dialogs.confirm("آیا از حذف کالای «" + nz(p.code) + " - " + nz(p.name) + "» مطمئن هستید؟")) return;
        try {
            Database.update("DELETE FROM products WHERE id=?", p.id);
            AuthService.log("حذف کالا", "حذف کالا " + nz(p.code) + " - " + nz(p.name));
            refresh();
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }

    // ================= اصلاح موجودی انبار =================

    private void showStockAdjust() {
        Stage stage = new Stage();
        stage.setTitle("اصلاح موجودی انبار");

        ComboBox<M.Product> product = new ComboBox<>(FXCollections.observableArrayList(loadProducts()));
        product.setMaxWidth(320);
        product.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? null : p.code + " - " + p.name + " (موجودی: " + p.stock + ")");
            }
        });
        product.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? null : p.code + " - " + p.name + " (موجودی: " + p.stock + ")");
            }
        });
        ComboBox<String> direction = new ComboBox<>(FXCollections.observableArrayList(
                "ورود دستی", "خروج دستی", "اصلاح شمارش"));
        direction.getSelectionModel().selectFirst();
        TextField qty = Ui.field("تعداد (برای اصلاح شمارش: موجودی جدید شمارش‌شده)");
        TextField unitCost = Ui.moneyField("بهای واحد - اختیاری (تومان)");
        TextField note = Ui.field("توضیح / علت اصلاح");

        GridPane g = Ui.form();
        int r = 0;
        r = Ui.row(g, r, "کالا:", product);
        r = Ui.row(g, r, "جهت:", direction);
        r = Ui.row(g, r, "تعداد:", qty);
        r = Ui.row(g, r, "بهای واحد:", unitCost);
        r = Ui.row(g, r, "توضیح:", note);

        Button save = Ui.btnPrimary("ثبت اصلاح");
        Button cancel = Ui.btn("انصراف");
        cancel.setOnAction(e -> stage.close());
        save.setOnAction(e -> {
            M.Product p = product.getValue();
            if (p == null) { Dialogs.info("کالا را انتخاب کنید."); return; }
            String dirLabel = direction.getValue();
            int q = parseIntSafe(qty.getText());
            if ("اصلاح شمارش".equals(dirLabel)) {
                if (q < 0) { Dialogs.info("موجودی شمارش‌شده نمی‌تواند منفی باشد."); return; }
            } else if (q <= 0) { Dialogs.info("تعداد باید عددی بزرگ‌تر از صفر باشد."); return; }
            long cost = Ui.moneyValue(unitCost);
            String noteV = note.getText() == null ? "" : note.getText().trim();
            String dbDir = "ورود دستی".equals(dirLabel) ? "in" : "خروج دستی".equals(dirLabel) ? "out" : "adjust";
            try {
                Database.begin();
                try {
                    int newStock;
                    int moveQty;
                    if ("in".equals(dbDir)) {
                        newStock = p.stock + q;
                        moveQty = q;
                    } else if ("out".equals(dbDir)) {
                        if (q > p.stock)
                            throw new RuntimeException("موجودی کافی نیست: موجودی فعلی " + p.stock + " " + nz(p.unit) + " است.");
                        newStock = p.stock - q;
                        moveQty = q;
                    } else {
                        newStock = q;
                        moveQty = q - p.stock; // دلتای علامت‌دار برای اصلاح شمارش
                    }
                    Database.update("UPDATE products SET stock=? WHERE id=?", newStock, p.id);
                    Database.insert(
"""
INSERT INTO stock_moves(product_id,direction,qty,unit_cost,ref_type,ref_id,date_g,date_j,note)
                                       VALUES(?,?,?,?,?,?,?,?,?)
""",
                            p.id, dbDir, moveQty, cost, "manual", 0,
                            LocalDate.now().toString(), Jalali.today(), noteV);
                    Database.commit();
                    AuthService.log("اصلاح موجودی انبار",
                            "کالا " + p.code + " - " + p.name + " | جهت: " + dirLabel
                                    + " | مقدار حرکت: " + moveQty + " | موجودی جدید: " + newStock
                                    + (noteV.isEmpty() ? "" : " | توضیح: " + noteV));
                    Dialogs.info("اصلاح موجودی با موفقیت ثبت شد.\nموجودی جدید: " + Fmt.fa(String.valueOf(newStock)) + " " + nz(p.unit));
                    stage.close();
                    refresh();
                } catch (Exception ex) {
                    Database.rollback();
                    throw ex;
                }
            } catch (Exception ex) {
                Dialogs.error(ex);
            }
        });
        HBox btns = new HBox(8, save, cancel);
        btns.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(12, g, btns);
        v.setPadding(new Insets(14));
        stage.setScene(new Scene(v, 560, 420));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private List<M.Product> loadProducts() {
        List<M.Product> out = new ArrayList<>();
        for (Map<String, Object> r : Database.rows("SELECT * FROM products ORDER BY code")) out.add(M.Product.from(r));
        return out;
    }

    // ================= تاریخچه انبار =================

    private static String dirLabel(String d) {
        if (d == null) return "";
        return switch (d) {
            case "in" -> "ورود";
            case "out" -> "خروج";
            case "adjust" -> "اصلاح";
            default -> d;
        };
    }

    private static String refTypeLabel(String t) {
        if (t == null) return "";
        return switch (t) {
            case "sale_invoice" -> "فاکتور فروش";
            case "purchase" -> "خرید";
            case "void_invoice" -> "ابطال فاکتور";
            case "invoice_edit" -> "اصلاح فاکتور";
            case "manual" -> "دستی";
            case "void_purchase" -> "ابطال خرید";
            default -> t;
        };
    }

    private void showStockHistory() {
        Stage stage = new Stage();
        stage.setTitle("تاریخچه انبار");

        ComboBox<M.Product> product = new ComboBox<>(FXCollections.observableArrayList(loadProducts()));
        product.setMaxWidth(300);
        product.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? null : p.code + " - " + p.name);
            }
        });
        product.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(M.Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? "همه کالاها" : p.code + " - " + p.name);
            }
        });
        Button showAll = Ui.btnGhost("نمایش همه");
        HBox filter = new HBox(8, Ui.lbl("کالا:"), product, showAll);
        filter.setAlignment(Pos.CENTER_RIGHT);

        TableView<Map<String, Object>> moves = Ui.table();
        TableColumn<Map<String, Object>, String> dateC = Ui.centerCol("تاریخ", m -> Fmt.fa(nz(M.str(m, "date_j"))), 90);
        TableColumn<Map<String, Object>, String> codeC = Ui.centerCol("کد", m -> nz(M.str(m, "code")), 90);
        TableColumn<Map<String, Object>, String> nameC = Ui.col("نام کالا", m -> nz(M.str(m, "name")), 200);
        TableColumn<Map<String, Object>, String> dirC = Ui.centerCol("جهت", m -> dirLabel(M.str(m, "direction")), 70);
        TableColumn<Map<String, Object>, String> qtyC = Ui.centerCol("تعداد", m -> Fmt.fa(String.valueOf(M.lng(m, "qty"))), 80);
        TableColumn<Map<String, Object>, String> refC = Ui.centerCol("نوع مرجع", m -> refTypeLabel(M.str(m, "ref_type")), 110);
        TableColumn<Map<String, Object>, String> noteC = Ui.col("توضیح", m -> nz(M.str(m, "note")), 200);
        moves.getColumns().addAll(dateC, codeC, nameC, dirC, qtyC, refC, noteC);
        moves.setPrefHeight(480);

        reloadHistory(moves, -1);
        product.valueProperty().addListener((o, ov, nv) -> reloadHistory(moves, nv == null ? -1 : nv.id));
        showAll.setOnAction(e -> { product.setValue(null); product.getSelectionModel().clearSelection(); reloadHistory(moves, -1); });

        VBox v = new VBox(10, filter, moves);
        v.setPadding(new Insets(14));
        stage.setScene(new Scene(v, 900, 600));
        stage.getScene().getStylesheets().add(getClass().getResource("/css/firecrm.css").toExternalForm());
        stage.getScene().getRoot().setNodeOrientation(javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
        stage.showAndWait();
    }

    private void reloadHistory(TableView<Map<String, Object>> moves, long productId) {
        String sql = """

                SELECT sm.date_j, p.code, p.name, sm.direction, sm.qty, sm.ref_type, sm.note
                FROM stock_moves sm JOIN products p ON p.id = sm.product_id
                """ + (productId > 0 ? "WHERE sm.product_id=? " : "") + "ORDER BY sm.id DESC LIMIT 500";
        List<Map<String, Object>> rows = productId > 0
                ? Database.rows(sql, productId)
                : Database.rows(sql);
        moves.setItems(FXCollections.observableArrayList(rows));
    }

    // ================= خروجی اکسل =================

    private void exportExcel() {
        FileChooser fc = new FileChooser();
        fc.setTitle("ذخیره خروجی اکسل کالاها");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("فایل اکسل (*.xlsx)", "*.xlsx"));
        fc.setInitialFileName("products.xlsx");
        File f = fc.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (f == null) return;
        try {
            List<Map<String, Object>> rows = new ArrayList<>();
            List<M.Product> src = new ArrayList<>(filtered);
            for (M.Product p : src) {
                Map<String, Object> r = new java.util.LinkedHashMap<>();
                r.put("code", p.code);
                r.put("name", p.name);
                r.put("barcode", p.barcode);
                r.put("category", p.category);
                r.put("unit", p.unit);
                r.put("buy_price", p.buyPrice);
                r.put("sell_price", p.sellPrice);
                r.put("stock", p.stock);
                r.put("min_stock", p.minStock);
                r.put("value", (long) p.stock * p.buyPrice);
                rows.add(r);
            }
            ExportService.excel(rows,
                    new String[]{"کد", "نام", "بارکد", "دسته", "واحد", "قیمت خرید", "قیمت فروش", "موجودی", "حداقل موجودی", "ارزش موجودی"},
                    new String[]{"code", "name", "barcode", "category", "unit", "buy_price", "sell_price", "stock", "min_stock", "value"},
                    new HashSet<>(List.of("buy_price", "sell_price", "value")), f, "products");
            Dialogs.info("خروجی اکسل با موفقیت ذخیره شد:\n" + f.getAbsolutePath());
        } catch (Exception e) {
            Dialogs.error(e);
        }
    }
}
