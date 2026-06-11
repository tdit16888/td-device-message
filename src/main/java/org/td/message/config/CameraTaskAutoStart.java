package org.td.message.config;

import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.td.common.core.domain.Result;
import org.td.message.task.domain.TaskRules;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.service.TdCameraTaskService;

import java.util.List;

import static org.td.common.core.constant.DataTypeConstants.NO;
import static org.td.common.core.constant.DataTypeConstants.OK;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse自动连接配置
 * @since : 2025-08-28
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class CameraTaskAutoStart {

    private final TdCameraTaskService cameraTaskService;

    @EventListener(ApplicationReadyEvent.class)
    public void startTask() {
        log.info("正在自动启动监控设备的一些任务...");
        //获取所有的任务
        List<TdCameraTask> list = cameraTaskService.list();
        for (TdCameraTask task : list) {
            Integer taskStatus = task.getTaskStatus();
            //启动任务
            if (taskStatus.equals(OK)) {
                TdCameraTaskBo cameraTaskBo = getTdCameraTaskBo(task, taskStatus);
                Result<JSONObject> result = cameraTaskService.startOrEndTask(cameraTaskBo);
                if (Result.isSuccess(result)) {
                    log.info("启动任务成功：{}", task.getTaskName());
                } else {
                    log.error("启动任务失败：{}，错误:{}", task.getTaskName(), result.getMessage());
                    //将任务转为关闭状态
                    task.setTaskStatus(NO);
                    cameraTaskService.updateById(task);
                }
            }
        }
        log.info("自动启动所有监控设备的一些任务完成...");
    }

    private static TdCameraTaskBo getTdCameraTaskBo(TdCameraTask task, Integer taskStatus) {
        TdCameraTaskBo cameraTaskBo = new TdCameraTaskBo();
        cameraTaskBo.setCameraTaskId(task.getCameraTaskId());
        cameraTaskBo.setTaskName(task.getTaskName());
        cameraTaskBo.setTaskType(task.getTaskType());
        cameraTaskBo.setTaskChildrenType(task.getTaskChildrenType());
        cameraTaskBo.setCameraId(task.getCameraId());
        cameraTaskBo.setTaskStatus(taskStatus);
        cameraTaskBo.setCameraUrl(task.getCameraUrl());
        cameraTaskBo.setRuleIds(task.getRuleIds());
        List<TaskRules> list = JSONObject.parseObject(task.getTaskRules(), List.class);
        cameraTaskBo.setTaskRules(list);
        cameraTaskBo.setStreamId(task.getStreamId());
        return cameraTaskBo;
    }
}
