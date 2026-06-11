package org.td.message.sse.domain;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 消息类
 * @since : 2025-08-26
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MessageRequest {

    @NotBlank
    private String clientId;

    @NotBlank
    private String message;
}

