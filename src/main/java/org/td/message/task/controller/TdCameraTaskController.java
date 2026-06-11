package org.td.message.task.controller;


import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.td.common.core.domain.Result;
import org.td.message.common.BaseController;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.domain.dto.TdCameraTaskDto;
import org.td.message.task.domain.vo.TdCameraTaskVo;
import org.td.message.task.service.TdCameraTaskService;


import java.io.Serializable;
import java.util.List;

/**
 * (TdCameraTask)表控制层
 *
 * @author zhanghongyang
 * @since 2025-07-30 17:07:44
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/tdCameraTask")
public class TdCameraTaskController extends BaseController {
    /**
     * 服务对象
     */
    private final TdCameraTaskService tdCameraTaskService;

    /**
     * 根据摄像头ID 查询任务列表
     *
     * @param cameraTaskDto 查询实体
     * @return 所有数据
     */
    @GetMapping("/listByCameraId")
    public Result<IPage<TdCameraTaskVo>> selectAll(TdCameraTaskDto cameraTaskDto) {
        return Result.ok(tdCameraTaskService.queryListByCameraId(cameraTaskDto));
    }

    /**
     * 通过主键查询单条数据
     *
     * @param id 主键
     * @return 单条数据
     */
    @GetMapping("{id}")
    public Result<TdCameraTaskVo> selectOne(@PathVariable Serializable id) {
        return Result.ok(tdCameraTaskService.queryById(id));
    }

    /**
     * 新增数据
     *
     * @param cameraTaskBo 实体对象
     * @return 新增结果
     */
    @PostMapping("/add")
    public Result<Boolean> insert(@Validated @RequestBody TdCameraTaskBo cameraTaskBo) {
        if(tdCameraTaskService.checkTaskUnique(cameraTaskBo)){
            return Result.fail("任务已存在");
        }
        return Result.ok(tdCameraTaskService.addCameraTask(cameraTaskBo));
    }

    /**
     * 修改数据
     *
     * @param cameraTaskBo 实体对象
     * @return 修改结果
     */
    @PutMapping("/update")
    public Result<Boolean> update(@Validated @RequestBody TdCameraTaskBo cameraTaskBo) {
        if(tdCameraTaskService.checkTaskUnique(cameraTaskBo)){
            return Result.fail("任务已存在");
        }
        //只有未开启的任务可以修改
        if(tdCameraTaskService.checkTaskIsStart(cameraTaskBo)){
            return Result.fail("任务已开始，不能修改");
        }
        return Result.ok(tdCameraTaskService.updateCameraTask(cameraTaskBo));
    }

    /**
     * 绑定任务规则
     *
     * @param cameraTaskBo 实体对象
     * @return 修改结果
     */
    @PutMapping("/bindTaskRules")
    public Result<Void> bindTaskRules(@RequestBody TdCameraTaskBo cameraTaskBo) {
        //只有未开启的任务可以修改
        if(tdCameraTaskService.checkTaskIsStart(cameraTaskBo)){
            return Result.fail("任务已开始，不能绑定");
        }
        return toAjax(tdCameraTaskService.bindTaskRules(cameraTaskBo));
    }

    /**
     * 删除数据
     *
     * @param idList 主键结合
     * @return 删除结果
     */
    @DeleteMapping("/delete")
    public Result<Boolean> delete(@RequestParam("idList") List<Integer> idList) {
        return Result.ok(tdCameraTaskService.deleteTask(idList));
    }

    /**
     * 启动或结束任务
     *
     * @param cameraTaskBo 启动或结束任务
     * @return 启动或结束结果
     */
    @PostMapping("/startOrEndTask")
    public Result<JSONObject> startOrEndTask(@RequestBody TdCameraTaskBo cameraTaskBo) {
        return tdCameraTaskService.startOrEndTask(cameraTaskBo);
    }

    /**
     * 启动或结束目标识别任务
     *
     * @param cameraTaskBo 启动或结束任务
     * @return 启动或结束结果
     */
    @PostMapping("/startOrEndIdentificationTask")
    public Result<JSONObject> startOrEndIdentificationTask(@RequestBody TdCameraTaskBo cameraTaskBo) {
        return tdCameraTaskService.startOrEndIdentificationTask(cameraTaskBo);
    }
}

