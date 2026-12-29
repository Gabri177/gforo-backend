package com.yugao.domain.email;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HtmlEmail {

    private String to;
    private String subject;
    /** 网页格式的正文 */
    private String content;
    /** 纯文字的正文。只有网页格式的信更容易被当成垃圾邮件，所以两样都带 */
    private String text;
}
