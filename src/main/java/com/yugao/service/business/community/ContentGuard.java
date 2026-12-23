package com.yugao.service.business.community;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** 发言前看有没有过滤词。发得太快、内容重复由 {@link com.yugao.service.limiter.Limits} 管。 */
@Component
@RequiredArgsConstructor
public class ContentGuard {

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Mn}]");
    private static final Pattern LATIN = Pattern.compile("[\\x20-\\x7e]+");

    private final CommunitySettings settings;

    /** 有过滤词就报错，并告诉对方是哪个词，方便改。 */
    public void words(String... texts) {
        String found = find(settings.words(), texts);
        if (found != null)
            throw new BusinessException(ResultCodeEnum.WORD_NOT_ALLOWED, Map.of("word", found));
    }

    static String find(List<String> words, String... texts) {
        for (String text : texts) {
            if (text == null || text.isBlank())
                continue;
            // 全角换半角，去掉看不见的字符
            String plain = INVISIBLE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("").toLowerCase(Locale.ROOT);
            // 中文词中间夹空格、标点也算；英文词要整个词才算，不然会误伤
            StringBuilder dense = new StringBuilder();
            plain.codePoints().filter(Character::isLetterOrDigit).forEach(dense::appendCodePoint);
            for (String word : words) {
                String low = Normalizer.normalize(word, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
                if (low.isEmpty())
                    continue;
                boolean hit;
                if (LATIN.matcher(low).matches()) {
                    hit = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(low) + "(?![a-z0-9])").matcher(plain).find();
                } else {
                    StringBuilder key = new StringBuilder();
                    low.codePoints().filter(Character::isLetterOrDigit).forEach(key::appendCodePoint);
                    hit = key.length() > 0 && dense.indexOf(key.toString()) >= 0;
                }
                if (hit)
                    return word;
            }
        }
        return null;
    }
}
