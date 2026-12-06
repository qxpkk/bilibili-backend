package com.bilibili.backend.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 生成 SVG 占位头像（data URI）。
 * 数据库没有上传真实头像时使用，保证前端离线也能正常展示。
 */
public final class AvatarUtil {

    private static final String[][] PALETTES = {
        {"#5f7cfa", "#845ef7"}, {"#ff9a76", "#ff6b81"}, {"#36c1e8", "#5c6bff"},
        {"#f6c453", "#f08a24"}, {"#33c7a6", "#149a86"}, {"#f783ac", "#d6336c"},
        {"#748ffc", "#4263eb"}, {"#a78bfa", "#7c3aed"}, {"#22c1c3", "#3f5efb"}
    };

    private AvatarUtil() {
    }

    /** 生成 SVG 占位头像 data URI */
    public static String generate(String name, long seed) {
        String[] colors = PALETTES[(int) Math.abs(seed) % PALETTES.length];
        String text = escape(name == null || name.isBlank() ? "B" : name.trim().substring(0, 1));
        String svg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="160" height="160" viewBox="0 0 160 160">
              <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/>
              </linearGradient></defs>
              <circle cx="80" cy="80" r="80" fill="url(#g)"/>
              <text x="80" y="108" fill="#fff" font-family="Microsoft YaHei" font-size="72"
                font-weight="700" text-anchor="middle">%s</text>
            </svg>
            """.formatted(colors[0], colors[1], text);
        return "data:image/svg+xml;base64,"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
