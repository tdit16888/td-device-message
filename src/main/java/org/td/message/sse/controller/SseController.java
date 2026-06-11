package org.td.message.sse.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.td.message.sse.domain.BroadcastRequest;
import org.td.message.sse.domain.ClientInfo;
import org.td.message.sse.domain.ConnectionResponse;
import org.td.message.sse.domain.MessageRequest;
import org.td.message.sse.manager.SseConnectionManager;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse控制层
 * @since : 2025-08-26
 */
@RestController
@RequestMapping("/api/sse")
@Validated
@RequiredArgsConstructor
@Slf4j
public class SseController {

    private final SseConnectionManager connectionManager;


    @GetMapping(value = "/connect", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter connect(
        @RequestParam @NotBlank String clientId,
        @RequestParam(defaultValue = "1800000") Long timeout) {

        if (connectionManager.hasConnection(clientId)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "客户端 ID 已连接: " + clientId
            );
        }

        SseEmitter emitter = connectionManager.createEmitter(clientId, timeout);

        // 发送连接成功消息
        try {
            emitter.send(SseEmitter.event()
                .name("connected")
                .data(new ConnectionResponse("Connected successfully", clientId))
                .id(UUID.randomUUID().toString()));
        } catch (IOException e) {
            log.error("无法发送连接成功消息", e);
        }

        // 注册客户端信息
        ClientInfo clientInfo = new ClientInfo(clientId, System.currentTimeMillis(),
            getClientIp(), "active");
        connectionManager.registerClientInfo(clientId, clientInfo);

        log.info("客户端已连接：{}", clientId);
        return emitter;
    }

    @PostMapping("/send")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void sendMessage(@RequestBody @Valid MessageRequest request) {
        try {
            connectionManager.sendMessage(request.getClientId(), request.getMessage());
            log.debug("发送给客户端的消息：{}", request.getClientId());
        } catch (IOException e) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Client not connected: " + request.getClientId(),
                e
            );
        }
    }

    @PostMapping("/broadcast")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void broadcastMessage(@RequestBody @Valid BroadcastRequest request) {
        connectionManager.broadcast(request.getMessage());
        log.info("接收到 {} 客户端的广播消息",
            connectionManager.getActiveConnectionsCount());
    }

    @GetMapping("/clients")
    public Map<String, Object> getActiveClients() {
        Map<String, Object> response = new HashMap<>();
        response.put("activeConnections", connectionManager.getActiveConnectionsCount());
        response.put("clientIds", connectionManager.getActiveClientIds());
        return response;
    }

    @DeleteMapping("/disconnect/{clientId}")
    public void disconnect(@PathVariable String clientId) {
        connectionManager.removeConnection(clientId);
        log.info("客户端已断开连接：{}", clientId);
    }

    private String getClientIp() {
        ServletRequestAttributes attributes = (ServletRequestAttributes)
            RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            return request.getRemoteAddr();
        }
        return "unknown";
    }
}
