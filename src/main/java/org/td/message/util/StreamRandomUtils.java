package org.td.message.util;

import java.util.Random;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 随机生成字符工具类
 * @since : 2025-07-31
 */
public class StreamRandomUtils {

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final Random random = new Random();

    public static String generateRandomString(int length) {
        return random.ints(length, 0, CHARACTERS.length())
            .mapToObj(CHARACTERS::charAt)
            .collect(StringBuilder::new, StringBuilder::append, StringBuilder::append)
            .toString();
    }
}
