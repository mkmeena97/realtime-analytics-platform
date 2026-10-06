package com.analytics.analyticsservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class ClientConfig {

    /** Client for the data source service, with short timeouts so a slow service fails fast. */
    @Bean
    RestClient dataSourceRestClient(RestClient.Builder builder, AnalyticsProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.datasourceService().connectTimeout());
        requestFactory.setReadTimeout(properties.datasourceService().readTimeout());
        return builder
                .baseUrl(properties.datasourceService().url())
                .requestFactory(requestFactory)
                .build();
    }
}
