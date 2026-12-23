package com.yugao.exception;

import com.yugao.enums.ResultCodeEnum;

public class BusinessException extends RuntimeException {

    private final ResultCodeEnum resultCodeEnum;
    private final transient Object data;

    public BusinessException() {
        this(ResultCodeEnum.BUSINESS_EXCEPTION, null);
    }

    public BusinessException(ResultCodeEnum resultCodeEnum) {
        this(resultCodeEnum, null);
    }

    /** data 会一起返回给前端，比如还要等几秒。 */
    public BusinessException(ResultCodeEnum resultCodeEnum, Object data) {
        super(resultCodeEnum.getMessage());
        this.resultCodeEnum = resultCodeEnum;
        this.data = data;
    }

    public Object getData() {
        return data;
    }

    public ResultCodeEnum getResultCode() {
        return resultCodeEnum;
    }
}

