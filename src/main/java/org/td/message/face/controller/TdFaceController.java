package org.td.message.face.controller;

import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.td.message.common.Result;

import java.util.ArrayList;
import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 人脸识别
 * @since : 2025-06-10
 */
@RestController
@RequestMapping("/system/face")
@RequiredArgsConstructor
public class TdFaceController {
    private static final Logger log = LoggerFactory.getLogger(TdFaceController.class);

//    @PostMapping("/recognition")
//    public List<JSONObject> faceRecognition(String filePath) {
//        List<JSONObject> list = new ArrayList<>();
//        list.add(new JSONObject());
//        return list;
//    }

    /**
     * 人脸识别
     *
     * @param faceDto 图片
     * @return
     * @author Zhang Hong Yang
     * @date 2025/4/22 15:02
     * */
    @PostMapping(value = "/recognition",consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    //@RepeatSubmit
    public Result<List<JSONObject>> faceRecognition(@RequestPart("file") MultipartFile file) {
        List<JSONObject> list = new ArrayList<>();
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("error",  "暂不支持人脸识别");
        list.add(jsonObject);
        log.info("人脸识别:{}",jsonObject);
        return Result.ok(list);
    }
}
