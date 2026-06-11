package org.td.message.task.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.td.common.core.domain.Result;
import org.td.common.core.utils.BeanCopyUtils;
import org.td.common.core.utils.DateUtils;
import org.td.message.task.domain.TaskRules;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.domain.dto.TdCameraTaskDto;
import org.td.message.task.domain.vo.TdCameraTaskVo;
import org.td.message.task.mapper.TdCameraTaskMapper;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.util.DataBaseUtils;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.service.WebClientService;
import org.td.message.webclient.sse.service.SseClientService;

import java.io.IOException;
import java.io.Serializable;
import java.util.List;

import static com.baomidou.mybatisplus.core.toolkit.ObjectUtils.isNotEmpty;
import static org.td.common.core.constant.DataTypeConstants.OK;
import static org.td.message.common.enums.FunctionType.FACE_DETECTION;

/**
 * (TdCameraTask)表服务实现类
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
@RequiredArgsConstructor
@Service("tdCameraTaskService")
public class TdCameraTaskServiceImpl extends ServiceImpl<TdCameraTaskMapper, TdCameraTask> implements TdCameraTaskService {

    //    private final WebSocketClientManager manager;
//    private final RecognitionTaskService recognitionTaskService;
    private final SseClientService sseClientService;

    private final WebClientService webClientService;


    @Override
    public IPage<TdCameraTaskVo> queryListByCameraId(TdCameraTaskDto cameraTaskDto) {
        Page<TdCameraTask> page = new Page<>(cameraTaskDto.getPageNum(), cameraTaskDto.getPageSize());
        QueryWrapper<TdCameraTask> wrapper = new QueryWrapper<>();
        wrapper.eq(isNotEmpty(cameraTaskDto.getCameraId()),
            "tct.camera_id",cameraTaskDto.getCameraId());
        wrapper.eq(isNotEmpty(cameraTaskDto.getTaskType()),
            "tct.task_type",cameraTaskDto.getTaskType());
        return baseMapper.queryByPage(page,wrapper);
    }

    @Override
    public boolean addCameraTask(TdCameraTaskBo cameraTaskBo) {
        TdCameraTask cameraTask = BeanCopyUtils.copy(cameraTaskBo, TdCameraTask.class);
        //创建任务
        cameraTask.setCreateTime(DateUtils.getNowDate());
        return save(cameraTask);
        //添加父任务
//        JSONObject params = new JSONObject();
//        params.put("name", cameraTaskBo.getTaskName());
//        params.put("source", cameraTaskBo.getCameraUrl());
//        FunctionType type = FunctionType.getType(
//            Integer.parseInt(cameraTaskBo.getTaskType()));
//        params.put("type",type.getValue());//先人脸识别类型
//        JSONObject task = recognitionTaskService.createTask(params);
//        if(isNotEmpty(task)&&task.containsKey("id")){
//            cameraTask.setTaskId(task.getString("id"));
//            cameraTask.setCreateTime(DateUtils.getNowDate());
//            return save(cameraTask);
//        }
    }

    public boolean checkTaskUnique(TdCameraTaskBo tdCameraTask) {
        QueryWrapper<TdCameraTask> wrapper = new QueryWrapper<>();
        wrapper.lambda().eq(TdCameraTask::getCameraId,tdCameraTask.getCameraId());
        wrapper.lambda()
            .apply(DataBaseUtils.findInSet(tdCameraTask.getTaskChildrenType(),"task_children_type"));
        wrapper.lambda().ne(isNotEmpty(tdCameraTask.getCameraTaskId()),
            TdCameraTask::getCameraTaskId,tdCameraTask.getCameraTaskId());
        return exists( wrapper);
    }

    @Override
    public String deleteTask(List<Integer> idList) {
        idList.forEach(id -> {
            TdCameraTask task = getById(id);
            if(isNotEmpty(task)){
                //删除父任务
//                JSONObject param = new JSONObject();
//                param.put("task_id", task.getTaskId());
//                recognitionTaskService.deleteTask(param);
                //删除sse连接
                sseClientService.disconnectByClientId(task.getCameraId()+"_"+task.getTaskType());
                //删除子任务
                removeById(id);
            }
        });
        idList.stream().map(id -> {
            TdCameraTask cameraTask = new TdCameraTask();
            cameraTask.setCameraTaskId(id);
            return cameraTask;
        }).forEach(this::removeById);
        return "";
    }

    @Override
    public TdCameraTaskVo queryById(Serializable id) {
        return baseMapper.queryById(id);
    }

    @Override
    public boolean checkTaskIsStart(TdCameraTaskBo cameraTaskBo) {
        QueryWrapper<TdCameraTask> wrapper = new QueryWrapper<>();
        wrapper.lambda().eq(TdCameraTask::getCameraTaskId,cameraTaskBo.getCameraTaskId());
        wrapper.lambda().eq(TdCameraTask::getTaskStatus,OK);
        return exists(wrapper);
    }

    @Override
    public Result<JSONObject> startOrEndIdentificationTask(TdCameraTaskBo cameraTaskBo) {
        return null;
    }

    @Override
    public boolean bindTaskRules(TdCameraTaskBo cameraTaskBo) {
        TdCameraTask cameraTask = getById(cameraTaskBo.getCameraTaskId());
        if(isNotEmpty(cameraTask)){
            cameraTask.setRuleIds(cameraTaskBo.getRuleIds());
            List<TaskRules> taskRules = cameraTaskBo.getTaskRules();
            String jsonString = JSONObject.toJSONString(taskRules);
            cameraTask.setTaskRules(jsonString);
            return updateById(cameraTask);
        }
        return false;
    }

    @Override
    public boolean updateCameraTask(TdCameraTaskBo cameraTaskBo) {
        TdCameraTask cameraTask = BeanCopyUtils.copy(cameraTaskBo, TdCameraTask.class);
        cameraTask.setUpdateTime(DateUtils.getNowDate());
        return updateById(cameraTask);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<JSONObject> startOrEndTask(TdCameraTaskBo cameraTaskBo) {
        Integer taskStatus = cameraTaskBo.getTaskStatus();
        Integer cameraTaskId = cameraTaskBo.getCameraTaskId();
        Long cameraId = cameraTaskBo.getCameraId();
        Integer taskType = cameraTaskBo.getTaskType();
        String clientId = cameraId+"_"+taskType;
        //更新任务状态
        TdCameraTask cameraTask = new TdCameraTask();
        if(taskStatus.equals(OK)){ //开启任务和创建任务
            //开启连接sse
            SseConnection sseConnection = new SseConnection();
            sseConnection.setTaskId(cameraTaskId);
            sseConnection.setCameraUrl(cameraTaskBo.getCameraUrl());
            sseConnection.setTaskType(taskType);
            sseConnection.setTaskChildrenType(cameraTaskBo.getTaskChildrenType());
            sseConnection.setClientId(clientId);
            if(taskType.equals(FACE_DETECTION.getId())){
                String ruleIds = cameraTaskBo.getRuleIds();
                List<TaskRules> taskRules = cameraTaskBo.getTaskRules();
                sseConnection.setRuleIds(cameraTaskBo.getRuleIds());
                sseConnection.setTaskRules(taskRules);
                cameraTask.setRuleIds(ruleIds);
                cameraTask.setTaskRules(JSONObject.toJSONString(taskRules));
                JSONObject res = webClientService.objectDetectionStart(clientId, ruleIds, "0");//classes默认为0 0=person
                if(res.containsKey("stream_id")){
                    String streamId = res.getString("stream_id");
                    sseConnection.setStreamId(streamId);
                    cameraTask.setStreamId(streamId);
                    sseConnection.setUrl(res.getString("sse_endpoint"));
                }else {
                    return Result.fail("开启失败,请联系系统管理员!");
                }
            }
            if(!sseClientService.connectToService(sseConnection)){
                return Result.fail("开启失败,请检查摄像头地址是否可用!");
            }
        }else{
            disTask(clientId);
        }
        cameraTask.setCameraTaskId(cameraTaskBo.getCameraTaskId());
        cameraTask.setTaskStatus(taskStatus);
        updateById(cameraTask);
        return Result.ok();
    }

    public void disTask(String clientId) {
        //结束任务
        sseClientService.disconnectByClientId(clientId);
    }
//        Integer taskStatus = tdCameraTask.getTaskStatus();
//        TdCameraTask cameraTask= getById(tdCameraTask.getCameraTaskId());
//        cameraTask.setTaskStatus(taskStatus);
//        if(taskStatus.equals(OK)){
//            //开启父任务
//            JSONObject param = new JSONObject();
//            param.put("task_id", cameraTask.getTaskId());
//            recognitionTaskService.startTask(param);
//            //地址为固定地址
//            String url="ws://192.168.0.147:8000/api/v1/ws/task/"+cameraTask.getTaskId();
//            //连接websocket，开始订阅消息
//            String serverId = manager.getServerId();
//            cameraTask.setServerId(serverId);
//            ConnectionDto connectionDto = new ConnectionDto();
//            connectionDto.setServerId(serverId);
//            connectionDto.setCameraId(cameraTask.getCameraId());
//            connectionDto.setUrl(url);
//            connectionDto.setType(cameraTask.getTaskType());
//            connectionDto.setSubtypes(cameraTask.getTaskChildrenType());
//            manager.connect(connectionDto);
//        }else if(taskStatus.equals(NO)){
//            //结束父任务
//            JSONObject param = new JSONObject();
//            param.put("task_id", cameraTask.getTaskId());
//            recognitionTaskService.endTask(param);
//            //断开websocket连接
//            try {
//                String serverId = cameraTask.getServerId();
//                if (StringUtils.isNotEmpty(serverId)){
//                    manager.disconnect(serverId);
//                }
//            } catch (IOException e) {
//                throw new RuntimeException(e);
//            }
//        }
//        if(updateById(cameraTask)){
//            return Result.ok("任务操作成功");
//        }
//        return Result.fail("任务操作失败");
//    }

    /**
     * 根据摄像头ID和任务类型查询正在运行的任务
     * <p>用于重连时获取任务信息</p>
     *
     * @param cameraId 摄像头ID
     * @param taskType 任务类型
     * @return 正在运行的任务，如果没有则返回null
     */
    @Override
    public TdCameraTask queryRunningTaskByCameraIdAndType(Long cameraId, Integer taskType) {
        QueryWrapper<TdCameraTask> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("camera_id", cameraId)
                .eq("task_type", taskType)
                .eq("task_status", OK);  // 0=关闭, 1=开启
        return getOne(queryWrapper);
    }
}

