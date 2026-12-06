package com.bilibili.backend.mq;

import com.bilibili.backend.config.RabbitMQConfig;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UploadSessionEntity;
import com.bilibili.backend.mapper.UploadSessionMapper;
import com.bilibili.backend.service.VideoService;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 视频合并消费者：
 * 从合并队列取出 uploadId，合并分片、创建视频记录并更新上传会话状态。
 * 处理失败时 negative ack 且不重回队列，由死信消费者统一标记失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompleteConsumer {

    private final VideoService videoService;
    private final UploadSessionMapper uploadSessionMapper;

    /**
     * 监听合并队列，处理视频合并
     */
    @RabbitListener(queues = RabbitMQConfig.COMPLETE_QUEUE)
    public void handleComplete(Dtos.CompleteMessage message, Channel channel, Message msg) {
        String uploadId = message.uploadId();
        Long userId = message.userId();

        log.info("收到合并任务: uploadId={}", uploadId);

        try {
            // 执行合并（耗时操作）
            videoService.completeUpload(uploadId, userId);
            log.info("合并成功: uploadId={}", uploadId);

            // 手动确认消息
            channel.basicAck(msg.getMessageProperties().getDeliveryTag(), false);

        } catch (Exception e) {
            log.error("合并失败: uploadId={}", uploadId, e);

            try {
                // 拒绝消息，不重新入队（避免死循环）
                channel.basicNack(msg.getMessageProperties().getDeliveryTag(), false, false);

            } catch (IOException ex) {
                log.error("处理失败消息异常", ex);
            }
        }
    }
}
