package com.neuedu.eldercare.platform;

/**
 * 业务异常：携带 HTTP 状态码和面向用户的中文提示信息。
 *
 * <p>服务层抛出的所有业务错误统一使用本异常，最终由
 * 全局异常处理器（{@code controller.ApiExceptionHandler}）转换成对应的 HTTP 响应。
 */
public class ApiException extends RuntimeException {

    /** HTTP 状态码，例如 400（参数错误）、401（未登录）、404（不存在）、409（冲突）、429（限流）。 */
    public final int status;

    /**
     * 构造业务异常。
     *
     * @param status  HTTP 状态码
     * @param message 提示信息（可直接展示给用户）
     */
    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }
}
