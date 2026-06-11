package org.td.message.task.domain.vo;


import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;
import org.td.message.task.domain.TdCameraTask;

import java.util.Date;


/**
 * (TdCameraTask)表实体类
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class TdCameraTaskVo extends TdCameraTask {

    private String type;
    private String source;
    private String config;
    private String status;
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date startedAt;
    private Date pausedAt;
    private Date stoppedAt;
    private Date completedAt;
    private String errorMessage;
    private String errorDetails;
    private String framesProcessed;
    private String facesDetected;
    private String facesRecognized;
    private String currentFps;



}

