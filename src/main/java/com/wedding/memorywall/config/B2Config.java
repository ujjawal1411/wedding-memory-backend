package com.wedding.memorywall.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

@Configuration
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "b2", matchIfMissing = true)
@EnableConfigurationProperties(B2Properties.class)
public class B2Config {

    @Bean
    @ConditionalOnExpression("!'${b2.key-id:}'.trim().isEmpty() && !'${b2.app-key:}'.trim().isEmpty()")
    public S3Client s3Client(B2Properties properties) {
        String keyId = properties.getKeyId().trim();
        String appKey = properties.getAppKey().trim();
        String rawEndpoint = properties.getEndpoint() == null ? "" : properties.getEndpoint().trim();
        String endpoint = (!rawEndpoint.isEmpty() && !rawEndpoint.startsWith("http://") && !rawEndpoint.startsWith("https://"))
                ? "https://" + rawEndpoint
                : rawEndpoint;
        String region = properties.getRegion() == null || properties.getRegion().isBlank()
                ? "us-west-004"
                : properties.getRegion().trim();

        return S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(keyId, appKey)
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                // Required for Backblaze B2 compatibility with AWS SDK v2 >= 2.30
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }
}
