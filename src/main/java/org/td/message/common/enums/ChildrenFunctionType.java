package org.td.message.common.enums;

import lombok.Getter;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 枚举类
 * @since : 2025-06-25
 */
@Getter
public enum ChildrenFunctionType {

    ATTENDANCE_STATISTICS(0,"考勤统计"),
    STATISTICS_ON_PERSONNEL_ACTIVITIES(1,"人员活动统计"),
    VISITOR_STATISTICS(2,"访客统计");


    private final Integer id;
    private final String value;


    ChildrenFunctionType(Integer id, String value) {
        this.id = id;
        this.value = value;
    }

    public static String getValue(Integer id) {
        for (ChildrenFunctionType value : ChildrenFunctionType.values()) {
            if (value.getId().equals(id)) {
                return value.getValue();
            }
        }
        return null;
    }

    public static ChildrenFunctionType getChidrenType(Integer id) {
        for (ChildrenFunctionType value : ChildrenFunctionType.values()) {
            if (value.getId().equals(id)) {
                return value;
            }
        }
        return ATTENDANCE_STATISTICS;//默认人脸识别类型
    }
}
