package org.td.message.ffmpeg.service;

import jakarta.validation.constraints.NotBlank;
import org.td.message.ffmpeg.dto.SessionInfo;

import java.util.List;

public interface VideoFrameService {

    String startFrameExtraction(String streamUrl,String sessionId,
                                Integer taskType,String childrenType,String streamId);

    boolean stopFrameExtraction(String sessionId);

    List<SessionInfo> getActiveSessions();

    boolean reconnectSession(@NotBlank String sessionId);

    String getSession(String sessionId,Long frameId);
}
