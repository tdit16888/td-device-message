package org.td.message.webclient.sse.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.domain.VideoFrame;
import org.td.message.webclient.sse.service.SseClientService;

import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse客户端控制层
 * @since : 2025-08-28
 */
@RestController
@RequestMapping("/api/sse-client")
@RequiredArgsConstructor
public class SseClientController {

    private final SseClientService sseClientService;

    /**
     * 连接到远程SSE服务
     */
    @PostMapping("/connect")
    public ResponseEntity<String> connectToService(
        @RequestBody SseConnection request) {

//        String url = request.get("url");
//        String clientId = request.get("clientId");

//        if (url == null || clientId == null) {
//            return ResponseEntity.badRequest().body("URL 和 clientId 是必需的");
//        }

        boolean success = sseClientService.connectToService(request);

        if (success) {
            return ResponseEntity.ok("连接到服务：" + request.getUrl());
        } else {
            return ResponseEntity.status(500).body("无法连接到服务： " + request.getUrl());
        }
    }

    /**
     * 发送消息到远程SSE服务
     */
    @PostMapping("/send")
    public ResponseEntity<String> sendMessageToService(
        @RequestBody Map<String, String> request) {

        String url = request.get("url");
        String clientId = request.get("clientId");
        String message = request.get("message");

        if (url == null || clientId == null || message == null) {
            return ResponseEntity.badRequest().body("URL、clientId 和 message 是必需的");
        }

        sseClientService.sendMessageToService(url, clientId, message);

        return ResponseEntity.ok("发送给服务的消息: " + url);
    }

    /**
     * 发送消息到远程SSE服务
     */
    @PostMapping("/sendVideoFrame")
    public ResponseEntity<String> sendVideoFrame(@RequestBody VideoFrame videoFrame) {
        sseClientService.sendVideoFrames(videoFrame);
        return ResponseEntity.ok("发送成功:"+ videoFrame);
    }

    /**
     * 断开所有连接
     */
    @PostMapping("/disconnect-all")
    public ResponseEntity<String> disconnectAll() {
        sseClientService.disconnectAll();
        return ResponseEntity.ok("所有连接断开连接");
    }
}
