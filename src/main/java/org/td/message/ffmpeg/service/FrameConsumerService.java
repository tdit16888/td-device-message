package org.td.message.ffmpeg.service;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description :
 * @since : 2025-08-28
 */
public interface FrameConsumerService {

    /**
     * 处理视频帧
     * @param frameData JPEG格式的帧数据
     * @param timestamp 帧时间戳
     */
    void consume(Long frameId,byte[] frameData, long timestamp, String sessionId,
                 Integer taskType, String childrenType,String streamId);

    Long getFrameSendInterval(String sessionId);

    void cleanVideoSource(String sourceId);
}
