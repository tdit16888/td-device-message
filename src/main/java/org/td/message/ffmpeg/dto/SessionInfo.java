package org.td.message.ffmpeg.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 会话实体类
 * @since : 2025-08-28
 */
@Data
@AllArgsConstructor
public class SessionInfo {

    private String sessionId;
    private String streamUrl;
    private boolean running;
}
