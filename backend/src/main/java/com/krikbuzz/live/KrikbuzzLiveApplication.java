package com.krikbuzz.live;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Excludes UserDetailsServiceAutoConfiguration so Spring Security never generates a default
 * in-memory login password over our stateless JWT authentication.
 * Excludes RedisAutoConfiguration so single-instance deployments boot cleanly without Redis;
 * RedisPubSubConfig enables Redis Pub/Sub explicitly when krikbuzz.redis.enabled=true.
 */
@SpringBootApplication(exclude = {
        UserDetailsServiceAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
})
@EnableScheduling
@EnableAsync
public class KrikbuzzLiveApplication {

    public static void main(String[] args) {
        SpringApplication.run(KrikbuzzLiveApplication.class, args);
    }
}
