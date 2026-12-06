package com.bilibili.backend.mq;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.config.RabbitMQConfig;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UploadSessionEntity;
import com.bilibili.backend.mapper.UploadSessionMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 视频合并死信消费者：只记录日志并把上传会话标记为 failed，
 * 不做重试，避免失败消息反复进入死信队列。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompleteDlxConsumer {

    private final UploadSessionMapper uploadSessionMapper;

    @RabbitListener(queues = RabbitMQConfig.COMPLETE_DLX_QUEUE, ackMode = "MANUAL")
    public void handleDeadLetter(Dtos.CompleteMessage message,
                                 Channel channel,
                                 @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        String uploadId = message.uploadId();
        Long userId = message.userId();

        log.error("视频合并进入死信队列, uploadId={}, userId={}", uploadId, userId);

        try {
            // 条件更新：只把处理中/合并中的会话标记失败，绝不覆盖 completed
            uploadSessionMapper.update(null,
                    Wrappers.<UploadSessionEntity>lambdaUpdate()
                            .eq(UploadSessionEntity::getUploadId, uploadId)
                            .in(UploadSessionEntity::getStatus, java.util.List.of("processing", "merging"))
                            .set(UploadSessionEntity::getStatus, "failed"));
            // TODO: 落库失败记录 / 发告警// 成功才 ack
        } catch (Exception e) {
            log.error("死信处理失败: uploadId={}", uploadId, e);
            // 不再 requeue，ack 掉，避免死循环；靠落库记录补偿
        }
        channel.basicAck(deliveryTag, false);
    }
}
