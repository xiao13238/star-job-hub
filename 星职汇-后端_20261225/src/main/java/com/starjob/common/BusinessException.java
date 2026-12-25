package com.starjob.common;

/**
 * 业务异常：报名超时、重复报名、岗位下架、不符合要求、无权限审核等
 */
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(String message) {
        super(message);
        this.code = ResultCode.BIZ_ERROR.getCode();
    }

    public BusinessException(ResultCode rc, String message) {
        super(message);
        this.code = rc.getCode();
    }

    public int getCode() {
        return code;
    }
}
