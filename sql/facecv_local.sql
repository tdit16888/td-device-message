/*
 Navicat Premium Dump SQL

 Source Server         : 58.247.91.118
 Source Server Type    : MySQL
 Source Server Version : 80044 (8.0.44-0ubuntu0.24.04.2)
 Source Host           : 58.247.91.118:3306
 Source Schema         : facecv_local

 Target Server Type    : MySQL
 Target Server Version : 80044 (8.0.44-0ubuntu0.24.04.2)
 File Encoding         : 65001

 Date: 11/06/2026 19:01:46
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for tasks
-- ----------------------------
DROP TABLE IF EXISTS `tasks`;
CREATE TABLE `tasks`  (
  `id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `type` enum('DETECTION','RECOGNITION','VERIFICATION') CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `source` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `config` json NOT NULL,
  `status` enum('PENDING','RUNNING','PAUSED','STOPPED','FAILED','COMPLETED') CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_by` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NOT NULL,
  `started_at` datetime NULL DEFAULT NULL,
  `paused_at` datetime NULL DEFAULT NULL,
  `stopped_at` datetime NULL DEFAULT NULL,
  `completed_at` datetime NULL DEFAULT NULL,
  `error_message` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
  `error_details` json NULL,
  `frames_processed` int NULL DEFAULT NULL,
  `faces_detected` int NULL DEFAULT NULL,
  `faces_recognized` int NULL DEFAULT NULL,
  `current_fps` float NULL DEFAULT NULL,
  `last_update` datetime NULL DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `ix_tasks_type`(`type` ASC) USING BTREE,
  INDEX `ix_tasks_status`(`status` ASC) USING BTREE,
  INDEX `idx_task_status_type`(`status` ASC, `type` ASC) USING BTREE,
  INDEX `idx_task_created_at`(`created_at` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of tasks
-- ----------------------------

-- ----------------------------
-- Table structure for td_camera_task
-- ----------------------------
DROP TABLE IF EXISTS `td_camera_task`;
CREATE TABLE `td_camera_task`  (
  `camera_task_id` int NOT NULL AUTO_INCREMENT COMMENT '摄像头任务ID',
  `camera_id` bigint NOT NULL COMMENT '摄像头ID',
  `camera_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `server_id` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT 'websocket服务ID',
  `task_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '任务ID(关联face项目任务管理的任务ID)',
  `task_name` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '任务名称',
  `task_type` varchar(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '任务类型0人脸识别1人脸检测2目标检测',
  `task_children_type` varchar(12) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '任务子类型 0考勤统计1人员活动进出统计2访客统计',
  `task_status` tinyint(1) NULL DEFAULT 0 COMMENT '任务状态0关闭1开启',
  `classes` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '筛选类别',
  `rule_ids` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '规则ID',
  `task_rules` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '任务规则',
  `stream_id` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `create_by` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '创建人',
  `update_time` datetime NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
  `update_by` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '修改人',
  PRIMARY KEY (`camera_task_id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 20 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of td_camera_task
-- ----------------------------
INSERT INTO `td_camera_task` VALUES (17, 2046864709348532226, 'rtsp://admin:admin123456@192.168.0.108', NULL, NULL, '测', '2', NULL, 0, NULL, 'rule_a686d919,rule_1a5df9f8,rule_e14d2909,rule_d302a6ee', '[{\"config\":{\"points\":[[394,90.34375],[557,90.34375],[557,187.34375],[394,187.34375]],\"threshold\":1},\"enabled\":true,\"name\":\"zone-rule\",\"rule_id\":\"rule_a686d919\",\"type\":\"zone_counting\"},{\"config\":{\"points\":[[342,129.34375],[448,125.34375],[448,125.34375],[437,200.34375],[437,200.34375],[335,197.34375],[335,197.34375],[342,129.34375]],\"threshold\":1},\"enabled\":true,\"name\":\"zone-rule\",\"rule_id\":\"rule_1a5df9f8\",\"type\":\"zone_counting\"},{\"config\":{\"points\":[[275,255.34375],[469,254.34375]],\"direction\":\"both\"},\"enabled\":true,\"name\":\"line-rule\",\"rule_id\":\"rule_e14d2909\",\"type\":\"line_crossing\"},{\"config\":{\"points\":[[317,310.34375],[440,312.34375]],\"direction\":\"both\"},\"enabled\":true,\"name\":\"line-rule\",\"rule_id\":\"rule_d302a6ee\",\"type\":\"line_crossing\"}]', NULL, '2026-04-22 16:18:58', NULL, '2026-04-23 16:54:14', NULL);
INSERT INTO `td_camera_task` VALUES (18, 2046864709348532226, 'rtsp://admin:admin123456@192.168.0.108', NULL, NULL, '你来找找看', '0', '0', 0, NULL, NULL, NULL, NULL, '2026-04-22 16:23:21', NULL, '2026-05-22 17:33:21', NULL);
INSERT INTO `td_camera_task` VALUES (19, 2046864709348532226, 'rtsp://admin:admin123456@192.168.0.108', NULL, NULL, '1', '2', NULL, 0, NULL, NULL, NULL, NULL, '2026-04-23 09:52:09', NULL, NULL, NULL);

SET FOREIGN_KEY_CHECKS = 1;
