package com.onboarding.mcp.config;

import com.onboarding.mcp.research.LlmEnrichmentOutput;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.StructuredOutputValidationAdvisor;
import org.springframework.ai.util.JacksonUtils;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;


@Configuration
public class AiConfig {

    public static final int VALIDATION_ADVISOR_ORDER = 100;


    public static class EnrichmentPromptResources {

        private String system;
        private String user;

        protected EnrichmentPromptResources() {
        }

        public EnrichmentPromptResources(String system, String user) {
            this.system = system;
            this.user = user;
        }

        public String system() {
            return system;
        }

        public String user() {
            return user;
        }
    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder
                .defaultAdvisors(SimpleLoggerAdvisor.builder().build())
                .build();
    }

    @Bean
    public StructuredOutputValidationAdvisor enrichmentValidationAdvisor() {
        return StructuredOutputValidationAdvisor.builder()
                .outputJsonSchema(buildNullableCompanySchema())
                .maxRepeatAttempts(1)
                .advisorOrder(VALIDATION_ADVISOR_ORDER)
                .build();
    }


    private String buildNullableCompanySchema() {
        JsonMapper mapper = JacksonUtils.getDefaultJsonMapper();
        ObjectNode root = (ObjectNode) mapper.readTree(JsonSchemaGenerator.generateForType(LlmEnrichmentOutput.class));
        JsonNode companyProps = root.path("properties").path("company").path("properties");
        if (companyProps instanceof ObjectNode propsObj) {
            for (String field : List.copyOf(propsObj.propertyNames())) {
                if ("domain".equals(field)) {
                    continue;
                }
                JsonNode propNode = propsObj.get(field);
                if (propNode instanceof ObjectNode propObj) {
                    if (propObj.has("enum")) {
                        ArrayNode anyOf = mapper.createArrayNode();
                        anyOf.add(propObj.deepCopy());
                        anyOf.add(mapper.createObjectNode().put("type", "null"));
                        propsObj.set(field, mapper.createObjectNode().set("anyOf", anyOf));
                    } else if (propObj.has("type") && propObj.get("type").isString()) {
                        ArrayNode types = mapper.createArrayNode();
                        types.add(propObj.get("type").asString());
                        types.add("null");
                        propObj.set("type", types);
                    }
                }
            }
        }
        return mapper.writeValueAsString(root);
    }

    @Bean
    @RefreshScope
    public EnrichmentPromptResources enrichmentPrompts(
            @Value("${app.prompts.location}enrichment/system.${app.prompts.version}.st") Resource systemPrompt,
            @Value("${app.prompts.location}enrichment/user.${app.prompts.version}.st") Resource userPrompt
    ) {
        try {
            return new EnrichmentPromptResources(
                    systemPrompt.getContentAsString(StandardCharsets.UTF_8),
                    userPrompt.getContentAsString(StandardCharsets.UTF_8)
            );
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load enrichment prompt templates", ex);
        }
    }
}
