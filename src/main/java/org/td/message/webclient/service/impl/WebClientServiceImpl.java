package org.td.message.webclient.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.actuate.web.exchanges.HttpExchange;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.td.common.core.exception.ServiceException;
import org.td.common.core.utils.DateUtils;
import org.td.message.face.service.FacesService;
import org.td.message.util.RedisUtils;
import org.td.message.webclient.service.WebClientService;
import reactor.core.publisher.Mono;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.apache.commons.lang3.ObjectUtils.isEmpty;
import static org.apache.commons.lang3.ObjectUtils.isNotEmpty;
import static org.td.common.core.utils.file.MimeTypeUtils.IMAGE_EXTENSION;
import static org.td.common.core.utils.file.MimeTypeUtils.VIDEO_EXTENSION;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 远程调用控制层
 * @since : 2025-05-13
 */
@Slf4j
@Service("webClientService")
public class WebClientServiceImpl implements WebClientService {

    //获取webclientbean
    private final WebClient webClient;

    private final WebClient webClientFace;

    private final WebClient webClientGoal;

    public WebClientServiceImpl(@Qualifier("webClient") WebClient webClient,
                                @Qualifier("webClientFace") WebClient webClientFace,
                                @Qualifier("webClientGoal") WebClient webClientGoal) {
        this.webClient = webClient;
        this.webClientFace = webClientFace;
        this.webClientGoal = webClientGoal;
    }
    @Autowired
    private FacesService facesService;

    public Mono<String> postData(List<Map<String, Object>> faceList,String cameraId) {
        JSONObject requestBody=getRequestBody(faceList,cameraId);
        return webClient.post()
            .uri("/system/tdRecognitionRecord/addRecognitionRecord")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(requestBody)
            .retrieve()
            .bodyToMono(String.class);
    }

    private JSONObject getRequestBody(List<Map<String, Object>> faceList,String cameraId) {
        JSONObject param = new JSONObject();
//        if(requestBody.containsKey("data")){
//            JSONObject data = requestBody.getJSONObject("data");
//            List<JSONObject> faces = data.getList("faces", JSONObject.class);
        List<String> name = faceList.stream().map(item -> {
            return item.get("name").toString();
        }).filter(Objects::nonNull).toList();
        param.put("cameraId", cameraId);
        param.put("employeeNames", name);
        //}
        return param;
    }

    @Override
    public Mono<String> faceRecognition(File file) {
        if(!file.exists()){
            System.out.println("文件不存在");
        }
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("file", new FileSystemResource(file))
            .filename("custom-filename.png");
        builder.part("threshold", "0.35");
        MultiValueMap<String, HttpEntity<?>> build = builder.build();
        return webClientFace.post()
            .uri("/api/v1/insightface/recognize")
            .contentType(MediaType.valueOf(MediaType.MULTIPART_FORM_DATA_VALUE))
            .body(BodyInserters.fromMultipartData(build))
            .retrieve().bodyToMono(String.class);
    }

    @Override
    public List<JSONObject> getFunctionList(List<Map<String, Object>> body) {
        List<JSONObject> result = new ArrayList<>();
//        JSONObject face = JSON.parseObject(body);
//        if (face.containsKey("data")) {
//            face = face.getJSONObject("data");
//        }
//        List<JSONObject> list = face.getList("faces", JSONObject.class);
        if (CollUtil.isNotEmpty(body)) {
//            Optional<JSONObject> maxSimilarityItem = list.stream()
//                .max(Comparator.comparingDouble(item -> item.getDouble("confidence")));

            body.forEach(item -> {
                String recognizedName = item.get("name").toString();
                if (StringUtils.isNotEmpty(recognizedName) && !recognizedName.equals("Unknown")) {
                    String[] people = recognizedName.split("_");
                    String personCardId = people[0];
                    if(people.length>1){
                        personCardId = people[1];
                    }
                    if (!RedisUtils.hasKey(personCardId)) {
                        RedisUtils.setCacheObject(personCardId,"1",Duration.ofMinutes(1L));
                        Mono<String> processing = processingOfIdentificationRecords(personCardId);
                        processing.subscribe(System.out::println);
                    }
                }
            });
        }
        return result;
    }

