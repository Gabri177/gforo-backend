package com.yugao.vo.system;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class MailTestResultVO {
    private Boolean success;
    private String message;
}
