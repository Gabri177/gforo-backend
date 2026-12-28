package com.yugao.service.business.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.vo.file.UploadFileVO;
import com.yugao.vo.user.SimpleUserVO;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenViewsTest {

    @Test
    void someoneOnAnAnonymousBoardStaysAnonymous() {
        SimpleUserVO hidden = new SimpleUserVO();
        hidden.setAlias(12);
        hidden.setHeaderUrl("/avatars/3.svg#anon");
        assertEquals(new com.yugao.vo.open.Open.User(null, null, null, null, true, 12), OpenViews.user(hidden));
        assertNull(OpenViews.user(null));
    }

    @Test
    void excerptsAreShortPlainAndKeepSecrets() {
        assertEquals("看图 链接 重点 结局是▇▇▇", OpenViews.excerpt("看图 ![](/file/a#1x1) [链接](https://a.b) **重点**\n\n结局是||他是凶手||"));
        String faces = "😀".repeat(300);
        assertEquals("😀".repeat(200) + "…", OpenViews.excerpt(faces));
        // 话题的 # 留着，标题的去掉；表格只剩里面的字
        assertEquals("标题 聊聊 #胶片摄影 snake_case 一 二 1 2", OpenViews.excerpt("## 标题\n聊聊 #胶片摄影 snake_case\n\n| 一 | 二 |\n|---|:-:|\n| 1 | 2 |"));
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () -> OpenViews.excerpt(" ".repeat(50_000) + "x" + "-".repeat(50_000) + "x"));
        assertEquals("", OpenViews.excerpt(null));
    }

    /** 文件名是别人起的，不能把后面的排版弄乱，也不能变成别的链接 */
    @Test
    void fileNamesCannotBreakTheMarkdown() {
        UploadFileVO file = new UploadFileVO();
        file.setFileKey("k");
        file.setName("a](http://evil)[`b`|c.zip");
        file.setSize(9L * 1024 * 1024 + 7);
        file.setImage(false);
        assertEquals("[a)(http://evil)( b  c.zip](/file/k \"9 MB\")", OpenViews.file(file).markdown());
        file.setImage(true);
        file.setWidth(640);
        file.setHeight(480);
        assertEquals("![](/file/k#640x480)", OpenViews.file(file).markdown());
    }

    /** 加了新的通知种类，这里和说明里都要有 */
    @Test
    void everyNoticeHasAName() throws Exception {
        JsonNode said = new ObjectMapper().readTree(OpenViewsTest.class.getResourceAsStream("/open/openapi.json"));
        Set<String> described = new HashSet<>(), real = new HashSet<>();
        said.at("/components/schemas/Notice/properties/type/enum").forEach(one -> described.add(one.asText()));
        for (NotificationTypeEnum type : NotificationTypeEnum.values()) {
            assertNotNull(OpenViews.kind(type.getValue()));
            real.add(OpenViews.kind(type.getValue()));
        }
        assertEquals(real, described);
        assertTrue(real.contains("friend"));
    }

    @Test
    void placesAreReadBackExactly() {
        OpenEvents.Place place = new OpenEvents.Place(1798000000000L, 5, 6, 7, 8);
        assertEquals(place, OpenEvents.Place.parse(place.toString()));
        for (String wrong : new String[]{null, "", "1.2.3.4", "1.2.3.4.5.6", "a.b.c.d.e", "-1.2.3.4.5", "1.2.3.4.99999999999999999999"})
            assertNull(OpenEvents.Place.parse(wrong), String.valueOf(wrong));
    }
}
