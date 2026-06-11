package org.td.message.webclient.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 人脸识别返回消息类
 * @since : 2026-01-23
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@ToString
public class FaceResult {

    @JsonProperty("source_id")
    private String sourceId; // 含下划线的混合值，用String避免Long溢出
    private String mode;
    @JsonProperty("frame_id")
    private Long frameId;
    @JsonProperty("t_capture_ms")
    private Long tCaptureMs;
    @JsonProperty("img_w")
    private Integer imgW;
    @JsonProperty("img_h")
    private Integer imgH;
    private List<Face> faces;
    private Perf perf;
    private List<Person> persons;
    @JsonProperty("frame_width")
    private Integer frameWidth;
    @JsonProperty("frame_height")
    private Integer frameHeight;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Face {
        @JsonProperty("track_id")
        private Integer trackId;
        private Double confidence;
        @JsonProperty("bbox_px")
        private List<Integer> bboxPx;
        @JsonProperty("landmarks_px")
        private List<List<Integer>> landmarksPx;
        @JsonProperty("is_live")
        private Boolean isLive;
        @JsonProperty("liveness_score")
        private Double livenessScore;
        private String name;
        private Double similarity;
        @JsonProperty("is_same_person")
        private Object isSamePerson; // 兼容null值
        private Debug debug;
        private List<Integer> bbox;
        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        public static class Debug {
            private String embedding;
            @JsonProperty("space_id")
            private String spaceId;
            private String engine;
            @JsonProperty("probe_variant")
            private String probeVariant;
            @JsonProperty("min_sharpness_used")
            private Double minSharpnessUsed;
            @JsonProperty("face_size_px")
            private Integer faceSizePx;
            @JsonProperty("is_small_face")
            private Boolean isSmallFace;
            @JsonProperty("yaw_deg")
            private Double yawDeg;
            @JsonProperty("yaw_bin")
            private String yawBin;
            @JsonProperty("threshold_used")
            private Double thresholdUsed;
            @JsonProperty("min_margin_used")
            private Double minMarginUsed;
            @JsonProperty("pose_filtered_primary")
            private Boolean poseFilteredPrimary;
            @JsonProperty("pose_bins_primary")
            private List<String> poseBinsPrimary;
            @JsonProperty("searched_variants")
            private List<String> searchedVariants;
            @JsonProperty("fallback_used")
            private Boolean fallbackUsed;
            @JsonProperty("top1_person_id")
            private String top1PersonId;
            @JsonProperty("top1_score")
            private Double top1Score;
            @JsonProperty("top2_score")
            private Double top2Score;
            private Double margin;
            private Boolean predicted;
            @JsonProperty("match_template")
            private String matchTemplate;
        }
    }
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Perf {
        @JsonProperty("det_ms")
        private Double detMs;
        @JsonProperty("trk_ms")
        private Double trkMs;
        @JsonProperty("enc_ms")
        private Double encMs;
        @JsonProperty("total_ms")
        private Double totalMs;
    }
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Person {
        @JsonProperty("bbox_px")
        private List<Integer> bboxPx;
        private Double confidence;
        private List<Integer> bbox;
    }
}
//import com.fasterxml.jackson.annotation.JsonProperty;
//import lombok.AllArgsConstructor;
//import lombok.Data;
//import lombok.NoArgsConstructor;
//import java.util.List;
//
//// 最外层根实体 - 对应整个JSON
//@Data
//@NoArgsConstructor
//@AllArgsConstructor
//public class FaceRecogResult {
//    @JsonProperty("source_id")
//    private String sourceId; // 含下划线的混合值，用String避免Long溢出
//    private String mode;
//    @JsonProperty("frame_id")
//    private Integer frameId;
//    @JsonProperty("t_capture_ms")
//    private Long tCaptureMs;
//    @JsonProperty("img_w")
//    private Integer imgW;
//    @JsonProperty("img_h")
//    private Integer imgH;
//    private List<Face> faces;
//    private Perf perf;
//    private List<Person> persons;
//    @JsonProperty("frame_width")
//    private Integer frameWidth;
//    @JsonProperty("frame_height")
//    private Integer frameHeight;
//}
//
//// 人脸实体 - 对应faces数组元素
//@Data
//@NoArgsConstructor
//@AllArgsConstructor
//public class Face {
//    @JsonProperty("track_id")
//    private Integer trackId;
//    private Double confidence;
//    @JsonProperty("bbox_px")
//    private List<Integer> bboxPx;
//    @JsonProperty("landmarks_px")
//    private List<List<Integer>> landmarksPx;
//    @JsonProperty("is_live")
//    private Boolean isLive;
//    @JsonProperty("liveness_score")
//    private Double livenessScore;
//    private String name;
//    private Double similarity;
//    @JsonProperty("is_same_person")
//    private Object isSamePerson; // 兼容null值
//    private Debug debug;
//    private List<Integer> bbox;
//}
//
//// 调试实体 - 对应face中的debug对象
//@Data
//@NoArgsConstructor
//@AllArgsConstructor
//public class Debug {
//    private String embedding;
//    @JsonProperty("space_id")
//    private String spaceId;
//    private String engine;
//    @JsonProperty("probe_variant")
//    private String probeVariant;
//    @JsonProperty("min_sharpness_used")
//    private Double minSharpnessUsed;
//    @JsonProperty("face_size_px")
//    private Integer faceSizePx;
//    @JsonProperty("is_small_face")
//    private Boolean isSmallFace;
//    @JsonProperty("yaw_deg")
//    private Double yawDeg;
//    @JsonProperty("yaw_bin")
//    private String yawBin;
//    @JsonProperty("threshold_used")
//    private Double thresholdUsed;
//    @JsonProperty("min_margin_used")
//    private Double minMarginUsed;
//    @JsonProperty("pose_filtered_primary")
//    private Boolean poseFilteredPrimary;
//    @JsonProperty("pose_bins_primary")
//    private List<String> poseBinsPrimary;
//    @JsonProperty("searched_variants")
//    private List<String> searchedVariants;
//    @JsonProperty("fallback_used")
//    private Boolean fallbackUsed;
//    @JsonProperty("top1_person_id")
//    private String top1PersonId;
//    @JsonProperty("top1_score")
//    private Double top1Score;
//    @JsonProperty("top2_score")
//    private Double top2Score;
//    private Double margin;
//    private Boolean predicted;
//    @JsonProperty("match_template")
//    private String matchTemplate;
//}
//
//// 性能实体 - 对应perf对象
//@Data
//@NoArgsConstructor
//@AllArgsConstructor
//public class Perf {
//    @JsonProperty("det_ms")
//    private Double detMs;
//    @JsonProperty("trk_ms")
//    private Double trkMs;
//    @JsonProperty("enc_ms")
//    private Double encMs;
//    @JsonProperty("total_ms")
//    private Double totalMs;
//}
//
//// 人体实体 - 对应persons数组元素
//@Data
//@NoArgsConstructor
//@AllArgsConstructor
//public class Person {
//    @JsonProperty("bbox_px")
//    private List<Integer> bboxPx;
//    private Double confidence;
//    private List<Integer> bbox;
//}
