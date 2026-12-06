package com.bilibili.backend.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 生成 SVG 渐变占位封面（data URI），逻辑与前端 src/utils/media.js 对齐。
 */
public final class CoverUtil {

    private static final String[][] PALETTES = {
        {"#5f7cfa", "#845ef7"}, {"#ff9a76", "#ff6b81"}, {"#36c1e8", "#5c6bff"},
        {"#f6c453", "#f08a24"}, {"#33c7a6", "#149a86"}, {"#f783ac", "#d6336c"},
        {"#748ffc", "#4263eb"}, {"#a78bfa", "#7c3aed"}, {"#22c1c3", "#3f5efb"},
        {"#f7b733", "#fc4a1a"}, {"#7f7fd5", "#86a8e7"}, {"#fc466b", "#3f5efb"}
    };

    private CoverUtil() {
    }

    /** 生成 SVG 渐变占位封面 data URI */
    public static String generate(String title, long seed) {
        String[] colors = PALETTES[(int) Math.abs(seed) % PALETTES.length];
        String text = escape(title == null || title.isBlank() ? "B站" : title.trim().substring(0, Math.min(2, title.length())));
        String svg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="480" height="270" viewBox="0 0 480 270">
              <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/>
              </linearGradient></defs>
              <rect width="480" height="270" fill="url(#g)"/>
              <circle cx="%d" cy="%d" r="190" fill="rgba(255,255,255,0.10)"/>
              <text x="240" y="150" fill="rgba(255,255,255,0.92)" font-family="Microsoft YaHei"
                font-size="84" font-weight="700" text-anchor="middle">%s</text>
            </svg>
            """.formatted(colors[0], colors[1], 40 + (seed * 37) % 400, 30 + (seed * 53) % 210, text);
        return "data:image/svg+xml;base64,"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
