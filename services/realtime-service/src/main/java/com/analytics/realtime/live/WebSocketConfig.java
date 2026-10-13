package com.analytics.realtime.live;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * The live endpoint: {@code /live} (reached by browsers as {@code /api/live} through the gateway).
 * Only the configured origins may connect, and incoming messages are kept tiny because the browser
 * never needs to send anything.
 */
@Configuration
@EnableWebSocket
@EnableScheduling
public class WebSocketConfig implements WebSocketConfigurer {

    public static final String SCHEDULER = "liveTaskScheduler";

    private final LiveWebSocketHandler handler;
    private final LiveProperties properties;
    private final LiveSessions sessions;

    public WebSocketConfig(LiveWebSocketHandler handler, LiveProperties properties, LiveSessions sessions) {
        this.handler = handler;
        this.properties = properties;
        this.sessions = sessions;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/live")
                .setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
    }

    @Bean
    static ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(1024);
        container.setMaxBinaryMessageBufferSize(1024);
        return container;
    }

    @Bean(SCHEDULER)
    static TaskScheduler liveTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("live-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.initialize();
        return scheduler;
    }

    @Scheduled(fixedDelayString = "${app.live.ping-interval:25s}")
    void keepAlive() {
        sessions.pingAll();
    }
}
