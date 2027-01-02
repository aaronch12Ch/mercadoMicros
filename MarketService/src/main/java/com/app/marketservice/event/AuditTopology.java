package com.app.marketservice.event;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Quien publica también declara las colas, para que no se pierda nada si el consumidor aún no existe. */
@Configuration
@EnableScheduling
public class AuditTopology {

    public static final String exchange = "audit.events";

    /** @return el intercambio donde se publican los cambios. */
    @Bean
    TopicExchange auditExchange() {
        return new TopicExchange(exchange);
    }

    /** @return la cola del historial, con cola de errores. */
    @Bean
    Queue auditQueue() {
        return QueueBuilder.durable("audit.entries").deadLetterExchange("").deadLetterRoutingKey("audit.entries.dead").build();
    }

    /** @return la cola de los mensajes del historial que fallaron. */
    @Bean
    Queue auditDeadQueue() {
        return QueueBuilder.durable("audit.entries.dead").build();
    }

    /** @return el enlace que manda todos los cambios a la cola del historial. */
    @Bean
    Binding auditBinding() {
        return BindingBuilder.bind(auditQueue()).to(auditExchange()).with("audit.#");
    }

    /** @return la cola con la que MarketService se entera de cambios de usuarios. */
    @Bean
    Queue marketUsersQueue() {
        return QueueBuilder.durable("market.users").deadLetterExchange("").deadLetterRoutingKey("market.users.dead").build();
    }

    /** @return la cola de errores de la anterior. */
    @Bean
    Queue marketUsersDeadQueue() {
        return QueueBuilder.durable("market.users.dead").build();
    }

    /** @return el enlace que manda ahí los cambios de usuarios. */
    @Bean
    Binding marketUsersBinding() {
        return BindingBuilder.bind(marketUsersQueue()).to(auditExchange()).with("audit.user.*");
    }
}
