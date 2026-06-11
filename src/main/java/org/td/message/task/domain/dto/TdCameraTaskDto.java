package org.td.message.task.domain.dto;


import lombok.Data;


/**
 * (TdCameraTask)表实体类
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
@Data
public class TdCameraTaskDto {

    private Integer cameraTaskId;

    private Long cameraId;

    private String taskName;

    private String taskType;

    private Integer taskStatus;

    private String taskId;

    private Integer pageNum=1;

    private Integer pageSize=10;


}

