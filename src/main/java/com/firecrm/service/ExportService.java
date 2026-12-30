package com.firecrm.service;

import com.firecrm.util.Fmt;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Map;

/** خروجی Excel برای تمام گزارش‌ها (Apache POI — کاملاً آفلاین) */
public final class ExportService {

    private ExportService() {}

    /**
     * خروجی اکسل از ردیف‌های کوئری.
     * @param headers عنوان ستون‌ها
     * @param keys کلیدهای ستون در هر ردیف Map
     * @param moneyKeys کلیدهایی که به‌صورت مبلغ قالب‌بندی می‌شوند
     */
    public static void excel(List<Map<String, Object>> rows, String[] headers, String[] keys,
                             java.util.Set<String> moneyKeys, File file, String sheetName) {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(sheetName == null ? "گزارش" : sheetName);
            sheet.setRightToLeft(true);

            Font hfont = wb.createFont();
            hfont.setBold(true);
            CellStyle hstyle = wb.createCellStyle();
            hstyle.setFont(hfont);

            Row hr = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = hr.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(hstyle);
            }
            int r = 1;
            for (Map<String, Object> row : rows) {
                Row x = sheet.createRow(r++);
                for (int i = 0; i < keys.length; i++) {
                    Object v = row.get(keys[i]);
                    String s;
                    if (moneyKeys.contains(keys[i]) && v instanceof Number n) s = Fmt.money(n.longValue());
                    else s = v == null ? "" : String.valueOf(v);
                    Cell c = x.createCell(i);
                    c.setCellValue(s);
                }
            }
            for (int i = 0; i < headers.length; i++) sheet.setColumnWidth(i, 18 * 256);
            try (FileOutputStream out = new FileOutputStream(file)) {
                wb.write(out);
            }
            AuthService.log("خروجی اکسل", "خروجی گزارش به " + file.getName());
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید فایل اکسل: " + e.getMessage(), e);
        }
    }

    /** خروجی ساده از داده‌های متنی */
    public static void excel(String[][] data, String[] headers, File file, String sheetName) {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(sheetName == null ? "گزارش" : sheetName);
            sheet.setRightToLeft(true);
            Font hfont = wb.createFont();
            hfont.setBold(true);
            CellStyle hstyle = wb.createCellStyle();
            hstyle.setFont(hfont);
            Row hr = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = hr.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(hstyle);
            }
            for (int r = 0; r < data.length; r++) {
                Row x = sheet.createRow(r + 1);
                for (int i = 0; i < data[r].length && i < headers.length; i++) x.createCell(i).setCellValue(data[r][i]);
            }
            for (int i = 0; i < headers.length; i++) sheet.setColumnWidth(i, 18 * 256);
            try (FileOutputStream out = new FileOutputStream(file)) {
                wb.write(out);
            }
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید فایل اکسل: " + e.getMessage(), e);
        }
    }
}
