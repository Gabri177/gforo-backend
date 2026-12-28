package com.yugao.service.business.connect;

import com.yugao.domain.connect.AppConnection;
import com.yugao.domain.notification.Notification;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.notification.NotificationMapper;
import com.yugao.service.handler.NoticeStream;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/** 连接有了变化，告诉本人。标题存代号，内容存 JSON，由前端按界面语言显示。没发出去不影响连接本身。 */
@Slf4j
@Component
@RequiredArgsConstructor
class ConnectNotifier {

    private final NotificationMapper mapper;
    private final NoticeStream stream;

    /** 新连上一个 */
    void connected(AppConnection connection, String ip) {
        send("CONNECT_NEW", connection, ip == null ? Map.of() : Map.of("ip", ip));
    }

    /** 快到期了 */
    void soon(AppConnection connection, Date due) {
        send("CONNECT_SOON", connection, Map.of("due", due.toInstant().toString()));
    }

    /** 到期了，之前没来得及提醒 */
    void lapsed(AppConnection connection) {
        send("CONNECT_LAPSED", connection, Map.of());
    }

    /** 旧的登录信息被人在别处拿来用，已经断开 */
    void reused(AppConnection connection, String ip) {
        send("CONNECT_REUSED", connection, ip == null ? Map.of() : Map.of("ip", ip));
    }

    private void send(String title, AppConnection connection, Map<String, Object> more) {
        try {
            Map<String, Object> content = new LinkedHashMap<>(more);
            content.put("connection", connection.getId());
            content.put("name", connection.getName());
            Notification not = new Notification();
            not.setSenderId(connection.getUserId());
            not.setTargetId(connection.getUserId());
            not.setType(NotificationTypeEnum.CONNECT);
            not.setTitle(title);
            not.setContent(SerializeUtil.toJson(content));
            not.setEntityType(EntityTypeEnum.NULL);
            not.setEntityId(connection.getId());
            not.setStatus(StatusEnum.NORMAL);
            not.setCreateTime(new Date());
            mapper.insert(not);
            stream.changed(connection.getUserId());
        } catch (RuntimeException e) {
            log.warn("连接 {} 的通知 {} 没发出去", connection.getId(), title, e);
        }
    }
}
