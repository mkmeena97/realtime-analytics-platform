package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlGuardTest {

    private final UrlGuard guard = new UrlGuard(false);

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1/data", "http://localhost:8066/datasources", "http://10.1.2.3/", "http://172.16.0.5/",
            "http://192.168.1.10/", "http://169.254.169.254/latest/meta-data/", "http://0.0.0.0/",
            "http://100.64.1.1/", "http://[::1]/", "http://[fd00::1]/", "http://[fe80::1]/",
            "http://[::ffff:127.0.0.1]/", "http://224.0.0.1/", "http://255.255.255.255/"})
    void internalAddressesAreBlocked(String url) {
        assertThatThrownBy(() -> guard.check(url))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("private or internal network");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://8.8.8.8/data", "file:///etc/passwd", "jar:http://8.8.8.8/x!/", "8.8.8.8/data", ""})
    void onlyHttpAndHttpsAreAllowed(String url) {
        assertThatThrownBy(() -> guard.check(url)).isInstanceOf(IngestionException.class);
    }

    @Test
    void credentialsInTheAddressAreRejected() {
        assertThatThrownBy(() -> guard.check("https://user:pass@8.8.8.8/"))
                .hasMessageContaining("authentication settings");
    }

    @Test
    void publicAddressesPass() {
        assertThat(guard.check("https://8.8.8.8/v1/items?page=1").getHost()).isEqualTo("8.8.8.8");
        assertThat(guard.check("http://[2001:4860:4860::8888]/").getHost()).isEqualTo("[2001:4860:4860::8888]");
    }

    @Test
    void privateAddressesCanBeAllowedForDevelopment() {
        assertThat(new UrlGuard(true).check("http://127.0.0.1:9000/data").getPort()).isEqualTo(9000);
    }
}
