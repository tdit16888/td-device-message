package org.td.message.task.domain.bo;


import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.td.message.task.domain.TaskRules;

import java.util.Date;
import java.util.List;


/**
 * (TdCameraTask)表实体类
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
@Data
public class TdCameraTaskBo {
    //摄像头任务ID
    private Integer cameraTaskId;
    //摄像头ID
    @NotNull(message = "摄像头ID不能为空")
    private Long cameraId;
    //摄像头地址
    @NotNull(message = "摄像头地址不能为空")
    private String cameraUrl;
    //任务名称
    private String taskName;
    //任务类型0人脸识别1目标检测
    private Integer taskType;
    //任务子类型0考勤统计1人员活动进出统计2访客统计
    private String taskChildrenType;

    private Integer taskStatus;

    //类型
    private String classes;

    //规则IDs
    private String ruleIds;

    //fps_limit
    private Integer fpsLimit;

    //规则
    private List<TaskRules> taskRules;

    //流ID
    private String streamId;

}

