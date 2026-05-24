package ru.lum1nar.emailservice.service.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaProducer {

    private final KafkaTemplate<String, Long> kafkaTemplate;

    @Value("${app.kafka.topic.email-send:email-send}")
    private String topic;

    public void sendToQueue(Long emailId) {
        kafkaTemplate.send(topic, String.valueOf(emailId), emailId)
                .whenComplete((result, ex) -> {
                    if (ex == null) {
                        log.info("Email #{} поставлен в очередь Kafka, offset={}",
                                emailId, result.getRecordMetadata().offset());
                    } else {
                        log.error("Не удалось поставить email #{} в очередь Kafka: {}",
                                emailId, ex.getMessage(), ex);
                    }
                });
    }
}
