package org.td.message.webclient.sse.service;

import com.alibaba.fastjson2.JSONObject;
import org.td.message.webclient.domain.SseConnection;

import java.util.List;
import java.util.Map;

public interface MessageProcessingService {

    void processMessage(List<Map<String, Object>> message, String frame, SseConnection sseConnection);
}
