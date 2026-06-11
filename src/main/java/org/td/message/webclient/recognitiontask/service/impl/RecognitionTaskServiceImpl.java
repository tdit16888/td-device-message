package org.td.message.webclient.recognitiontask.service.impl;

import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.td.message.util.StreamRandomUtils;
import org.td.message.webclient.recognitiontask.service.RecognitionTaskService;

import java.nio.charset.StandardCharsets;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 识别任务管理服务类
 * @since : 2025-07-31
 */
@Service("recognitionTaskService")
public class RecognitionTaskServiceImpl implements RecognitionTaskService {

    private final WebClient webClientFace;

    public RecognitionTaskServiceImpl(@Qualifier("webClientFace") WebClient webClientFace) {
        this.webClientFace = webClientFace;
    }


    @Override
    public JSONObject createTask(JSONObject params) {
        addCreateTaskParams(params);
        return webClientFace.post()
            .uri("/api/v1/tasks")
            .contentType(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(params)
            .retrieve()
            .bodyToMono(JSONObject.class).block();
    }

    private void addCreateTaskParams(JSONObject params) {
        JSONObject config = new JSONObject();//均衡配置
        config.put("device", "cuda");
        config.put("preset", "balanced");
        config.put("threshold", 0.35);
        config.put("return_annotated", false);
        config.put("target_fps", 10);
        config.put("detection_model", "scrfd_2.5g");
        config.put("recognition_model", "arcface_r50");
        config.put("target_name", "");
        params.put("config",config);
        //随机生成一个idempotency_key
        params.put("idempotency_key", getIdempotencyKey());
        params.put("auto_start", true);
    }

    private String getIdempotencyKey() {
        return System.currentTimeMillis() + "-"
            + StreamRandomUtils.generateRandomString(7);
    }

    @Override
    public JSONObject startTask(JSONObject params) {
        return webClientFace.post()
            .uri("/api/v1/tasks/{task_id}/start", params.getString("task_id"))
            .contentType(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(params)
            .retrieve()
            .bodyToMono(JSONObject.class).block();
    }

    @Override
    public JSONObject endTask(JSONObject params) {
        return webClientFace.post()
            .uri("/api/v1/tasks/{task_id}/stop", params.getString("task_id"))
            .contentType(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(params)
            .retrieve()
            .bodyToMono(JSONObject.class).block();
    }

    @Override
    public JSONObject deleteTask(JSONObject params) {
        return webClientFace.delete()
            .uri("/api/v1/tasks/{task_id}", params.getString("task_id"))
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .bodyToMono(JSONObject.class).block();
    }
}
