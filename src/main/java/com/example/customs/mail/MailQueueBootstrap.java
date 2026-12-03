package com.example.customs.mail;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** MQ 模式下启动消费线程。单独一个 Runner，避免 Dispatcher 和 Queue 互相构造依赖。 */
@Component
@ConditionalOnProperty(name = "app.mq.enabled", havingValue = "true")
public class MailQueueBootstrap implements ApplicationRunner {

    private final RabbitMailQueue queue;
    private final MailDispatcher dispatcher;

    public MailQueueBootstrap(RabbitMailQueue queue, MailDispatcher dispatcher) {
        this.queue = queue;
        this.dispatcher = dispatcher;
    }

    @Override
    public void run(ApplicationArguments args) {
        queue.startConsumer(dispatcher);
    }
}
