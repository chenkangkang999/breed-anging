package com.neuedu.eldercare.controller;

import static com.neuedu.eldercare.dao.Database.map;

import com.neuedu.eldercare.ApiException;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 全局异常处理器：统一把业务异常、参数错误与数据库冲突转换为
 * 对应状态码与中文提示的 JSON 响应。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** 处理业务异常，返回对应状态码与中文提示。 */
    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> business(ApiException e) {
        return ResponseEntity.status(e.status).body(map("message", e.getMessage()));
    }

    /** 处理请求体解析 / 参数类型错误，统一返回 400。 */
    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<?> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(map("message", "请求参数格式不正确"));
    }

    /** 处理数据库冲突 / 字段超限，统一返回 409。 */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> database(DataAccessException e) {
        return ResponseEntity.status(409).body(map("message", "数据发生冲突或输入超出字段限制，请刷新后重试"));
    }
}
