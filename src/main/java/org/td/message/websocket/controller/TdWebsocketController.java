package org.td.message.websocket.controller;

import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.util.DateUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.td.message.common.Result;
import org.td.message.websocket.manager.WebSocketClientManager;
import org.td.message.websocket.entity.ConnectionInfo;
import org.td.message.websocket.entity.dto.ConnectionDto;
import org.td.message.websocket.service.WebSocketService;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : websocket控制层
 * @since : 2025-06-25
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/websocket")
public class TdWebsocketController {


    private final WebSocketClientManager manager;
    private final WebSocketService webSocketService;

    // 建立新连接
    @PostMapping("/connect")
    public Result<Map<String, String>> connect(@Validated @RequestBody ConnectionDto connectionDto) {
        //生成serverId
        String serverId = getServerId();
        connectionDto.setServerId(serverId);
        if (connectionDto.isRetry()) {
            manager.connectWithRetry(serverId, connectionDto.getUrl(),
                connectionDto.getMaxAttempts(), connectionDto.getRetryInterval());
        } else {
            manager.connect(connectionDto);
        }
        return Result.ok(Map.of("serverId",connectionDto.getServerId()));
    }

    private String getServerId() {
        return "server_"+ DateUtils.format(new Date(), "yyyyMMddHHmmss")+
            "_"+manager.getConnections().size()+1;
    }

    // 发送消息
    @PostMapping("/send")
    public ResponseEntity<Map<String, String>> send(
        @RequestParam String serverId,
        @RequestBody String message
    ) throws IOException {
        manager.sendMessage(serverId, message);
        manager.getConnectionInfo(serverId).addMessage("SENT", message);
        return ResponseEntity.ok(Map.of("message", "Message sent to " + serverId));
    }

    // 广播消息
    @PostMapping("/broadcast")
    public ResponseEntity<Map<String, String>> broadcast(@RequestBody String message) {
        manager.broadcast(message);
        manager.getAllConnections().forEach(conn ->
            conn.addMessage("SENT", message)
        );
        return ResponseEntity.ok(Map.of("message", "Message broadcasted to all connections"));
    }

    // 关闭连接
    @PostMapping("/disconnect")
    public ResponseEntity<Map<String, String>> disconnect(@RequestParam String serverId) throws IOException {
        manager.disconnect(serverId);
        return ResponseEntity.ok(Map.of("message", "Disconnected from " + serverId));
    }

    // 关闭所有连接
    @PostMapping("/disconnect-all")
    public ResponseEntity<Map<String, String>> disconnectAll() {
        manager.disconnectAll();
        return ResponseEntity.ok(Map.of("message", "All connections disconnected"));
    }

    // 获取所有连接信息
    @GetMapping("/connections")
    public List<JSONObject> getConnections() {
        //System.out.println(manager.);
        return manager.getConnections();
    }


    @GetMapping("/getFunctionList")
    public Result<List<JSONObject>> getFunctionList(@RequestParam Long cameraId) {
        return Result.ok(manager.getFunctionList(cameraId));
    }

    // 获取指定连接的消息记录
    @GetMapping("/messages")
    public ResponseEntity<List<ConnectionInfo.MessageRecord>> getMessages(@RequestParam String serverId) {
        ConnectionInfo conn = manager.getConnectionInfo(serverId);
        if (conn != null) {
            return ResponseEntity.ok(conn.getMessages());
        }
        return ResponseEntity.notFound().build();
    }

    @GetMapping("/send")
    public ResponseEntity<String> send() {
        String serverId1 = webSocketService.getServerId();
        return ResponseEntity.ok(serverId1);
    }



}
