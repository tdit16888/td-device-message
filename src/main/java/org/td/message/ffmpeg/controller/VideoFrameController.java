package org.td.message.ffmpeg.controller;

import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.td.message.ffmpeg.dto.SessionInfo;
import org.td.message.ffmpeg.service.VideoFrameService;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 视频服务控制层
 * @since : 2025-08-28
 */
@RestController
@RequestMapping("/video")
public class VideoFrameController {

//    private final VideoFrameService videoFrameService;
//
//    public VideoFrameController(VideoFrameService videoFrameService) {
//        this.videoFrameService = videoFrameService;
//    }
//
//    @PostMapping("/start")
//    public ResponseEntity<Map<String, String>> startExtraction(
//        @RequestParam @NotBlank String streamUrl,
//        @RequestParam @NotBlank String sessionId) {
//        try {
//            String result = videoFrameService.startFrameExtraction(streamUrl, sessionId);
//            return ResponseEntity.ok(Collections.singletonMap("sessionId", result));
//        } catch (Exception e) {
//            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
//                .body(Collections.singletonMap("error", "无法启动帧提取： " + e.getMessage()));
//        }
//    }
//
//    @PostMapping("/stop")
//    public ResponseEntity<Map<String, String>> stopExtraction(
//        @RequestParam @NotBlank String sessionId) {
//
//        boolean stopped = videoFrameService.stopFrameExtraction(sessionId);
//        if (stopped) {
//            return ResponseEntity.ok(Collections.singletonMap("status", "stopped"));
//        } else {
//            return ResponseEntity.status(HttpStatus.NOT_FOUND)
//                .body(Collections.singletonMap("error", "未找到会话"));
//        }
//    }
//
//    @PostMapping("/reconnect")
//    public ResponseEntity<Map<String, String>> reconnectSession(
//        @RequestParam @NotBlank String sessionId) {
//        boolean reconnected = videoFrameService.reconnectSession(sessionId);
//        if (reconnected) {
//            return ResponseEntity.ok(Collections.singletonMap("status", "reconnecting"));
//        } else {
//            return ResponseEntity.status(HttpStatus.NOT_FOUND)
//                .body(Collections.singletonMap("error", "找不到会话或已在运行"));
//        }
//    }
//
//    @GetMapping("/sessions")
//    public ResponseEntity<List<SessionInfo>> getActiveSessions() {
//        return ResponseEntity.ok(videoFrameService.getActiveSessions());
//    }
}
