package com.manhnv.capstonebakerai.catalog.service;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Locale;

@Component
public class IngredientNormalizer {

    /**
     * Khoá so tên của Ingredient, Tool, Unit, Category và alias: GIỮ DẤU.
     * Chuẩn hoá Unicode về NFC, chữ thường, ký tự đặc biệt thành dấu cách, gộp khoảng trắng.
     * "Bột-mì  (đa dụng)" -> "bột mì đa dụng"; "bơ" và "bò" là hai khoá khác nhau.
     */
    public String canonical(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return Normalizer.normalize(value.trim(), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    /**
     * Tên để lưu: chuẩn hoá Unicode về NFC, bỏ khoảng trắng đầu cuối, gộp khoảng trắng; giữ hoa thường và dấu câu.
     */
    public String tidy(String value) {
        if (value == null) {
            return null;
        }
        return Normalizer.normalize(value, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ");
    }

    /**
     * Khoá tìm kiếm KHÔNG DẤU: bỏ dấu tiếng Việt, chữ thường, ký tự đặc biệt thành dấu cách, gộp khoảng trắng.
     * Chỉ dùng cho tìm kiếm gần đúng (gợi ý nguyên liệu); so trùng và khớp tên catalog dùng {@link #canonical}.
     */
    public String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String noDiacritics = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');

        return noDiacritics
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }
}
