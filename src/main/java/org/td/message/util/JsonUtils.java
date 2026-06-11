package org.td.message.util;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.FormattingStyle;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.td.common.core.utils.MapstructUtils;
import reactor.netty.internal.util.MapUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : json处理工具类
 * @since : 2025-09-03
 */
public class JsonUtils extends JSONObject {

    public static String convertToJson(String input) {
        if (input == null || input.trim().isEmpty()) {
            return "{}";
        }
        // 移除最外层的大括号（如果存在）
        String content = input.trim();
        if (content.startsWith("{") && content.endsWith("}")) {
            content = content.substring(1, content.length() - 1).trim();
        }
        return "{" + parseContent(content.trim()) + "}";
    }
    private static String parseContent(String content) {
        StringBuilder result = new StringBuilder();
        boolean first = true;
        int i = 0;

        while (i < content.length()) {
            // 跳过空白字符和逗号
            while (i < content.length() &&
                (Character.isWhitespace(content.charAt(i)) || content.charAt(i) == ',')) {
                i++;
            }

            if (i >= content.length()) break;

            // 找到键名
            int keyStart = i;
            while (i < content.length() && content.charAt(i) != '=') {
                // 遇到嵌套结构时，需要跳过整个结构
                if (content.charAt(i) == '{' || content.charAt(i) == '[') {
                    i = skipNestedStructure(content, i);
                } else {
                    i++;
                }
            }

            if (i >= content.length()) break;

            String key = content.substring(keyStart, i).trim();
            if(key.contains("}")||key.contains(",")||key.contains("{")||key.contains("]")||key.contains("[")){
                key=key.replaceAll("}","")
                    .replaceAll(",","")
                    .replaceAll("\\{","")
                    .replaceAll("\\]","")
                    .replaceAll("\\[","").trim();
            }
            i++; // 跳过 '='

            // 添加逗号分隔符（除了第一个元素）
            if (!first) {
                result.append(",");
            }
            first = false;

            // 添加键名（带引号）
            result.append("\"").append(key).append("\":");

            // 找到值
            while (i < content.length() && Character.isWhitespace(content.charAt(i))) {
                i++;
            }

            if (i >= content.length()) {
                result.append("null");
                break;
            }

            char ch = content.charAt(i);
            if (ch == '[') {
                // 处理数组
                String arrayContent = extractArray(content, i);
                result.append(processArray(arrayContent));
                i += arrayContent.length();

                // 跳过数组结束后的逗号（如果存在）
                if (i < content.length() && content.charAt(i) == ',') {
                    i++;
                }
            } else if (ch == '{') {
                // 处理嵌套对象
                String objectContent = extractObject(content, i);
                result.append("{").append(parseContent(objectContent)).append("}");
                i += objectContent.length() + 2; // +2 to skip the closing '}' and '{'

                // 跳过对象结束后的逗号（如果存在）
                if (i < content.length() && content.charAt(i) == ',') {
                    i++;
                }
            } else {
                // 处理简单值
                int valueStart = i;
                while (i < content.length() &&
                    content.charAt(i) != ',' &&
                    content.charAt(i) != '}' &&
                    content.charAt(i) != ']') {
                    i++;
                }
                String value = content.substring(valueStart, i).trim();

                // 根据值的类型决定是否加引号
                result.append(formatValue(value));

                // 跳过值后的逗号（如果存在）
                if (i < content.length() && content.charAt(i) == ',') {
                    i++;
                }
            }
        }

        return result.toString();
    }

    private static int skipNestedStructure(String content, int startPos) {
        char startChar = content.charAt(startPos);
        char endChar = (startChar == '{') ? '}' : ']';
        int level = 1;
        int i = startPos + 1;

        while (i < content.length() && level > 0) {
            char c = content.charAt(i);
            if (c == startChar) {
                level++;
            } else if (c == endChar) {
                level--;
            }
            i++;
        }

        return i;
    }

