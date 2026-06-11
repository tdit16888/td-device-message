package org.td.message.task.domain;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 任务目标检测规则
 * @since : 2026-04-22
 */
@Data
public class TaskRules {

    private String rule_id;

    private String name;

    private JSONObject config;

    private String className;

    private String streamId;

    private Boolean enabled;

    private String type;
}
