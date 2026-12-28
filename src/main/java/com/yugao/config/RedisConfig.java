package com.yugao.config;

import org.springframework.boot.autoconfigure.data.redis.ClientResourcesBuilderCustomizer;
import java.time.Duration;
import io.lettuce.core.resource.Delay;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory redisConnectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(redisConnectionFactory);

        // 设置 Key 和 Value 的序列化方式
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());

        return template;
    }

    /** Redis 重启以后，一秒内就连回去。默认越等越久，最长要半分钟。 */
    @Bean
    public ClientResourcesBuilderCustomizer reconnectSoon() {
        return resources -> resources.reconnectDelay(Delay.constant(Duration.ofSeconds(1)));
    }

    /** 收 Redis 的广播，见 PostStream */
    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory redisConnectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisConnectionFactory);
        // 默认每条广播开一个新线程，会乱了先后。收到以后只是转手，一条条来就够快
        ThreadPoolTaskExecutor inOrder = new ThreadPoolTaskExecutor();
        inOrder.setThreadNamePrefix("redis-listener-");
        inOrder.setCorePoolSize(1);
        inOrder.setMaxPoolSize(1);
        inOrder.setDaemon(true);
        inOrder.initialize();
        container.setTaskExecutor(inOrder);
        container.setSubscriptionExecutor(new SimpleAsyncTaskExecutor("redis-subscribe-"));
        return container;
    }

}