    //    private static String parseContent(String content) {
//        StringBuilder result = new StringBuilder();
//        boolean first = true;
//        int i = 0;
//
//        while (i < content.length()) {
//            // 跳过空白字符
//
//            boolean whitespace = Character.isWhitespace(content.charAt(i));
//            System.out.println("whitespace:"+whitespace+content.charAt(i));
//            char c = content.charAt(i);
//            boolean isEmptyChar = (c == '\0');;
//            System.out.println("isoControl:"+isEmptyChar+content.charAt(i));
//            while ((i < content.length() && Character.isWhitespace(content.charAt(i))) || content.charAt(i) == ',') {
//                i++;
//            }
//
//            // 找到键名
//            int keyStart = i;
//            while (i < content.length() && content.charAt(i) != '=') {
//                i++;
//            }
//
//            if (i >= content.length()) break;
//
//            String key = content.substring(keyStart, i).trim();
//            i++; // 跳过 '='
//            System.out.println("key:"+key);
//            // 添加逗号分隔符（除了第一个元素）
//            if (!first) {
//                result.append(",");
//            }
//            first = false;
//
//            // 添加键名（带引号）
//            result.append("\"").append(key).append("\":");
//
//            // 找到值
//            while (i < content.length() && Character.isWhitespace(content.charAt(i))) {
//                i++;
//            }
//
//            if (i >= content.length()) {
//                result.append("null");
//                break;
//            }
//
//            char ch = content.charAt(i);
//            if (ch == '[') {
//                // 处理数组
//                String arrayContent = extractArray(content, i);
//                result.append(processArray(arrayContent));
//                i += arrayContent.length();
//            } else if (ch == '{') {
//                // 处理嵌套对象
//                String objectContent = extractObject(content, i);
//                result.append("{").append(parseContent(objectContent)).append("}");
//                i += objectContent.length();
//            } else {
//                // 处理简单值
//                int valueStart = i;
//                while (i < content.length() && content.charAt(i) != ',') {
//                    i++;
//                }
//                String value = content.substring(valueStart, i).trim();
//                i++; // 跳过逗号
//
//                // 根据值的类型决定是否加引号
//                result.append(formatValue(value));
//            }
//        }
//
//        return result.toString();
//    }
    private static String extractArray(String content, int startIndex) {
        int bracketCount = 1;
        int i = startIndex + 1;
        while (i < content.length() && bracketCount > 0) {
            if (content.charAt(i) == '[') {
                bracketCount++;
            } else if (content.charAt(i) == ']') {
                bracketCount--;
            }
            i++;
        }
        return content.substring(startIndex, i);
    }
    private static String extractObject(String content, int startIndex) {
        int braceCount = 1;
        int i = startIndex + 1;
        while (i < content.length() && braceCount > 0) {
            if (content.charAt(i) == '{') {
                braceCount++;
            } else if (content.charAt(i) == '}') {
                braceCount--;
            }
            i++;
        }
        // 返回内部内容，不包括最外层的 {}
        return content.substring(startIndex + 1, i - 2); // -1 是为了获取 } 前的位置，再 -1 是为了去掉 }
    }
//    private static String extractObject(String content, int startIndex) {
//        int braceCount = 1;
//        int i = startIndex + 1;
//        while (i < content.length() && braceCount > 0) {
//            if (content.charAt(i) == '{') {
//                braceCount++;
//            } else if (content.charAt(i) == '}') {
//                braceCount--;
//            }
//            i++;
//        }
//        // 移除最外层的大括号
//        return content.substring(startIndex + 1, i - 1);
//    }

    private static String processArray(String arrayStr) {
        // 空数组直接返回
        if ("[]".equals(arrayStr)) {
            return "[]";
        }

        // 移除外层中括号
        String content = arrayStr.substring(1, arrayStr.length() - 1).trim();

        if (content.isEmpty()) {
            return "[]";
        }

        StringBuilder result = new StringBuilder("[");
        boolean first = true;
        int i = 0;

        while (i < content.length()) {
            // 跳过空白字符和逗号
            while (i < content.length() && (Character.isWhitespace(content.charAt(i)) || content.charAt(i) == ',')) {
                if (content.charAt(i) == ',') {
                    first = false;
                }
                i++;
            }

            if (i >= content.length()) break;

            // 添加逗号分隔符
            if (!first) {
                result.append(",");
            } else {
                first = false;
            }

            char ch = content.charAt(i);
            if (ch == '{') {
                // 处理对象元素
                String objectContent = extractObject(content, i);
                result.append("{").append(parseContent(objectContent)).append("}");
                i += objectContent.length() + 2; // +2 for { and }
            } else if (ch == '[') {
                // 处理嵌套数组
                String nestedArray = extractArray(content, i);
                result.append(processArray(nestedArray));
                i += nestedArray.length();
            } else {
                // 处理简单值
                int valueStart = i;
                while (i < content.length() && content.charAt(i) != ',') {
                    i++;
                }
                String value = content.substring(valueStart, i).trim();
                result.append(formatValue(value));
            }
        }

        result.append("]");
        return result.toString();
    }

    private static String formatValue(String value) {
        if (value == null || value.isEmpty()) {
            return "null";
        } else if ("true".equalsIgnoreCase(value)) {
            return "true";
        } else if ("false".equalsIgnoreCase(value)) {
            return "false";
        } else if ("null".equalsIgnoreCase(value)) {
            return "null";
        } else if (value.matches("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?")) {
            // 数字值（包括科学计数法）
            return value;
        } else {
            // 字符串值需要加引号，并转义特殊字符
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
    }
}
