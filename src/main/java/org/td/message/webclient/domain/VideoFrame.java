package org.td.message.webclient.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 视频帧实体
 * @since : 2025-08-29
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class VideoFrame implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    //上传视频帧apiURL
    private String url;
    //客户端ID
    private String sourceId;
    //模式
    private String mode;
    //视频帧序号
    private Long  frameId;
    //时间戳
    private String timestamp;
    //视频帧数据
    private byte[] frameData;
    //是否活体检测
    private Boolean useLiveness;
    //人体识别
    private Boolean use_person_detection;

    //流Id，用于目标检测
    private String streamId;



}
