package ru.lum1nar.emailservice.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Value("${app.kafka.topic.email-send:email-send}")
    private String emailSendTopic;

    @Bean
    public NewTopic emailSendTopic() {
        return TopicBuilder.name(emailSendTopic)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
