package org.td.message.sse.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClientInfo {
    private String clientId;
    private long connectTime;
    private String ipAddress;
    private String status;
}
