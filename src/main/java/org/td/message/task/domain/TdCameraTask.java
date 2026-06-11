package org.td.message.task.domain;


import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;


/**
 * (TdCameraTask)表实体类
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
@Data
@TableName("td_camera_task")
public class TdCameraTask {
    //摄像头任务ID
    @TableId(type = IdType.AUTO)
    private Integer cameraTaskId;
    //摄像头ID
    @NotNull(message = "摄像头ID不能为空")
    private Long cameraId;
    //摄像头地址
    private String cameraUrl;
    //websocket服务ID
    private String serverId;
    //关联三方的任务ID
    private String taskId;
    //任务名称
    private String taskName;
    //任务类型0人脸识别1目标检测
    private Integer taskType;
    //任务子类型0考勤统计1人员活动进出统计2访客统计
    private String taskChildrenType;
    //任务状态0关闭1开启
    private Integer taskStatus;
    //规则ID
    private String ruleIds;
    //任务规则
    private String taskRules;
    //流ID
    private String streamId;
    //创建时间
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;
    //创建人
    private String createBy;
    //修改时间
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updateTime;
    //修改人
    private String updateBy;

}

