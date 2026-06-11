package org.td.message.webclient.face.controller;

import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.td.message.common.Result;
import org.td.message.webclient.face.service.FaceService;

import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 人脸控制层
 * @since : 2026-01-30
 */
@RestController
@RequestMapping("/webClient/face")
@RequiredArgsConstructor
public class FaceController {

    private final FaceService faceService;


    @GetMapping("/findFace")
    public Result<List<JSONObject>> addFace(String personId) {
        return Result.ok(faceService.findFace(personId));
    }

    @DeleteMapping("/deleteFace")
    public JSONObject deleteFace(String personId) {
        return faceService.deleteFace(personId);
    }
}
