package org.example.aispingboot.common;

import lombok.extern.slf4j.Slf4j;
import org.example.aispingboot.exception.BusinessException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobarExceptionHandler {
    // 处理参数校验异常
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<String> handlerException(MethodArgumentNotValidException e) {
        // 处理异常数据的处理
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        // 具体字段原因必须放进 msg（而非 data），否则前端通用文案会把它覆盖掉
        return Result.error(ResultCode.PARAM_ERROR.getCode(), message, null);
    }

    // 请求体缺失或 JSON 格式错误
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<String> handleMessageNotReadable(HttpMessageNotReadableException e) {
        return Result.error(ResultCode.PARAM_INVALID.getCode(), "请求体缺失或格式不正确", null);
    }

    // 缺少必填 query 参数
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<String> handleMissingParam(MissingServletRequestParameterException e) {
        return Result.error(ResultCode.PARAM_MISSING.getCode(), "缺少必要参数：" + e.getParameterName(), null);
    }

    // 路径/查询参数类型不匹配（如 id 传了非数字）
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<String> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return Result.error(ResultCode.PARAM_INVALID.getCode(), "参数格式不正确：" + e.getName(), null);
    }

    // 请求方法不支持
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<String> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return Result.error(ResultCode.METHOD_NOT_ALLOWED.getCode(), ResultCode.METHOD_NOT_ALLOWED.getMsg(), null);
    }

    // Content-Type 不支持
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<String> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        return Result.error(ResultCode.PARAM_ERROR.getCode(), "不支持的内容类型", null);
    }

    // 访问不存在的路径
    @ExceptionHandler(NoResourceFoundException.class)
    public Result<String> handleNoResourceFound(NoResourceFoundException e) {
        return Result.error(ResultCode.NOT_FOUND.getCode(), ResultCode.NOT_FOUND.getMsg(), null);
    }

    // 处理业务异常
    @ExceptionHandler(BusinessException.class)
    public Result<?> handleBusinessException(BusinessException e) {
        // 如果异样携带额外的数据
        if (e.getData() != null) {
            return Result.error(e.getCode(), e.getMessage(), e.getData());
        }
        return Result.error(e.getCode(), e.getMessage(), null);
    }

    // 兜底：未预期异常统一返回系统错误，堆栈只进日志，不回显给客户端
    @ExceptionHandler(Exception.class)
    public Result<String> handleUnexpectedException(Exception e) {
        log.error("未处理的异常", e);
        return Result.error(ResultCode.SYSTEM_ERROR.getCode(), ResultCode.SYSTEM_ERROR.getMsg(), null);
    }
}
