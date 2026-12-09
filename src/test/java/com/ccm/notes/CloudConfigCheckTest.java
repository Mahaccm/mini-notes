package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CloudConfigCheckTest {

    private final CloudConfigCheck check = new CloudConfigCheck();

    @Test
    void cloudProfileListsMissingSettingsByNameOnly() {
        MockEnvironment env = new MockEnvironment().withProperty("DB_PASSWORD", "s3cret-value");
        env.setActiveProfiles("cloud");
        assertThatThrownBy(() -> check.postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INSTANCE_CONNECTION_NAME").hasMessageContaining("DB_NAME")
                .hasMessageContaining("DB_USERNAME")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("s3cret-value"));
    }

    @Test
    void blankValuesCountAsMissing() {
        MockEnvironment env = new MockEnvironment().withProperty("INSTANCE_CONNECTION_NAME", "p:r:i")
                .withProperty("DB_NAME", "n").withProperty("DB_USERNAME", "u").withProperty("DB_PASSWORD", "  ");
        env.setActiveProfiles("cloud");
        assertThatThrownBy(() -> check.postProcessEnvironment(env, null)).hasMessageContaining("DB_PASSWORD");
    }

    @Test
    void completeCloudSettingsAndLocalProfileAreAccepted() {
        MockEnvironment cloud = new MockEnvironment().withProperty("INSTANCE_CONNECTION_NAME", "p:r:i")
                .withProperty("DB_NAME", "n").withProperty("DB_USERNAME", "u").withProperty("DB_PASSWORD", "p");
        cloud.setActiveProfiles("cloud");
        assertThatCode(() -> check.postProcessEnvironment(cloud, null)).doesNotThrowAnyException();

        MockEnvironment local = new MockEnvironment();
        local.setActiveProfiles("local");
        assertThatCode(() -> check.postProcessEnvironment(local, null)).doesNotThrowAnyException();
    }
}
