package org.td.message.common.enums;

import lombok.Getter;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 枚举类
 * @since : 2025-06-25
 */
@Getter
public enum SseEvevtStatus {

    CONNECCTED("connected"),
    RESULT("result"),
    PING("ping"),
    ERROR("error"),
    EED("end");

    private final String value;


    SseEvevtStatus( String value) {
        this.value = value;
    }

    public static SseEvevtStatus getValue(String val) {
        for (SseEvevtStatus value : SseEvevtStatus.values()) {
            if (value.value.equals(val)) {
                return value;
            }
        }
        return null;
    }
}
