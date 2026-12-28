package com.ruoyi.messaging;

import com.ruoyi.system.mapper.ProcurementEventMapper;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Only committed events leave the outbox. The consumer can only project a notification, never settle a bill. */
@Component
@EnableScheduling
public class ProcurementNotifications {
    private static final Logger LOG = LoggerFactory.getLogger(ProcurementNotifications.class);
    static final String EXCHANGE = "wuye.business";
    static final String QUEUE = "wuye.business.notifications";
    static final String ROUTE = "business.changed";
    private final ProcurementEventMapper events;
    private final Broker broker;

    public ProcurementNotifications(ProcurementEventMapper events, ObjectProvider<Broker> broker) {
        this.events = events;
        this.broker = broker.getIfAvailable();
    }

    @Scheduled(fixedDelayString = "${wuye.poll-delay:2000}")
    public void dispatch() {
        for (String id : events.pending()) {
            try {
                if (broker == null) events.deliver(id);
                else broker.publish(id);
                events.sent(id);
            } catch (Exception failed) {
                events.retry(id);
                LOG.warn("业务通知 {} 暂未投递，已安排重试 ({})", id, failed.getClass().getSimpleName());
                if (failed instanceof InterruptedException) Thread.currentThread().interrupt();
                break;
            }
        }
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void expireDelivered() {
        events.cleanSent();
        events.cleanOldNotices();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "wuye.mq-enabled", havingValue = "true")
    static class Broker {
        private final RabbitTemplate template;
        private final ProcurementEventMapper events;

        Broker(RabbitTemplate template, ProcurementEventMapper events) {
            this.template = template;
            this.events = events;
        }

        @Bean
        Declarables businessTopology() {
            var exchange = new DirectExchange(EXCHANGE, true, false);
            var queue = QueueBuilder.durable(QUEUE).deadLetterExchange("").deadLetterRoutingKey(QUEUE + ".dead").build();
            return new Declarables(exchange, queue, QueueBuilder.durable(QUEUE + ".dead").build(),
                    BindingBuilder.bind(queue).to(exchange).with(ROUTE));
        }

        void publish(String id) throws Exception {
            var data = new CorrelationData(id);
            Message event = MessageBuilder.withBody(id.getBytes(StandardCharsets.UTF_8))
                    .setContentType(MessageProperties.CONTENT_TYPE_TEXT_PLAIN)
                    .setMessageId(id).setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
            template.send(EXCHANGE, ROUTE, event, data);
            var confirm = data.getFuture().get(5, TimeUnit.SECONDS);
            if (!confirm.isAck() || data.getReturned() != null) throw new IllegalStateException("RabbitMQ 未确认投递");
        }

        @RabbitListener(queues = QUEUE)
        public void receive(Message message) {
            String id = new String(message.getBody(), StandardCharsets.UTF_8);
            if (!id.matches("[0-9a-f-]{36}")) throw new IllegalArgumentException("业务通知标识无效");
            events.deliver(id);
        }
    }
}