    @Override
    public JSONObject addIdentificationPerson(List<Map<String, Object>> faceList,String frame,String cameraId) {
        JSONObject params = getRequestAddPersonParam(faceList, frame, cameraId);
        if (isEmpty(params.get("idCard"))) {//没有人不请求添加
            return null;
        }
        Mono<String> block = webClient.post()
            .uri("/system/tdStoreIdentificationPersonnel/add")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(params)
            .retrieve()
            .bodyToMono(String.class);
        Mono<JSONObject> map = block.map(item -> {
            return JSONObject.parseObject(item, JSONObject.class);
        });
        AtomicReference<JSONObject> item = new AtomicReference<>(new JSONObject());
        map.subscribe(item::set);
        return item.get();
    }

    private static JSONObject getRequestAddPersonParam(List<Map<String, Object>> faceList,
                                                       String frame,String cameraId) {
        List<String> idList = faceList.stream().map(item -> {
            String name = item.get("name").toString();
            if (!name.equals("Unknown")) {
                name = name.split("_")[1];
            }else{
                Double livenessScore = (Double) item.get("liveness_score");
                if(null==livenessScore||livenessScore<0.4d){//活体检测置信度大于0.4
                    name=null;
                }
            }
            if(StringUtils.isNotEmpty(name)&&!RedisUtils.hasKey(name)){
                RedisUtils.setCacheObject(name, "1", Duration.ofMinutes(1L));//1分钟抓拍一次
                return name;
            }else {
                return null;
            }
        }).filter(Objects::nonNull).toList();
        JSONObject params = new JSONObject();
        params.put("cameraId", cameraId);
        params.put("idCard", idList);
        params.put("image", frame);
        params.put("createTime", DateUtils
            .parseDateToStr("yyyy-MM-dd HH:mm:ss", DateUtils.getNowDate()));
        return params;
    }

    @Override
    public JSONObject addFace(JSONObject params) {
        //String address = this.url + "insightface/register";
        String imageBase64 = params.getString("imageBase64");
        String idCard = params.getString("idCard");
        // 将 base64 字符串转换为文件
        if(StringUtils.isNotEmpty(imageBase64)){
            File file=getImageFile(imageBase64);
            MultipartBodyBuilder builder = new MultipartBodyBuilder();
            builder.part("file", new FileSystemResource(file))
                .filename("custom-filename.png");
            builder.part("device", "cuda");
            builder.part("name", idCard);
            MultiValueMap<String, HttpEntity<?>> build = builder.build();
            WebClient.ResponseSpec retrieve = webClientFace.post()
                .uri("/api/v1/insightface/register")
                .contentType(MediaType.valueOf(MediaType.MULTIPART_FORM_DATA_VALUE))
                .body(BodyInserters.fromMultipartData(build))
                .retrieve();
            Mono<String> block = getBlock(retrieve);
                String blocked=block.block();
            FileUtil.del(file);
            return JSONObject.parseObject(blocked,JSONObject.class);
        }
        return null;
    }

    @Override
    public List<String> recognizeFaces(JSONObject params) {
        List<String> result = new ArrayList<>();
        String imageBase64 = params.getString("imageBase64");
        if(StringUtils.isNotEmpty(imageBase64)){
            File file = getImageFile(imageBase64);
            Mono<String> mono = faceRecognition(file);
            mono.subscribe(s -> {
                System.out.println(s);
            });
            String block = mono.block();
            JSONObject body = JSONObject.parseObject(block, JSONObject.class);
            List<JSONObject> faces = body.getList("faces", JSONObject.class);
            if (CollUtil.isNotEmpty(faces)) {
                result = faces.stream().map(item -> {
                    return item.getString("name");
                }).toList();
            }
            FileUtil.del(file);
            return result;
        }
        return result;
    }

