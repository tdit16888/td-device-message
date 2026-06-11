package org.td.message.websocket.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 连接初始类
 * @since : 2025-06-25
 */
@Data
public class ConnectionDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    //服务ID
    private String serverId;
    //websocket连接地址
    //@NotNull(message = "websocket连接地址不能为空")
    private String url;

    //@NotNull(message = "摄像头ID不能为空")
    private Long cameraId;

   // @NotNull(message = "摄像头地址不能为空")
    private String cameraUrl;

    //连接类型0人脸识别 1目标检测
   // @NotNull(message = "连接类型不能为空")
    private String type;
    //子类型
    private String subtypes;
    //是否重连
    private boolean retry= false;
    //最大重连次数
    private int maxAttempts=3;
    //重连间隔
    private int retryInterval=10;

}
