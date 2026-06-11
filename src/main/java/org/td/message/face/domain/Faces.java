package org.td.message.face.domain;


import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.activerecord.Model;

import java.io.Serializable;
import java.util.Date;

import lombok.Data;
import lombok.EqualsAndHashCode;


/**
 * (Faces)表实体类
 *
 * @author zhanghongyang
 * @since 2025-07-16 14:25:05
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("faces")
public class Faces extends Model<Faces> {

    /**
     * 主键
     */
    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    private String name;

    private String metadata;

    private Date createdAt;

    private Date updatedAt;

}

