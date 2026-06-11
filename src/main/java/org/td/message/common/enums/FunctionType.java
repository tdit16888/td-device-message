package org.td.message.common.enums;

import lombok.Getter;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 枚举类
 * @since : 2025-06-25
 */
@Getter
public enum FunctionType {

    FACE_RECOGNITION(0,"recognition"),
    FACE_DETECTION(1,"detection"),
    FACE_VERIFY(2,"verification");

    private final Integer id;
    private final String value;


    FunctionType(Integer id, String value) {
        this.id = id;
        this.value = value;
    }

    public static String getValue(Integer id) {
        for (FunctionType value : FunctionType.values()) {
            if (value.getId().equals(id)) {
                return value.getValue();
            }
        }
        return null;
    }

    public static FunctionType getType(Integer id) {
        for (FunctionType value : FunctionType.values()) {
            if (value.getId().equals(id)) {
                return value;
            }
        }
        return FACE_RECOGNITION;//默认人脸识别类型
    }
}
