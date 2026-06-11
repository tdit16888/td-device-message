package org.td.message.webclient.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Mono;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface WebClientService {


    Mono<String> postData(List<Map<String, Object>> faceList,String cameraId);

    Mono<String> faceRecognition(File file);

    List<JSONObject> getFunctionList(List<Map<String, Object>> body);

    JSONObject addIdentificationPerson(List<Map<String, Object>> body,String frame,String cameraId);

    JSONObject addFace(JSONObject params);

    List<String> recognizeFaces(JSONObject params);

    JSONObject enrollStart(JSONObject params);

    JSONObject enrollStatus(String personId);

    JSONObject enrollFinish(String personId);

    JSONObject enrollCancel(String personId);

    JSONObject addInputPerson(String jobId, List<MultipartFile> images,
                              MultipartFile video, MultipartFile frame,
                              Boolean includeSamples, String device) throws IOException;

    JSONObject objectDetectionStart(String name,String ruleIds,String classes);
}
