package org.td.message.websocket.service.impl;

import cn.hutool.core.io.FileUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.td.common.core.utils.DateUtils;
import org.td.common.core.utils.ObjectUtils;
import org.td.common.core.utils.StringUtils;
import org.td.message.common.enums.ChildrenFunctionType;
import org.td.message.common.enums.FunctionType;
import org.td.message.webclient.service.WebClientService;
import org.td.message.websocket.entity.ConnectionInfo;
import org.td.message.websocket.handler.WebSocketServer;
import org.td.message.websocket.service.WebSocketService;
import reactor.core.publisher.Mono;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : websocket服务类
 * @since : 2025-08-18
 */
@Service("webSocketService")
@RequiredArgsConstructor
@Slf4j
public class WebSocketServiceImpl implements WebSocketService {

    private final WebClientService webClientService;

    private final WebSocketServer webSocketServer;

    @Override
    public void handleUnifiedMessage(ConnectionInfo connectionInfo, String message, byte[] binaryData) throws IOException {
        log.info("[{}] 收到消息：{}", connectionInfo.getServerId(), message);
        ByteArrayInputStream bis = new ByteArrayInputStream(binaryData);
        BufferedImage image = ImageIO.read(bis);
        if (image != null) {
            String outputDir = System.getProperty("java.io.tmpdir"); // 使用系统临时目录
            File outputDirFile = new File(outputDir);
            if (!outputDirFile.exists()) {
                outputDirFile.mkdirs();
            }
            String fileName = "frame_" + System.currentTimeMillis() + ".png";
            File outputFile = new File(outputDirFile, fileName);
            ImageIO.write(image, "png", outputFile);
            log.info("已保存视频帧为 PNG 文件: {}", outputFile.getAbsolutePath());
        } else {
            log.warn("无法识别图像格式，跳过当前帧");
        }

    }

    @Override
    public String getServerId() {
        webSocketServer.send("123456", "hello");
        return "1";
    }

    @Override
    public void sendFrame(String clientId, byte[] frameData) {
        try {
            webSocketServer.sendBinary(clientId, frameData);
        } catch (Exception e) {
            log.error("Error sending frame to client {}: {}", clientId, e.getMessage(), e);
        }
    }

    @Override
    public void sendMessage(String clientId, String message) {
        try {
            webSocketServer.send(clientId, message);
        } catch (Exception e) {
            log.error("Error sending message to client {}: {}", clientId, e.getMessage(), e);
        }
    }

    @Override
    public void broadcastMessage(String message) {
        try {
            webSocketServer.broadcast(message);
        } catch (Exception e) {
            log.error("Error broadcasting message: {}", e.getMessage(), e);
        }
    }

    @Override
    public int getOnlineClientCount() {
        return webSocketServer.getOnlineCount();
    }

    private void handlingBinaryMessages(byte[] binaryData) {
        File file = getImageFile(binaryData);
        JSONObject param = new JSONObject();
        Mono<String> mono = webClientService.faceRecognition(file);
        ArrayList<String> idList = new ArrayList<>();
        mono.subscribe(s -> {
            JSONObject face = JSON.parseObject(s);
            List<JSONObject> faceList = face.getList("faces", JSONObject.class);
            faceList.forEach(fl -> {
                String name = fl.getString("name");
                if(!name.equals("Unknown")){
                    name=name.split("_")[1];
                }
                idList.add(name);
            });
        });
        param.put("idCard", idList);
        param.put("image", getBase64(binaryData));
        param.put("createTime", DateUtils
            .parseDateToStr("yyyy-MM-dd HH:mm:ss", DateUtils.getNowDate()));
//        webClientService.addIdentificationPerson(param);
        FileUtil.del(file);//删除临时文件
    }

    private String getBase64(byte[] file) {
        return Base64.getEncoder().encodeToString(file);
    }

    private File getImageFile(byte[] imageBytes) {
        File tempFile = FileUtil.createTempFile("face_image", ".png", FileUtil.getTmpDir(), true);
        FileUtil.writeFromStream(new ByteArrayInputStream(imageBytes), tempFile);
        return tempFile;
    }
}
