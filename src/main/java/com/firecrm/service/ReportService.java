package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Fmt;
import com.openhtmltopdf.bidi.support.ICUBidiReorderer;
import com.openhtmltopdf.bidi.support.ICUBidiSplitter;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.TextDirection;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.printing.PDFPrintable;
import org.apache.pdfbox.printing.Scaling;

import java.awt.print.PrinterJob;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** تولید، چاپ و پیش‌نمایش فاکتور رسمی با openhtmltopdf (کاملاً آفلاین و راست‌به‌چپ) */
public final class ReportService {

    private static File fontRegular, fontBold, logoFile;

    private ReportService() {}

    // --------------------------------------------------------------- ابزارها

    /** استخراج فایل از داخل JAR به پوشه موقت (برای ثبت فونت و لوگو در موتور PDF) */
    private static File extract(String res, String prefix, String suffix) throws Exception {
        File f = File.createTempFile(prefix, suffix);
        f.deleteOnExit();
        try (InputStream is = ReportService.class.getResourceAsStream(res);
             OutputStream os = new FileOutputStream(f)) {
            if (is == null) throw new RuntimeException("منبع یافت نشد: " + res);
            is.transferTo(os);
        }
        return f;
    }

    private static void ensureAssets() {
        if (fontRegular != null && fontRegular.exists() && fontBold != null && fontBold.exists()) return;
        try {
            fontRegular = extract("/fonts/Vazirmatn-FD-Regular.ttf", "vazir-reg", ".ttf");
            fontBold = extract("/fonts/Vazirmatn-FD-Bold.ttf", "vazir-bold", ".ttf");
            // لوگو در پوشه موقت اختصاصی با نام ثابت ذخیره می‌شود تا با base URI قابل دسترس باشد
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("firecrm-pdf");
            dir.toFile().deleteOnExit();
            logoFile = new File(dir.toFile(), "logo_invoice.png");
            logoFile.deleteOnExit();
            try (InputStream is = ReportService.class.getResourceAsStream("/img/logo_invoice.png");
                 OutputStream os = new FileOutputStream(logoFile)) {
                if (is == null) throw new RuntimeException("منبع یافت نشد: /img/logo_invoice.png");
                is.transferTo(os);
            }
        } catch (Exception e) {
            throw new RuntimeException("خطا در آماده‌سازی فونت/لوگوی فاکتور: " + e.getMessage(), e);
        }
    }

    /** escaping متن کاربر برای HTML */
    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** مبلغ با ارقام فارسی */
    private static String money(long v) { return Fmt.fa(Fmt.money(v)); }

    private static Map<String, String> storeSettings() {
        Map<String, String> st = new HashMap<>();
        try {
            for (Map<String, Object> r : Database.rows("SELECT key,value FROM settings"))
                st.put(String.valueOf(r.get("key")), r.get("value") == null ? "" : String.valueOf(r.get("value")));
        } catch (Exception ignored) { }
        return st;
    }

    // --------------------------------------------------------------- ساخت HTML فاکتور

