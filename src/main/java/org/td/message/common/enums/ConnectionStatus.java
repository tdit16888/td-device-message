package org.td.message.common.enums;

import lombok.Getter;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 枚举类
 * @since : 2025-06-25
 */
@Getter
public enum ConnectionStatus {

    CONNECTING("CONNECTING"),
    CONNECTED("CONNECTED"),
    FAILED("FAILED"),
    DISCONNECTED("DISCONNECTED");

    private final String value;


    ConnectionStatus(String value) {
        this.value = value;
    }

}
