package com.bilibili.backend.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 配置：视频分片合并使用异步消息处理。
 *
 * <p>主流程：complete 接口发送合并消息 -> CompleteConsumer 合并分片并创建视频；
 * 合并失败的消息进入死信队列，由 CompleteDlxConsumer 标记上传会话为 failed。</p>
 */
@Configuration
public class RabbitMQConfig {

    /** 视频合并主队列/交换机/路由键 */
    public static final String COMPLETE_QUEUE = "video.complete.queue";
    public static final String VIDEO_EXCHANGE = "video.exchange";
    public static final String COMPLETE_ROUTING_KEY = "video.complete";

    // ========== 死信 ==========
    /** 合并失败后的死信交换机/队列/路由键 */
    public static final String COMPLETE_DLX_EXCHANGE = "video.complete.dlx.exchange";
    public static final String COMPLETE_DLX_QUEUE = "video.complete.dlx.queue";
    public static final String COMPLETE_DLX_ROUTING_KEY = "video.complete.dlx";

    /** 合并队列：绑定死信交换机，消费失败的消息不会无限重试 */
    @Bean
    public Queue completeQueue() {
        return QueueBuilder.durable(COMPLETE_QUEUE)
                .withArgument("x-dead-letter-exchange", COMPLETE_DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", COMPLETE_DLX_ROUTING_KEY)
                .build();
    }

    /** 视频交换机 */
    @Bean
    public DirectExchange videoExchange() {
        return new DirectExchange(VIDEO_EXCHANGE, true, false);
    }

    /** 合并队列绑定到视频交换机 */
    @Bean
    public Binding completeBinding() {
        return BindingBuilder
                .bind(completeQueue())
                .to(videoExchange())
                .with(COMPLETE_ROUTING_KEY);
    }

    // ---------- 死信交换机 / 队列 / 绑定 ----------
    /** 死信交换机 */
    @Bean
    public DirectExchange completeDlxExchange() {
        return new DirectExchange(COMPLETE_DLX_EXCHANGE, true, false);
    }

    /** 死信队列 */
    @Bean
    public Queue completeDlxQueue() {
        return QueueBuilder.durable(COMPLETE_DLX_QUEUE).build();
    }

    /** 死信队列绑定 */
    @Bean
    public Binding completeDlxBinding() {
        return BindingBuilder
                .bind(completeDlxQueue())
                .to(completeDlxExchange())
                .with(COMPLETE_DLX_ROUTING_KEY);
    }

    /**
     * 使用 JSON 序列化消息体，否则 Dtos.CompleteMessage（record）无法被
     * SimpleMessageConverter 发送，会报 only supports String, byte[] and Serializable。
     */
    @Bean
    public Jackson2JsonMessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
