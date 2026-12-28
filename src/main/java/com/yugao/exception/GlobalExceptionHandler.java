package com.yugao.exception;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.beans.TypeMismatchException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import com.baomidou.mybatisplus.core.exceptions.MybatisPlusException;
import com.yugao.controller.open.OpenErrors;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.util.common.ErrorParseUtil;
import org.apache.ibatis.exceptions.PersistenceException;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // 业务异常处理
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ResultFormat> handleBusinessException(BusinessException e) {
        return ResultResponse.error(e.getResultCode(), e.getData());
    }
    // 系统异常处理
    @ExceptionHandler(SystemException.class)
    public ResponseEntity<ResultFormat> handleSystemException(SystemException e) {
        log.error("SystemException", e);
        return ResultResponse.error(e.getResultCode());
    }

    // SQL异常处理
    @ExceptionHandler({SQLException.class, MybatisPlusException.class,
            DuplicateKeyException.class, PersistenceException.class,
            DuplicateKeyException.class,
            SQLIntegrityConstraintViolationException.class,
            DataIntegrityViolationException.class,
            InvalidDataAccessApiUsageException.class,
            InvalidDataAccessResourceUsageException.class,
            QueryTimeoutException.class,
            TransientDataAccessResourceException.class,
            TypeMismatchDataAccessException.class})
    public ResponseEntity<ResultFormat> handleSQLException(Exception e) {
        // 解析错误信息 修改错误信息需要修改ErrorParse类
        String message = ErrorParseUtil.parseDuplicateEntryMessage(e.getMessage());
        if (e.getMessage().contains("Duplicate entry")) {
            if (e.getMessage().contains("uniq_username"))
                return ResultResponse.error(ResultCodeEnum.SQL_USERNAME_EXIST);
            else if (e.getMessage().contains("uniq_email"))
                return ResultResponse.error(ResultCodeEnum.SQL_EMAIL_EXIST);
        }
        log.error("SQLException", e);
        return ResultResponse.error(ResultCodeEnum.SQL_EXCEPTION);
    }

    // 事务异常处理
    @ExceptionHandler({TransactionSystemException.class, UnexpectedRollbackException.class})
    public ResponseEntity<ResultFormat> handleTransactionException(Exception e) {
        log.error("TransactionException", e);
        return ResultResponse.error(ResultCodeEnum.SQL_TRANSACTION_ERROR);
    }

    // 认证异常处理
    @ExceptionHandler({org.springframework.security.access.AccessDeniedException.class})
    public ResponseEntity<ResultFormat> handleAccessDeniedException(Exception e) {
        return ResultResponse.error(ResultCodeEnum.NO_PERMISSION);
    }

    // 一次请求装不下，在进入接口之前就被拦下了。不是这个人不能传，是要一块一块传
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleUploadTooLarge(HttpServletRequest request) {
        if (OpenErrors.covers(request.getRequestURI()))
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(OpenErrors.needsPieces());
        return ResultResponse.error(ResultCodeEnum.FILE_NEEDS_PIECES);
    }

    // 看视频时拖进度、上传到一半不传了，浏览器会断开连接。这不是错误，也没有人在等回答
    @ExceptionHandler({org.apache.catalina.connector.ClientAbortException.class, org.springframework.web.context.request.async.AsyncRequestNotUsableException.class})
    public void handleClientGone() {
    }

    // 没有这个地址
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Void> handleNoSuchAddress() {
        return ResponseEntity.notFound().build();
    }

    // 对方发来的东西不对：少了参数、格式不对、方法不对
    @ExceptionHandler({ServletException.class, TypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ResultFormat> handleBadRequest(Exception e) {
        if (e.getCause() instanceof Error) log.error("UnknownException", e); // 内存不够这一类，外面包了一层
        else log.debug("BadRequest: {}", e.getMessage());
        return ResultResponse.error(e.getCause() instanceof Error ? ResultCodeEnum.UNKNOWN_EXCEPTION : ResultCodeEnum.INPUT_FORMAT_ERROR);
    }

    // 未知异常处理
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResultFormat> handleException(Exception e) {
        log.error("UnknownException", e);
        return ResultResponse.error(ResultCodeEnum.UNKNOWN_EXCEPTION);
    }

    // 参数校验异常处理
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ResponseEntity<ResultFormat> handleValidationExceptions(MethodArgumentNotValidException ex) {
        StringBuilder combindMsg = new StringBuilder(ResultCodeEnum.INPUT_FORMAT_ERROR.getMessage() + ": ");
        ex.getBindingResult().getFieldErrors().forEach(error ->
                combindMsg.append(error.getField())
                        .append(" ")
                        .append(error.getDefaultMessage())
                        .append("; ")
        );
        if (!combindMsg.isEmpty() && combindMsg.charAt(combindMsg.length() - 2) == ';') {
            combindMsg.setLength(combindMsg.length() - 2);
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                new ResultFormat(ResultCodeEnum.INPUT_FORMAT_ERROR,
                        combindMsg.toString()));
    }


}
