package com.yugao.vo.moderation;

import com.yugao.domain.moderation.UserMute;

/** until 是带时区的时间，哪里收到都不会算错。 */
public record MuteVO(String until, String reason) {

    public static MuteVO of(UserMute mute) {
        return new MuteVO(mute.getUntilTime().toInstant().toString(), mute.getReason());
    }
}
