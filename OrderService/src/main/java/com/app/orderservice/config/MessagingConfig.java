package com.app.orderservice.config;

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

    /** @return el intercambio donde se publican los avisos de pedidos. */
    @Bean
    TopicExchange ordersExchange() {
        return new TopicExchange(exchange);
    }

    /** @return la cola que lee RewardService. */
    @Bean
    Queue rewardsQueue() {
        return QueueBuilder.durable(queue).deadLetterExchange("").deadLetterRoutingKey(dead).build();
    }

    /**
     * Lo que falla varias veces espera aquí para revisarlo a mano.
     * @return la cola donde lo que falla varias veces espera para revisarlo a mano.
     */
    @Bean
    Queue rewardsDeadQueue() {
        return QueueBuilder.durable(dead).build();
    }

    /** @return el enlace que manda los avisos de pedidos a esa cola. */
    @Bean
    Binding rewardsBinding() {
        return BindingBuilder.bind(rewardsQueue()).to(ordersExchange()).with("order.#");
    }
}
