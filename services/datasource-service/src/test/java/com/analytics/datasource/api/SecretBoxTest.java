package com.analytics.datasource.api;

import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretBoxTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final SecretBox box = new SecretBox(KEY);

    @Test
    void encryptsAndDecrypts() {
        UUID id = UUID.randomUUID();
        String sealed = box.encrypt("s3cr3t-token", id);

        assertThat(sealed).startsWith("v1:").doesNotContain("s3cr3t");
        assertThat(box.decrypt(sealed, id)).isEqualTo("s3cr3t-token");
        assertThat(box.encrypt("s3cr3t-token", id)).isNotEqualTo(sealed); // fresh IV every time
    }

    @Test
    void aSecretOnlyOpensForItsOwnSource() {
        String sealed = box.encrypt("token", UUID.randomUUID());
        assertThatThrownBy(() -> box.decrypt(sealed, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aDifferentKeyCannotDecrypt() {
        UUID id = UUID.randomUUID();
        String sealed = box.encrypt("token", id);
        byte[] other = new byte[32];
        other[0] = 1;
        SecretBox otherBox = new SecretBox(Base64.getEncoder().encodeToString(other));
        assertThatThrownBy(() -> otherBox.decrypt(sealed, id)).hasMessageContaining("DATASOURCE_SECRET_KEY");
    }

    @Test
    void missingOrShortKeysStopTheServiceFromStarting() {
        assertThatThrownBy(() -> new SecretBox("")).hasMessageContaining("DATASOURCE_SECRET_KEY");
        assertThatThrownBy(() -> new SecretBox("change-me")).hasMessageContaining("DATASOURCE_SECRET_KEY");
        assertThatThrownBy(() -> new SecretBox(Base64.getEncoder().encodeToString(new byte[16])))
                .hasMessageContaining("32 random bytes");
    }
}
