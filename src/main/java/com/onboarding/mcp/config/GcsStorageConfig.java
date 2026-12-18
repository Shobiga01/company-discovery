package com.onboarding.mcp.config;

import com.google.api.gax.core.CredentialsProvider;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("!'${app.prompts.gcs-endpoint:}'.trim().isEmpty()")
public class GcsStorageConfig {

    @Bean
    public CredentialsProvider gcsEmulatorCredentialsProvider() {
        return NoCredentials::getInstance;
    }

    @Bean
    public Storage gcsEmulatorStorage(
            @Value("${app.prompts.gcs-endpoint}") String endpoint,
            @Value("${spring.cloud.gcp.project-id:local-dev}") String projectId
    ) {
        return StorageOptions.newBuilder()
                .setHost(endpoint)
                .setProjectId(projectId)
                .setCredentials(NoCredentials.getInstance())
                .build()
                .getService();
    }
}
