package org.td.message.face.controller;


import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.td.message.common.Result;
import org.td.message.face.domain.Faces;
import org.td.message.face.service.FacesService;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * (Faces)表控制层
 *
 * @author zhanghongyang
 * @since 2025-07-16 14:25:04
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/faces")
public class FacesController {
    /**
     * 服务对象
     */
    private final FacesService facesService;

    /**
     * 分页查询所有数据
     *
     * @param page  分页对象
     * @param faces 查询实体
     * @return 所有数据
     */
    @GetMapping("/info")
    public Result<IPage<Faces>> selectAll(Page<Faces> page, Faces faces) {
        return Result.ok(facesService.page(page, new QueryWrapper<>(faces)));
    }

    /**
     * 通过主键查询单条数据
     *
     * @param id 主键
     * @return 单条数据
     */
    @GetMapping("{id}")
    public Result<Faces> selectOne(@PathVariable Serializable id) {
        return Result.ok(facesService.getById(id));
    }

    /**
     * 新增数据
     *
     * @param faces 实体对象
     * @return 新增结果
     */
//    @PostMapping("/add")
//    public Result<Void> insert(@RequestBody Faces faces) {
//        return toAjax(facesService.save(faces));
//    }
//
//    /**
//     * 修改数据
//     *
//     * @param faces 实体对象
//     * @return 修改结果
//     */
//    @PutMapping("/update")
//    public Result<Void> update(@RequestBody Faces faces) {
//        return toAjax(facesService.updateById(faces));
//    }
//
//    /**
//     * 删除数据
//     *
//     * @param idList 主键结合
//     * @return 删除结果
//     */
//    @DeleteMapping("/delete")
//    public Result<Void> delete(@RequestParam("idList") List<Long> idList) {
//        return toAjax(facesService.removeByIds(idList));
//    }
}

