package org.td.message.webclient.controller;

import com.alibaba.fastjson2.JSONObject;
import jakarta.validation.constraints.NotNull;
import lombok.Generated;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.td.common.core.utils.StringUtils;
import org.td.message.common.Result;
import org.td.message.webclient.service.WebClientService;

import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : webClient控制层
 * @since : 2025-08-19
 */
@RestController
@RequestMapping("/webClient")
@RequiredArgsConstructor
public class WebClientController {

    private final WebClientService webClientService;

    /**
     * @description: 添加人脸
     * @param: params
     * @return: java.util.List<java.lang.String>
     * @author: Zhang Hong Yang
     * @date: 2025/8/19
     */
    @PostMapping("/addFace")
    public JSONObject addFace(@RequestBody JSONObject params) {
        return webClientService.addFace(params);
    }

    /**
     * @description: 识别人脸
     * @param: params
     * @return: java.util.List<java.lang.String>
     * @author: Zhang Hong Yang
     * @date: 2025/8/19
     */
    @PostMapping("/recognizeFaces")
    public List<String> faceRecognition(@RequestBody JSONObject params) {
        return webClientService.recognizeFaces(params);
    }

    /**
     * @description: 添加人脸信息
     * @param params
     * @return 结果
     */
    @PostMapping("/enrollStart")
    public JSONObject enrollStart(@RequestBody JSONObject params) {
        return webClientService.enrollStart(params);
    }

    /**
     * @description: 添加人脸信息状态
     * @param personId
     * @return 结果
     */
    @GetMapping("/enrollStatus/{personId}")
    public JSONObject enrollStart(@PathVariable(required = true) String personId) {
        return webClientService.enrollStatus(personId);
    }

    @PostMapping(value = "/addInputPerson/{jobId}",consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<JSONObject> addInputPerson(@PathVariable String jobId,
                                 @RequestPart(value = "images",required = false)List<MultipartFile>  images,
                                 @RequestPart(value = "video",required = false)MultipartFile video,
                                 @RequestPart(name = "frame",required = false)MultipartFile frame,
                                 @RequestPart(value = "include_samples",required = false)Boolean includeSamples,
                                 @RequestPart(value = "device",required = false)String  device) {
        if(StringUtils.isEmpty(jobId)){
            return Result.fail(Result.PARAM_ERROR,"jobId不能为空!");
        }
        includeSamples = includeSamples == null || includeSamples;
        device = device == null ? "cuda" : device;
        try {
            JSONObject jsonObject = webClientService.addInputPerson(jobId, images, video, frame, includeSamples, device);
            return Result.ok(jsonObject);
        } catch (Exception e) {
            return Result.fail(e.hashCode(),e.getMessage());
        }
    }

    /**
     * @description: 添加人脸信息完成
     * @param personId
     * @return 结果
     */
    @PostMapping("/enrollFinish/{personId}")
    public JSONObject enrollFinish(@PathVariable String personId) {
        return webClientService.enrollFinish(personId);
    }

    /**
     * @description: 添加人脸信息完成
     * @param personId
     * @return 结果
     */
    @DeleteMapping("/enrollCancel/{personId}")
    public JSONObject enrollCancel(@PathVariable String personId) {
        return webClientService.enrollCancel(personId);
    }
}
