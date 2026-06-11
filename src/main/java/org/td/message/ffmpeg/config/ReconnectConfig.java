package org.td.message.ffmpeg.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : ffmpeg重连配置
 * @since : 2025-08-28
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "reconnect")
public class ReconnectConfig {

    private int initialDelay = 5000;        // 初始重连延迟(ms) - 5秒
    private int maxDelay = 60000;           // 最大重连延迟(ms) - 60秒
    private double backoffMultiplier = 1.5; // 退避乘数
    private int timeout = 100000;           // 连接超时时间(ms)
    private boolean enabled = true;         // 是否启用自动重连

}
