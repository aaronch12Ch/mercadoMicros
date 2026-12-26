package com.app.rewardservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MessagingConfig {

    public static final String exchange = "orders.events";
    public static final String queue = "rewards.orders";
    private static final String dead = "rewards.orders.dead";

    @Bean
    TopicExchange ordersExchange() {
        return new TopicExchange(exchange);
    }

    @Bean
    Queue rewardsQueue() {
        return QueueBuilder.durable(queue).deadLetterExchange("").deadLetterRoutingKey(dead).build();
    }

    /** Lo que falla varias veces espera aquí para revisarlo a mano. */
    @Bean
    Queue rewardsDeadQueue() {
        return QueueBuilder.durable(dead).build();
    }

    @Bean
    Binding rewardsBinding() {
        return BindingBuilder.bind(rewardsQueue()).to(ordersExchange()).with("order.#");
    }
}
