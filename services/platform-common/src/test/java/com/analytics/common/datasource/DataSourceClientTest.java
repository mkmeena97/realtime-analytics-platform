package com.analytics.common.datasource;

import com.analytics.common.web.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DataSourceClientTest {

    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private MockRestServiceServer server;
    private DataSourceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://datasource");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new DataSourceClient(builder.build());
    }

    @Test
    void sendsTheUsersTokenAndReadsColumns() {
        server.expect(requestTo("http://datasource/datasources/" + ID))
                .andExpect(header("Authorization", "Bearer user-token"))
                .andRespond(withSuccess("""
                        {"id": "%s", "name": "Sales", "status": "READY", "rowCount": 500, "format": "CSV",
                         "columns": [{"name": "region", "type": "TEXT"}, {"name": "revenue", "type": "DECIMAL"}]}
                        """.formatted(ID), MediaType.APPLICATION_JSON));

        SourceInfo info = client.get(ID, "user-token");

        assertThat(info.isReady()).isTrue();
        assertThat(info.rowCount()).isEqualTo(500);
        assertThat(info.columns()).extracting(SourceInfo.Column::type)
                .containsExactly(SourceInfo.ColumnType.TEXT, SourceInfo.ColumnType.DECIMAL);
    }

    @Test
    void ownerLookupsUseTheInternalEndpointWithTheServiceToken() {
        server.expect(requestTo("http://datasource/internal/datasources/" + ID + "?owner=alice"))
                .andExpect(header("Authorization", "Bearer service-token"))
                .andRespond(withSuccess("{\"id\": \"%s\", \"name\": \"Sales\", \"status\": \"READY\", \"columns\": []}"
                        .formatted(ID), MediaType.APPLICATION_JSON));

        assertThat(client.getForOwner(ID, "alice", "service-token").name()).isEqualTo("Sales");
    }

    @Test
    void notFoundStaysNotFound() {
        server.expect(requestTo("http://datasource/datasources/" + ID)).andRespond(withResourceNotFound());

        assertThatThrownBy(() -> client.get(ID, "t")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void serviceErrorsBecomeAClearUnavailableMessage() {
        server.expect(requestTo("http://datasource/datasources/" + ID)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.get(ID, "t"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not reachable");
    }
}