    @Override
    public JSONObject enrollStart(JSONObject params) {
        log.info("enrollStart 请求参数: {}", params.toJSONString());
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("device", "cuda");
        String name = params.getString("name");
        if (StringUtils.isEmpty(name)){
            throw new ServiceException("姓名不能为null！", HttpStatus.BAD_REQUEST.value());
        }
        builder.part("name", params.getString("name"));
        Long department = params.getLong("department");
        if(isNotEmpty(department)){
            builder.part("department", params.get("department"));
        }
        Long employeeId = params.getLong("employee_id");
        if(isNotEmpty(employeeId)){
            builder.part("employee_id", employeeId);
        }
        builder.part("device", params.get("device"));
        WebClient.ResponseSpec retrieve = webClientFace.post()
            .uri("/api/v1/enroll/jobs")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .accept(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .body(BodyInserters.fromMultipartData(builder.build()))
            .retrieve();
        Mono<String> block = getBlock(retrieve);

        String result = block.block();
        log.info("enrollStart 响应结果: {}", result);
        return JSONObject.parseObject(result, JSONObject.class);
    }

    @Override
    public JSONObject enrollStatus(String personId) {
        try {
            WebClient.ResponseSpec retrieve = webClientFace.get()
                .uri("/api/v1/enroll/jobs/{personId}", personId)
                .retrieve();
            Mono<String> block = getBlock(retrieve);
            String responseBody = block.block();
            if (responseBody != null) {
                return JSONObject.parseObject(responseBody, JSONObject.class);
            } else {
                log.warn("未收到响应数据，personId: {}", personId);
                return null;
            }
        } catch (Exception e) {
            log.error("获取注册状态异常，personId: {}, 错误: {}", personId, e.getMessage(), e);
            return null;
        }
    }

    @Override
    public JSONObject enrollFinish(String personId) {
        if (StringUtils.isEmpty(personId)) {
            log.error("personId不能为空!");
            return null;
        }
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("device", "cuda");
        WebClient.ResponseSpec retrieve = webClientFace.post()
            .uri("/api/v1/enroll/jobs/{personId}/finalize", personId)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .accept(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .body(BodyInserters.fromMultipartData(builder.build()))
            .retrieve();
        Mono<String> block = getBlock(retrieve);
        String blocked = block.block();
        return JSONObject.parseObject(blocked, JSONObject.class);
    }

    @Override
    public JSONObject enrollCancel(String personId) {
        WebClient.ResponseSpec retrieve = webClientFace.delete()
            .uri("/api/v1/enroll/jobs/{personId}", personId)
            .accept(MediaType.APPLICATION_JSON)
            .acceptCharset(StandardCharsets.UTF_8)
            .retrieve();
        Mono<String> block = getBlock(retrieve);
        String blocked = block.block();
        return JSONObject.parseObject(blocked, JSONObject.class);
    }

    @Override
    public JSONObject addInputPerson(String jobId,
                                     List<MultipartFile> images,
                                     MultipartFile video,
                                     MultipartFile frame,
                                     Boolean includeSamples,
                                     String device) throws IOException {

        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        List<File> files = new ArrayList<>();
        if (CollUtil.isNotEmpty(images)){
            ArrayList<FileSystemResource> resources = new ArrayList<>();
            for (MultipartFile image : images) {
                File file = multipartFileToTempFile(image, IMAGE_EXTENSION[4]);
                FileSystemResource resource = new FileSystemResource(file);
                resources.add(resource);
                files.add(file);
            }
            bodyBuilder.part("images", resources);
        }
        if (video != null&&!video.isEmpty()) {
            File file = multipartFileToTempFile(video, VIDEO_EXTENSION[0]);
            bodyBuilder.part("video", new FileSystemResource(file));
            files.add(file);
        }
        if (frame != null&&!frame.isEmpty()){
            File file = multipartFileToTempFile(frame, IMAGE_EXTENSION[4]);
            bodyBuilder.part("frame", new FileSystemResource(file));
            files.add(file);
        }
        bodyBuilder.part("include_samples", includeSamples);
        bodyBuilder.part("device", device);
        WebClient.ResponseSpec retrieve = webClientFace.post()
            .uri("/api/v1/enroll/jobs/{jobId}/inputs", jobId)
            .contentType(MediaType.valueOf(MediaType.MULTIPART_FORM_DATA_VALUE))
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.MULTIPART_FORM_DATA)
            .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
            .retrieve();
        Mono<String> block = getBlock(retrieve);
        String blocked = block.block();
        JSONObject jsonObject = JSONObject.parseObject(blocked, JSONObject.class);
        //删除临时文件
        if (CollUtil.isNotEmpty(files)){
            files.forEach(FileUtil::del);
        }
        return jsonObject;
    }

    /**
     * 对象检测开始
     * @param name 对象检测名称
     * @param ruleIds 规则ID
     * @param classes 类别
     * @return JSONObject
     */
    @Override
    public JSONObject objectDetectionStart(String name, String ruleIds, String classes) {
        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        bodyBuilder.part("name", name);
        bodyBuilder.part("model", "yolov8n");
        bodyBuilder.part("conf", 0.25);
        bodyBuilder.part("iou", 0.45);
        bodyBuilder.part("fps_limit", 30);
        bodyBuilder.part("rule_ids", ruleIds);
        bodyBuilder.part("classes", classes);
        WebClient.ResponseSpec retrieve = webClientFace.post()
            .uri("/api/v1/streams")
            .contentType(MediaType.valueOf(MediaType.MULTIPART_FORM_DATA_VALUE))
            .acceptCharset(StandardCharsets.UTF_8)
            .accept(MediaType.MULTIPART_FORM_DATA)
            .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
            .retrieve();
        Mono<String> block = getBlock(retrieve);
        String blocked = block.block();
        return JSONObject.parseObject(blocked, JSONObject.class);
    }

    public static @NonNull Mono<String> getBlock(WebClient.ResponseSpec retrieve) {
        return retrieve
            .onStatus(HttpStatusCode::isError, response -> {
                return response.bodyToMono(String.class)
                    .flatMap(errorBody -> {
                        return Mono.error(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, errorBody.trim()));
                    });
            })
            .bodyToMono(String.class)
            .timeout(Duration.ofSeconds(300),
                Mono.error(new RuntimeException("请求超时")))
            .onErrorResume(WebClientRequestException.class,
                ex -> {
                    return Mono.empty();
                });
    }

