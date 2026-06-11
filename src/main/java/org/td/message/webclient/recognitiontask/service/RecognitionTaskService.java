package org.td.message.webclient.recognitiontask.service;

import com.alibaba.fastjson2.JSONObject;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description :
 * @since : 2025-07-31
 */
public interface RecognitionTaskService {

    //创建任务
    JSONObject createTask(JSONObject  params);

    //任务开始
    JSONObject startTask(JSONObject  params);

    //任务结束
    JSONObject endTask(JSONObject  params);

    //删除任务
    JSONObject deleteTask(JSONObject  params);
}
