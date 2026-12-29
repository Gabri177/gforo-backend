package com.yugao.service.builder;

/**
 * 从信里那张卡片后面探出头来的小动物，和网站头像是同一批。
 * 是用一格一格的底色拼的，不是图片：信里“一张图加几行字”很容易被当成垃圾邮件，测下来分数会涨三分多（满五分就算）。
 */
enum MailAnimal {

    /** 戴安全帽的熊，来盖楼的 */
    BEAR {
        @Override
        String html() {
            String ear = shape(18, 19, "#a8714a", "12px 10px 0 0", "");
            String helmet = shape(52, 23, "#ffca33", "26px 26px 0 0 / 22px 22px 0 0", shape(12, 23, "#f0b30f", "5px 5px 0 0", "")) + shape(62, 6, "#dc9c00", "4px 4px 3px 3px", "");
            String eye = shape(8, 9, "#2b2420", "50%", "");
            String muzzle = shape(30, 22, "#ecd3b4", "15px 15px 0 0 / 13px 13px 0 0", under(6, shape(11, 7, "#2b2420", "5px 5px 6px 6px", "")));
            return row("bottom", ear, helmet, ear)
                    + row("top", shape(98, 28, "#a8714a", "0", row("top", under(4, eye), gap(7), under(6, muzzle), gap(7), under(4, eye))));
        }
    },
    /** 猫头鹰，眼睛睁得大大的，看着钥匙 */
    OWL {
        @Override
        String html() {
            String eye = shape(36, 36, "#f6e6cc", "50%", shape(26, 26, "#ffc22e", "50%", shape(14, 14, "#2b2420", "50%", shape(5, 5, "#ffffff", "50%", ""))));
            String beak = shape(9, 11, "#ef8a2c", "4px 4px 9px 9px", "");
            return row("bottom", shape(27, 13, "#7f5b3f", "3px 27px 0 0 / 3px 13px 0 0", ""), gap(40), shape(27, 13, "#7f5b3f", "27px 3px 0 0 / 13px 3px 0 0", ""))
                    + row("top", shape(94, 47, "#9a7350", "0", row("top", under(7, eye), under(30, beak), under(7, eye))));
        }
    },
    /** 企鹅，送信来的 */
    PENGUIN {
        @Override
        String html() {
            String eye = shape(8, 9, "#2b2420", "50%", "");
            String left = shape(31, 35, "#fffdf8", "20px 14px 0 0 / 20px 18px 0 0", under(12, eye));
            String right = shape(31, 35, "#fffdf8", "14px 20px 0 0 / 18px 20px 0 0", under(12, eye));
            String beak = shape(14, 21, "#fffdf8", "0", under(4, shape(14, 8, "#f29a2e", "6px 6px 8px 8px", "")));
            return row("top", shape(94, 55, "#3b4a63", "47px 47px 0 0 / 42px 42px 0 0", row("top", under(20, left), under(34, beak), under(20, right))));
        }
    },
    /** 青蛙，绿灯：一切正常 */
    FROG {
        @Override
        String html() {
            String eye = shape(31, 24, "#7cc267", "16px 16px 0 0 / 17px 17px 0 0", under(6, shape(18, 18, "#ffffff", "50%", shape(9, 9, "#2b2420", "50%", ""))));
            String cheek = shape(11, 6, "#f3a08e", "50%", "");
            String smile = "<div style=\"width:24px;height:9px;border-bottom:3px solid #2f6b33;border-radius:0 0 13px 13px / 0 0 11px 11px;font-size:0;line-height:0;\"></div>";
            return row("bottom", eye, gap(18), eye)
                    + row("top", shape(96, 29, "#7cc267", "9px 9px 0 0", row("top", under(9, cheek), gap(10), under(5, smile), gap(10), under(9, cheek))));
        }
    };

    abstract String html();

    private static final String BLANK = "font-size:0;line-height:0;";

    /** 一块有颜色的形状，里面的东西居中 */
    private static String shape(int width, int height, String color, String radius, String inside) {
        return "<table role=\"presentation\" align=\"center\" cellpadding=\"0\" cellspacing=\"0\"><tr><td width=\"" + width + "\" height=\"" + height + "\" align=\"center\" valign=\"" + (inside.contains("valign=\"top\"") ? "top" : "middle")
                + "\" style=\"width:" + width + "px;height:" + height + "px;background:" + color + ";border-radius:" + radius + ";" + BLANK + "\">" + inside + "</td></tr></table>";
    }

    private static String under(int top, String inside) {
        return "<table role=\"presentation\" align=\"center\" cellpadding=\"0\" cellspacing=\"0\"><tr><td valign=\"top\" style=\"padding-top:" + top + "px;" + BLANK + "\">" + inside + "</td></tr></table>";
    }

    private static String gap(int width) {
        return "<div style=\"width:" + width + "px;" + BLANK + "\"></div>";
    }

    private static String row(String valign, String... cells) {
        StringBuilder row = new StringBuilder("<table role=\"presentation\" align=\"center\" cellpadding=\"0\" cellspacing=\"0\"><tr>");
        for (String cell : cells) row.append("<td valign=\"").append(valign).append("\" style=\"").append(BLANK).append("\">").append(cell).append("</td>");
        return row.append("</tr></table>").toString();
    }
}
