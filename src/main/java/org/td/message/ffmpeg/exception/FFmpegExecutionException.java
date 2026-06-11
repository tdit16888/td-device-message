package org.td.message.ffmpeg.exception;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : ffmpeg执行异常类
 * @since : 2025-08-28
 */
public class FFmpegExecutionException extends RuntimeException {

    public FFmpegExecutionException(String message) {
        super(message);
    }

    public FFmpegExecutionException(String message, Throwable cause) {
        super(message, cause);
    }

    public FFmpegExecutionException(Throwable cause) {
        super(cause);
    }

    public FFmpegExecutionException(String message, Throwable cause,
                                    boolean enableSuppression, boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}
