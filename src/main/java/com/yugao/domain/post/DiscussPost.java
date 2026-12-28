package com.yugao.domain.post;

import com.yugao.enums.PlayKindEnum;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.StatusEnum;
import lombok.Data;

import java.util.Date;

@Data
@TableName("discuss_post")
public class DiscussPost {
    //`id` INT(11) NOT NULL AUTO_INCREMENT,
    //`user_id` VARCHAR(45) DEFAULT NULL,
    //`title` VARCHAR(100) DEFAULT NULL,
    //`content` TEXT,
    //`type` INT(11) DEFAULT NULL COMMENT '0-普通 1-置顶',
    //`status` INT(11) DEFAULT NULL COMMENT '0-正常 1-精华 2-拉黑',
    //`create_time` TIMESTAMP NULL DEFAULT NULL,
    //`comment_count` int(11) DEFAULT NULL,
    //`score` DOUBLE DEFAULT NULL,

    @TableId(type = IdType.AUTO)
    private Long id; // 帖子Id

    private Long userId; // 发帖人Id

    private String title;

    private String content;

    private Integer type; // 帖子类型，0-普通，1-置顶 2-精华 3-置顶 + 精华

    private StatusEnum status; // 帖子状态，0-正常, 1-删除

    private Date createTime;

    private Double score;

    private Long boardId; // 板块Id
    private Date lastReplyTime; // 最近一次回复，没人回复时等于发帖时间
    private Long lastReplyUserId;

    /** 下面几样只能单独改，更新整条时不写，免得把别人刚改的盖回去。管理员删的才有这两样 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Date deleteTime;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Long deleteBy;
    /** 锁上以后不能再回复 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Boolean locked;

    /** 是哪种玩法，空就是普通帖子 */
    private PlayKindEnum play;

    /** 时间胶囊才有：当初是什么时候写的 */
    private Date writtenTime;
    /** 是哪个令牌代发的，自己发的是空的 */
    private String via;

    public static DiscussPost createGhostDiscusspost() {
        DiscussPost discussPost = new DiscussPost();
        discussPost.setId(-1L);
        discussPost.setUserId(-1L);
        discussPost.setTitle("Ghost");
        discussPost.setContent("Ghost Post, The post has been deleted...");
        discussPost.setType(0);
        discussPost.setStatus(StatusEnum.DELETED);
        discussPost.setCreateTime(new Date());
        discussPost.setScore(0.0);
        return discussPost;
    }
}
