package org.td.message.face.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.td.message.face.mapper.FacesMapper;
import org.td.message.face.domain.Faces;
import org.td.message.face.service.FacesService;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;

/**
 * (Faces)表服务实现类
 *
 * @author zhanghongyang
 * @since 2025-07-16 14:25:05
 */
@RequiredArgsConstructor
@Service("facesService")
public class FacesServiceImpl extends ServiceImpl<FacesMapper, Faces> implements FacesService {

}

