package org.td.message.webclient.face.service;

import com.alibaba.fastjson2.JSONObject;

import java.util.List;

public interface FaceService {

    List<JSONObject> findFace(String personId);

    JSONObject deleteFace(String personId);
}
