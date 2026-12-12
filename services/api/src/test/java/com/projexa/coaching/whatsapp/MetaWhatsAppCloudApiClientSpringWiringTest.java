package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class MetaWhatsAppCloudApiClientSpringWiringTest {

    @Test
    void springSelectsTheConfiguredProductionConstructorWhenHttpTestConstructorExists() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("meta-client-test", Map.of(
                    "app.whatsapp.graph-base-url", "https://graph.facebook.com"
                ))
            );
            context.register(MetaWhatsAppCloudApiClient.class);
            context.refresh();

            assertNotNull(context.getBean(MetaWhatsAppCloudApiClient.class));
        }
    }
}