    private static String buildHtml(M.Invoice inv, List<M.InvoiceItem> items) {
        Map<String, String> st = storeSettings();
        String storeName = st.getOrDefault("store_name", "");
        String storePhone = st.getOrDefault("store_phone", "");
        String storeAddress = st.getOrDefault("store_address", "");
        String econ = st.getOrDefault("store_economic_code", "");

        String custName = "مشتری متفرقه", custPhone = "-", custAddr = "";
        if (inv.customerId > 0) {
            try {
                Map<String, Object> c = Database.row("SELECT * FROM customers WHERE id=?", inv.customerId);
                if (c != null) {
                    custName = String.valueOf(c.get("full_name"));
                    String comp = c.get("company") == null ? "" : String.valueOf(c.get("company")).trim();
                    if (!comp.isEmpty()) custName += " (" + comp + ")";
                    custPhone = c.get("phone") == null || String.valueOf(c.get("phone")).isBlank()
                            ? "-" : String.valueOf(c.get("phone"));
                    custAddr = c.get("address") == null ? "" : String.valueOf(c.get("address"));
                }
            } catch (Exception ignored) { }
        } else if (inv.customerName != null && !inv.customerName.isBlank()) {
            custName = inv.customerName;
        }

        StringBuilder rows = new StringBuilder();
        int i = 1;
        for (M.InvoiceItem it : items) {
            rows.append("<tr>")
                .append("<td class=\"c\">").append(Fmt.fa(String.valueOf(i++))).append("</td>")
                .append("<td>").append(esc(it.name)).append("</td>")
                .append("<td class=\"c\">").append(Fmt.fa(String.valueOf(it.qty))).append("</td>")
                .append("<td class=\"n\">").append(money(it.unitPrice)).append("</td>")
                .append("<td class=\"n\">").append(money(it.lineTotal)).append("</td>")
                .append("</tr>");
        }
        for (int pad = items.size(); pad < 8; pad++) { // ردیف خالی برای پر کردن صفحه
            rows.append("<tr><td class=\"dim\">&#8203;</td><td></td><td></td><td></td><td></td></tr>");
        }

        String notes = inv.notes == null || inv.notes.isBlank() ? "" :
                "<table class=\"box\"><tr><td class=\"lbl\">یادداشت:</td><td>" + esc(inv.notes) + "</td></tr></table>";

        String info = (storePhone.isEmpty() ? "" : "<div>تلفن: " + esc(storePhone) + "</div>")
                + (storeAddress.isEmpty() ? "" : "<div>نشانی: " + esc(storeAddress) + "</div>")
                + (econ.isEmpty() ? "" : "<div>کد اقتصادی: " + esc(econ) + "</div>");

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="fa">
            <head><meta charset="utf-8"/><style>
            @page { size: A4; margin: 11mm 10mm 13mm 10mm; }
            body { direction: rtl; font-family: 'Vazirmatn'; font-size: 10pt; color: #111; margin: 0; }
            table { border-collapse: collapse; width: 100%; }
            .head { margin-bottom: 5mm; }
            .head td { border: 1.1pt solid #111; padding: 3mm 4mm; vertical-align: middle; }
            .shop { font-size: 14pt; font-weight: bold; }
            .sub { font-size: 9pt; color: #333; }
            .titlecell { text-align: center; font-size: 15pt; font-weight: bold; width: 40%; }
            .numcell { font-size: 10pt; width: 26%; text-align: left; direction: rtl; }
            .numcell div { white-space: nowrap; }
            .box td { border: 0.6pt solid #444; padding: 2mm 3mm; }
            .lbl { width: 24mm; font-weight: bold; background: #ececec; }
            .items { margin-top: 5mm; font-size: 9.5pt; }
            .items th { border: 0.6pt solid #222; background: #d9d9d9; padding: 2mm 1mm; font-size: 9.5pt; }
            .items td { border: 0.6pt solid #555; padding: 1.8mm 2mm; }
            .c { text-align: center; }
            .n { text-align: left; }
            .dim { color: #aaa; }
            .tot { margin-top: 5mm; width: 62%; }
            .tot td { border: 0.6pt solid #444; padding: 1.8mm 3mm; }
            .tot .lab { font-weight: bold; width: 60%; background: #f3f3f3; }
            .tot .val { text-align: left; }
            .grand td { background: #d9d9d9; font-weight: bold; font-size: 11pt; }
            .foot { margin-top: 7mm; text-align: center; font-size: 9pt; color: #333; }
            </style></head>
            <body>

            <table class="head">
              <tr>
                <td style="width:40%">
                  <div class="shop">%STORE%</div>
                  <div class="sub">%INFO%</div>
                </td>
                <td class="titlecell">%TITLE%</td>
                <td class="numcell">
                  <div>شماره: <b>%NUM%</b></div>
                  <div>تاریخ: <b>%DATE%</b></div>
                </td>
                <td style="width:21mm; text-align:center"><img src="logo_invoice.png" style="width:18mm"/></td>
              </tr>
            </table>

            <table class="box">
              <tr>
                <td class="lbl">فروشنده</td>
                <td><b>%STORE2%</b></td>
                <td class="lbl">خریدار</td>
                <td><b>%CUST%</b></td>
              </tr>
              <tr>
                <td class="lbl">تلفن</td>
                <td>%SPHONE%</td>
                <td class="lbl">تلفن</td>
                <td>%CPHONE%</td>
              </tr>
              <tr>
                <td class="lbl">نشانی</td>
                <td>%SADDR%</td>
                <td class="lbl">نشانی</td>
                <td>%CADDR%</td>
              </tr>
            </table>

            <table class="items">
              <tr>
                <th style="width:7%">ردیف</th>
                <th style="width:47%">شرح کالا / خدمات</th>
                <th style="width:10%">تعداد</th>
                <th style="width:18%">قیمت واحد (تومان)</th>
                <th style="width:18%">مبلغ کل (تومان)</th>
              </tr>
              %ROWS%
            </table>

            <table class="tot">
              <tr><td class="lab">جمع کل اقلام</td><td class="val">%SUB%</td></tr>
              <tr><td class="lab">تخفیف</td><td class="val">%DISC%</td></tr>
              <tr><td class="lab">مالیات بر ارزش افزوده (٪%TAXR%)</td><td class="val">%TAX%</td></tr>
              <tr class="grand"><td class="lab">مبلغ قابل پرداخت</td><td class="val">%TOTAL%</td></tr>
              <tr><td class="lab">پرداخت‌شده</td><td class="val">%PAID%</td></tr>
              <tr><td class="lab">مانده حساب</td><td class="val">%BAL%</td></tr>
            </table>

            %NOTES%

            <div class="foot">%FOOT%</div>
            </body></html>
            """
            .replace("%STORE%", esc(storeName))
            .replace("%INFO%", info)
            .replace("%TITLE%", inv.isProforma() ? "پیش‌فاکتور فروش" : "فاکتور فروش")
            .replace("%NUM%", esc(String.valueOf(inv.number)))
            .replace("%DATE%", esc(inv.dateJ == null ? "" : inv.dateJ))
            .replace("%STORE2%", esc(storeName))
            .replace("%CUST%", esc(custName))
            .replace("%SPHONE%", esc(storePhone.isEmpty() ? "-" : storePhone))
            .replace("%CPHONE%", esc(custPhone))
            .replace("%SADDR%", esc(storeAddress.isEmpty() ? "-" : storeAddress))
            .replace("%CADDR%", esc(custAddr.isEmpty() ? "-" : custAddr))
            .replace("%ROWS%", rows.toString())
            .replace("%SUB%", money(inv.subtotal) + " تومان")
            .replace("%DISC%", money(inv.discount) + " تومان")
            .replace("%TAXR%", Fmt.fa(String.valueOf(inv.taxRate)))
            .replace("%TAX%", money(inv.taxAmount) + " تومان")
            .replace("%TOTAL%", money(inv.total) + " تومان")
            .replace("%PAID%", money(inv.paid) + " تومان")
            .replace("%BAL%", money(inv.balance) + " تومان")
            .replace("%NOTES%", notes)
            .replace("%FOOT%", esc(storeName.isEmpty() ? "" : storeName + " — ")
                    + "با تشکر از اعتماد شما");
    }

    // --------------------------------------------------------------- رندر PDF

    private static void renderPdf(String html, OutputStream os) {
        ensureAssets();
        try {
            PdfRendererBuilder b = new PdfRendererBuilder();
            b.useFastMode();
            b.withHtmlContent(html, logoFile.getParentFile().toURI().toString());
            b.useFont(fontRegular, "Vazirmatn", 400, FontStyle.NORMAL, true);
            b.useFont(fontBold, "Vazirmatn", 700, FontStyle.NORMAL, true);
            b.defaultTextDirection(TextDirection.RTL);
            b.useUnicodeBidiSplitter(new ICUBidiSplitter.ICUBidiSplitterFactory());
            b.useUnicodeBidiReorderer(new ICUBidiReorderer());
            b.toStream(os);
            b.run();
        } catch (Exception e) {
            throw new RuntimeException("خطا در رندر PDF: " + e.getMessage(), e);
        }
    }

    private static File renderToTemp(M.Invoice inv, List<M.InvoiceItem> items) {
        try {
            File f = File.createTempFile("firecrm-invoice-", ".pdf");
            f.deleteOnExit();
            try (OutputStream os = Files.newOutputStream(f.toPath())) {
                renderPdf(buildHtml(inv, items), os);
            }
            if (f.length() <= 0) throw new RuntimeException("فایل PDF تولید نشد.");
            return f;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید فاکتور: " + e.getMessage(), e);
        }
    }

    private static void safeLog(String action, String detail) {
        try { AuthService.log(action, detail); } catch (Throwable ignored) { }
    }

    // --------------------------------------------------------------- API عمومی

    /** خروجی PDF فاکتور */
    public static String exportPdf(M.Invoice inv, List<M.InvoiceItem> items, File dest) {
        try {
            File parent = dest.getAbsoluteFile().getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (OutputStream os = Files.newOutputStream(dest.toPath())) {
                renderPdf(buildHtml(inv, items), os);
            }
            if (dest.length() <= 0) throw new RuntimeException("فایل PDF تولید نشد.");
            safeLog("خروجی PDF", "فاکتور " + inv.number + " در " + dest.getName());
            return dest.getAbsolutePath();
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید PDF در «" + dest.getAbsolutePath()
                    + "»: " + e.getMessage()
                    + (String.valueOf(e.getMessage()).contains("Access")
                       ? " — ویندوز یا آنتی‌ویروس اجازه نوشتن در این پوشه را نداد؛ پوشه دیگری مثل دسکتاپ را انتخاب کنید." : ""), e);
        }
    }

    /** چاپ فاکتور با نمایش دیالوگ انتخاب چاپگر ویندوز */
    public static void print(M.Invoice inv, List<M.InvoiceItem> items) {
        File pdf = renderToTemp(inv, items);
        Thread t = new Thread(() -> {
            try (PDDocument doc = PDDocument.load(pdf)) {
                PrinterJob job = PrinterJob.getPrinterJob();
                job.setPrintable(new PDFPrintable(doc, Scaling.ACTUAL_SIZE));
                job.setJobName("فاکتور " + inv.number);
                if (job.printDialog()) {
                    job.print();
                    safeLog("چاپ فاکتور", "چاپ فاکتور " + inv.number);
                } else {
                    safeLog("چاپ فاکتور", "چاپ فاکتور " + inv.number + " لغو شد");
                }
            } catch (Exception e) {
                e.printStackTrace();
                safeLog("چاپ فاکتور", "خطا در چاپ فاکتور " + inv.number);
                Platform.runLater(() ->
                        com.firecrm.ui.components.Dialogs.error("چاپ انجام نشد:\n" + e.getMessage(), e));
            }
        }, "firecrm-invoice-print");
        t.setDaemon(false);
        t.start();
    }

    /** پیش‌نمایش فاکتور داخل خود برنامه (بدون نیاز به برنامه PDF خارجی) */
    public static void preview(M.Invoice inv, List<M.InvoiceItem> items) {
        File pdf = renderToTemp(inv, items);
        VBox pages = new VBox(14);
        pages.setPadding(new Insets(12));
        try (PDDocument doc = PDDocument.load(pdf)) {
            org.apache.pdfbox.rendering.PDFRenderer r = new org.apache.pdfbox.rendering.PDFRenderer(doc);
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                java.awt.image.BufferedImage bi = r.renderImageWithDPI(i, 100);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                ImageIO.write(bi, "png", bo);
                ImageView iv = new ImageView(new Image(new ByteArrayInputStream(bo.toByteArray())));
                iv.setFitWidth(700);
                iv.setPreserveRatio(true);
                pages.getChildren().add(iv);
            }
        } catch (Exception e) {
            throw new RuntimeException("خطا در پیش‌نمایش: " + e.getMessage(), e);
        }
        ScrollPane sp = new ScrollPane(pages);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        Stage st = new Stage();
        st.setTitle("پیش‌نمایش " + (inv.isProforma() ? "پیش‌فاکتور" : "فاکتور") + " " + inv.number);
        st.setScene(new Scene(sp, 740, 860));
        st.setAlwaysOnTop(true);
        st.centerOnScreen();
        st.show();
        st.toFront();
        st.requestFocus();
    }
}
