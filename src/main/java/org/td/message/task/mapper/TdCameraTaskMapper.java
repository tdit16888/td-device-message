package org.td.message.task.mapper;


import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.vo.TdCameraTaskVo;

import java.io.Serializable;

/**
 * (TdCameraTask)表数据库访问层
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:45
 */
public interface TdCameraTaskMapper extends BaseMapper<TdCameraTask> {


    IPage<TdCameraTaskVo> queryByPage(Page<TdCameraTask> page,
                                      @Param(Constants.WRAPPER) Wrapper<TdCameraTask> wrapper);

    TdCameraTaskVo queryById(Serializable id);
}

