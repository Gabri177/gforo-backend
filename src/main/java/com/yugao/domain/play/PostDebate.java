package com.yugao.domain.play;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("post_debate")
public class PostDebate {

    @TableId(type = IdType.INPUT)
    private Long postId;
    private String sideA;
    private String sideB;
    /** null 是一直开着 */
    private Date deadline;
    private Date finishTime;

    public boolean isOver() {
        return deadline != null && !deadline.after(new Date());
    }
}
