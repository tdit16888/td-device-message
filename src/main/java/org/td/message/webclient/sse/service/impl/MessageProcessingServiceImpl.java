package org.td.message.webclient.sse.service.impl;

import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.td.message.common.enums.ChildrenFunctionType;
import org.td.message.common.enums.FunctionType;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.service.WebClientService;
import org.td.message.webclient.sse.service.MessageProcessingService;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 设备消息处理类
 * @since : 2025-09-03
 */
@Service("messageProcessingService")
@Slf4j
@RequiredArgsConstructor
public class MessageProcessingServiceImpl implements MessageProcessingService {

    private final WebClientService webClientService;

    @Override
    @Async
    public void processMessage(List<Map<String, Object>> message, String frame, SseConnection sseConnection) {
        Integer taskType = sseConnection.getTaskType();
        String childrenType = sseConnection.getTaskChildrenType();
        FunctionType functionType = FunctionType.getType(taskType);
        String clientId = sseConnection.getClientId();
        switch (functionType) {
            case FACE_RECOGNITION://人脸识别任务处理
                String[] cameraId = clientId.split("_");
                //考勤记录
                if(isAttendanceRecords(childrenType)){
                    webClientService.getFunctionList(message);
                }
                //人员活动统计
                if(isStatisticsPersonnelActivities(childrenType)){
                    Mono<String> mono = webClientService.postData(message, cameraId[0]);
                    mono.subscribe(result -> log.info("考勤结果：{}", result));
                }
                //访客统计
                if(isVisitorStatistics(childrenType)){
                    webClientService.addIdentificationPerson(message,frame,cameraId[0]);
                }
                break;
            case FACE_DETECTION:

                break;
            case FACE_VERIFY:
                break;
            default:
                break;
        }
        webClientService.getFunctionList(message);
        log.info("处理消息：{}", message);
    }

    private boolean isVisitorStatistics(String childrenType) {
        return childrenType.contains(String.valueOf(ChildrenFunctionType.VISITOR_STATISTICS.getId()));
    }

    private boolean isStatisticsPersonnelActivities(String childrenType) {
        return childrenType.contains(String.valueOf(ChildrenFunctionType.STATISTICS_ON_PERSONNEL_ACTIVITIES.getId()));
    }

    private static boolean isAttendanceRecords(String childrenType) {
        return childrenType.contains(String.valueOf(ChildrenFunctionType.ATTENDANCE_STATISTICS.getId()));
    }
}
