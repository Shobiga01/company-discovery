package com.onboarding.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OnboardingMcpApplication {

    public static void main(String[] args) {
        SpringApplication.run(OnboardingMcpApplication.class, args);
    }
}
