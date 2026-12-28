package com.yugao.mapper.post;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PostSearchMapper {

    /**
     * match 是给全文索引的，没有就是空的；strict 时每个词都要有。
     * shorts 是太短、索引里没有的词；whole 用来看标题里是不是正好有，都已经是 LIKE 的写法。
     */
    record Query(String match, boolean strict, List<String> shorts, String whole, List<Long> boards) {}

    String MATCH = """
            MATCH(title, content) AGAINST (#{q.match} <if test="q.strict">IN BOOLEAN MODE</if><if test="!q.strict">IN NATURAL LANGUAGE MODE</if>)
            """;
    String WHERE = """
            WHERE status != 0
            AND board_id IN <foreach collection="q.boards" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="q.match != ''">AND\s""" + MATCH + """
            </if>
            <foreach collection="q.shorts" item="word">AND (title LIKE #{word} OR content LIKE #{word})</foreach>
            """;

    // 最多找 5 秒，不让一次搜索拖住整个数据库
    @Select("<script>SELECT /*+ MAX_EXECUTION_TIME(5000) */ COUNT(*) FROM discuss_post " + WHERE + "</script>")
    long count(@Param("q") Query query);

    @Select("<script>SELECT /*+ MAX_EXECUTION_TIME(5000) */ id FROM discuss_post " + WHERE + """
            ORDER BY title LIKE #{q.whole} DESC,
            <if test="q.match != ''">""" + MATCH + """
            DESC,</if>
            create_time DESC, id DESC LIMIT #{from}, #{size}
            </script>""")
    List<Long> ids(@Param("q") Query query, @Param("from") long from, @Param("size") int size);
}
