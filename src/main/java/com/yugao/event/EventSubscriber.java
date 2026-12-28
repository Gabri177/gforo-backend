package com.yugao.event;

import com.yugao.domain.event.Event;

import java.util.Map;

/** 谁来办哪些话题的事。新加一种后台的事，写一个这样的组件就行。 */
public interface EventSubscriber {

    /**
     * 话题 → 怎么办。
     * 报错就是没办成，会隔一会儿再试；所以要能再办一次而不多出一份，写数据库的放进 {@link Once}。
     */
    Map<String, Handler> topics();

    @FunctionalInterface
    interface Handler {
        void handle(Event<?> event) throws Exception;
    }
}
