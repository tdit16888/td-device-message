package org.td.message.task.service;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import org.td.common.core.domain.Result;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.domain.dto.TdCameraTaskDto;
import org.td.message.task.domain.vo.TdCameraTaskVo;

import java.io.Serializable;
import java.util.List;

/**
 * (TdCameraTask)表服务接口
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
public interface TdCameraTaskService extends IService<TdCameraTask> {

    IPage<TdCameraTaskVo> queryListByCameraId(TdCameraTaskDto cameraTaskDto);

    boolean addCameraTask(TdCameraTaskBo tdCameraTask);

    boolean updateCameraTask(TdCameraTaskBo tdCameraTask);

    Result<JSONObject> startOrEndTask(TdCameraTaskBo cameraTaskBo);

    boolean checkTaskUnique(TdCameraTaskBo tdCameraTask);

    String deleteTask(List<Integer> idList);

    TdCameraTaskVo queryById(Serializable id);

    boolean checkTaskIsStart(TdCameraTaskBo cameraTaskBo);

    Result<JSONObject> startOrEndIdentificationTask(TdCameraTaskBo cameraTaskBo);

    boolean bindTaskRules(TdCameraTaskBo cameraTaskBo);

    /**
     * 根据摄像头ID和任务类型查询正在运行的任务
     * <p>用于重连时获取任务信息</p>
     *
     * @param cameraId 摄像头ID
     * @param taskType 任务类型
     * @return 正在运行的任务，如果没有则返回null
     */
    TdCameraTask queryRunningTaskByCameraIdAndType(Long cameraId, Integer taskType);

    void disTask(String clientId);
}

