package dev.sdlc.analytics;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.*;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@Profile("infra")
class KafkaConfiguration {
    @Bean
    NewTopic clicks() {
        return TopicBuilder.name("url.clicked.v1").partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic deadLetters() {
        return TopicBuilder.name("url.clicked.dlt.v1").partitions(1).replicas(1).build();
    }

    @Bean
    DefaultErrorHandler clickErrors(KafkaTemplate<String, String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, error) -> new TopicPartition("url.clicked.dlt.v1", 0));
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000, 3));
    }
}
