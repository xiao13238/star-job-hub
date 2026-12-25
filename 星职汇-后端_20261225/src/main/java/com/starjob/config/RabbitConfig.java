package com.starjob.config;

import com.starjob.common.Constants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 配置：通知队列 + 主题交换机 + JSON 序列化
 */
@Configuration
public class RabbitConfig {

    @Bean
    public Queue noticeQueue() {
        return new Queue(Constants.NOTICE_QUEUE, true);
    }

    @Bean
    public TopicExchange noticeExchange() {
        return new TopicExchange(Constants.NOTICE_EXCHANGE, true, false);
    }

    @Bean
    public Binding noticeBinding(Queue noticeQueue, TopicExchange noticeExchange) {
        return BindingBuilder.bind(noticeQueue)
                .to(noticeExchange)
                .with(Constants.NOTICE_ROUTING_KEY);
    }

    @Bean
    public Jackson2JsonMessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory factory) {
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMessageConverter(jsonMessageConverter());
        return template;
    }
}
