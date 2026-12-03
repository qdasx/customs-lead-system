package com.example.customs.mail;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.DeliverCallback;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * RabbitMQ 适配（app.mq.enabled=true 时启用）。
 *
 * 拓扑：
 *   mail.send       主队列，消费者逐条发送
 *   mail.send.retry 重试队列，30 秒 TTL 到期后自动回到主队列（退避重试）
 *   mail.send.dlq   死信队列，超过最大重试或无法解析的消息落这里，人工排查
 *
 * 说明：这里直接用 amqp-client 而不是 Spring AMQP，是因为本项目只需要三个队列和一对生产/消费，
 * 少一层抽象，依赖也少（Boot 4 的 amqp starter 还没跟上版本）。
 */
@Component
@ConditionalOnProperty(name = "app.mq.enabled", havingValue = "true")
public class RabbitMailQueue {

    private static final Logger log = LoggerFactory.getLogger(RabbitMailQueue.class);
    private static final int RETRY_TTL_MS = 30_000;

    @Value("${app.mq.host:127.0.0.1}")
    private String host;
    @Value("${app.mq.port:5672}")
    private int port;
    @Value("${app.mq.username:guest}")
    private String username;
    @Value("${app.mq.password:guest}")
    private String password;
    @Value("${app.mq.queue:mail.send}")
    private String queue;
    @Value("${app.mq.retry-queue:mail.send.retry}")
    private String retryQueue;
    @Value("${app.mq.dlq:mail.send.dlq}")
    private String dlq;

    private Connection connection;
    private Channel publishChannel;

    @PostConstruct
    void init() {
        try {
            ConnectionFactory factory = new ConnectionFactory();
            factory.setHost(host);
            factory.setPort(port);
            factory.setUsername(username);
            factory.setPassword(password);
            factory.setAutomaticRecoveryEnabled(true);
            connection = factory.newConnection("customs-mail");
            publishChannel = connection.createChannel();
            declareTopology(publishChannel);
            log.info("RabbitMQ 已连接 {}:{}，队列 {}", host, port, queue);
        } catch (Exception e) {
            log.error("RabbitMQ 连接失败 {}:{}：{}", host, port, e.getMessage());
        }
    }

    private void declareTopology(Channel ch) throws Exception {
        Map<String, Object> dlxArgs = new HashMap<>();
        dlxArgs.put("x-dead-letter-exchange", "");
        dlxArgs.put("x-dead-letter-routing-key", dlq);
        ch.queueDeclare(queue, true, false, false, dlxArgs);

        Map<String, Object> retryArgs = new HashMap<>();
        retryArgs.put("x-message-ttl", RETRY_TTL_MS);
        retryArgs.put("x-dead-letter-exchange", "");
        retryArgs.put("x-dead-letter-routing-key", queue);
        ch.queueDeclare(retryQueue, true, false, false, retryArgs);

        ch.queueDeclare(dlq, true, false, false, null);
    }

    public boolean publish(Long messageId) {
        if (publishChannel == null) return false;
        try {
            publishChannel.basicPublish("", queue,
                    com.rabbitmq.client.MessageProperties.PERSISTENT_TEXT_PLAIN,
                    String.valueOf(messageId).getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            log.warn("投递 MQ 失败 messageId={} err={}", messageId, e.getMessage());
            return false;
        }
    }

    public void publishRetry(Long messageId) {
        try {
            if (publishChannel == null) return;
            publishChannel.basicPublish("", retryQueue,
                    com.rabbitmq.client.MessageProperties.PERSISTENT_TEXT_PLAIN,
                    String.valueOf(messageId).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("投递重试队列失败 messageId={} err={}", messageId, e.getMessage());
        }
    }

    public void publishDlq(Long messageId, String reason) {
        try {
            if (publishChannel == null) return;
            publishChannel.basicPublish("", dlq,
                    com.rabbitmq.client.MessageProperties.PERSISTENT_TEXT_PLAIN,
                    (messageId + "|" + (reason == null ? "" : reason)).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("投递死信队列失败 messageId={} err={}", messageId, e.getMessage());
        }
    }

    /** 启动消费线程。消费者用独立 channel（amqp-client 的 channel 不是线程安全的）。 */
    public void startConsumer(MailDispatcher dispatcher) {
        if (connection == null) return;
        Thread thread = new Thread(() -> {
            try {
                Channel ch = connection.createChannel();
                ch.basicQos(1);
                DeliverCallback callback = (tag, delivery) -> {
                    long messageId;
                    try {
                        messageId = Long.parseLong(new String(delivery.getBody(), StandardCharsets.UTF_8).trim());
                    } catch (Exception e) {
                        ch.basicNack(delivery.getEnvelope().getDeliveryTag(), false, false);
                        return;
                    }
                    var result = dispatcher.deliver(messageId);
                    switch (result) {
                        case DELIVERED, SKIPPED -> ch.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
                        case RATE_LIMITED -> {
                            try {
                                Thread.sleep(1500);
                            } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                            }
                            ch.basicNack(delivery.getEnvelope().getDeliveryTag(), false, true);
                        }
                        case FAILED -> {
                            // 失败的消息交给重试队列（TTL 后自动回主队列），不在这里死循环
                            publishRetry(messageId);
                            ch.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
                        }
                    }
                };
                ch.basicConsume(queue, false, callback, tag -> {
                });
                log.info("邮件消费者已启动，监听队列 {}", queue);
            } catch (Exception e) {
                log.error("邮件消费者异常退出：{}", e.getMessage());
            }
        }, "mail-consumer");
        thread.setDaemon(true);
        thread.start();
    }

    @PreDestroy
    void close() {
        try {
            if (publishChannel != null) publishChannel.close();
            if (connection != null) connection.close();
        } catch (Exception ignored) {
        }
    }
}
