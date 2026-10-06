package com.analytics.common.datasource;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Gives any service that sets {@code app.datasource-service.url} a ready {@link DataSourceClient},
 * with short timeouts so a slow data source service fails fast instead of piling up requests.
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "app.datasource-service", name = "url")
@EnableConfigurationProperties(DataSourceServiceProperties.class)
public class DataSourceClientAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "dataSourceRestClient")
    RestClient dataSourceRestClient(RestClient.Builder builder, DataSourceServiceProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return builder.baseUrl(properties.url()).requestFactory(requestFactory).build();
    }

    @Bean
    @ConditionalOnMissingBean
    DataSourceClient dataSourceClient(RestClient dataSourceRestClient) {
        return new DataSourceClient(dataSourceRestClient);
    }
}
