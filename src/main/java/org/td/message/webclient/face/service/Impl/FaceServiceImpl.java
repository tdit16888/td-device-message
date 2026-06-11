package org.td.message.webclient.face.service.Impl;


import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.bytebuddy.description.method.MethodDescription;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.td.common.core.utils.StringUtils;
import org.td.message.webclient.face.service.FaceService;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.util.ArrayList;
import java.util.List;

import static org.td.message.webclient.service.impl.WebClientServiceImpl.getBlock;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 人脸服务类
 * @since : 2026-01-30
 */
@Slf4j
@Service("face")
public class FaceServiceImpl implements FaceService {

    private final WebClient webClientFace;

    public FaceServiceImpl(@Qualifier("webClientFace") WebClient webClientFace) {
        this.webClientFace = webClientFace;
    }

    @Override
    public List<JSONObject> findFace(String personId) {
        try {
            List<JSONObject> result = new ArrayList<>();
            WebClient.RequestHeadersUriSpec<?> uriSpec = webClientFace.get();
            if(StringUtils.isNotEmpty(personId)){
                uriSpec.uri("/api/v1/persons/{personId}", personId);
            }else{
                uriSpec.uri("/api/v1/persons");
            }
            WebClient.ResponseSpec retrieve = uriSpec
                .accept(MediaType.APPLICATION_JSON)
                .acceptCharset(StandardCharsets.UTF_8)
                .retrieve();
            Mono<String> block = getBlock(retrieve);
            String responseBody = block.block();
            if (responseBody != null) {
                if(StringUtils.isNotEmpty(personId)){
                    result.add(
                        JSONObject.parseObject(responseBody, JSONObject.class));
                    return result;
                }else{
                    List<JSONObject> list =
                        JSONObject.parseObject(responseBody, List.class);
                    result.addAll(list);
                    return result;
                }
            } else {
                log.warn("未收到响应数据，personId: {}", personId);
                return null;
            }
        } catch (Exception e) {
            log.error("获取数据异常，personId: {}, 错误: {}", personId, e.getMessage(), e);
            return null;
        }
    }

    @Override
    public JSONObject deleteFace(String personId) {
        WebClient.ResponseSpec retrieve = webClientFace.delete()
            .uri("/api/v1/persons/{personId}", personId)
            .accept(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8).retrieve();
        Mono<String> block = getBlock(retrieve);
        String responseBody = block.block();
        if (responseBody != null) {
            return JSONObject.parseObject(responseBody, JSONObject.class);
        }
        log.info("未收到响应数据，personId: {}", personId);
        return null;
    }
}