    public static File multipartFileToTempFile(MultipartFile multipartFile,String type) throws IOException {
        // 创建临时文件
        File tempFile = File.createTempFile("temp_face_imput_"+multipartFile.getOriginalFilename(),
            org.td.common.core.utils.StringUtils.DOT+type);
        // 复制内容到临时文件
        Files.copy(multipartFile.getInputStream(), tempFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return tempFile;
    }

    private File getImageFile(String imageBase64) {
        if (StringUtils.isEmpty(imageBase64)) {
            throw new IllegalArgumentException("Base64 image data cannot be empty.");
        }
        String base64Image = StrUtil.removePrefixIgnoreCase(imageBase64, "data:image/png;base64,");
        byte[] imageBytes = Base64.getDecoder().decode(base64Image);
        File tempFile = FileUtil.createTempFile("face_image", ".png", FileUtil.getTmpDir(), true);
        FileUtil.writeFromStream(new ByteArrayInputStream(imageBytes), tempFile);
        return tempFile;
    }

//    private long addRedisData(String recognizedName,String personCardId) {
//        //计算距离第二天0点的分钟数
    ////        long minutesToNextDay = (24 - Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) * 60
    ////            - Calendar.getInstance().get(Calendar.MINUTE);
//        //缓存识别结果
//        RedisUtils.setCacheObject(personCardId,"1",Duration.ofMinutes(1L));
//        //缓存识别打卡次数
//        //long num = RedisUtils.incrAtomicValue(recognizedName);
//        //刷新过期时间
//       // RedisUtils.expire(recognizedName, Duration.ofMinutes(minutesToNextDay));
//        return 0;
//    }

    public Mono<String> processingOfIdentificationRecords(String idCard) {
        JSONObject requestBody = new JSONObject();
        requestBody.put("idCard", idCard);
        log.info("开始调用远程接口...");
        return webClient.post()
            .uri("/system/face/processingOfIdentificationRecords")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(requestBody)
            .retrieve()
            .bodyToMono(String.class);
    }

//    private boolean getRedis(String personCardId) {
//        if (RedisUtils.hasKey(personCardId)) {
//            return false;
//        } else {
//            RedisUtils.setCacheObject(personCardId,
//                "1", Duration.ofMinutes(2L));//有效期2分钟
//            return true;
//        }
//    }

//    public Mono<String> fetchData() {
//        return webClient.get()
//            .uri("/data") // 接口路径
//            .retrieve()   // 发起请求
//            .bodyToMono(String.class); // 将响应体转为 Mono<String>
//    }
}
