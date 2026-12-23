package com.yugao.service.business.board;

import com.yugao.domain.board.BoardCategory;
import com.yugao.dto.board.SaveCategoriesDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.board.BoardCategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BoardCategoryService {

    private final BoardCategoryMapper mapper;

    public List<BoardCategory> all() {
        return mapper.all();
    }

    /** 整份一起保存：顺序就是给的顺序，没给的就是删掉了，里面的板块变成没分类。 */
    @Transactional
    public List<BoardCategory> save(List<SaveCategoriesDTO.Item> items) {
        Set<String> names = new HashSet<>();
        for (SaveCategoriesDTO.Item item : items)
            if (!names.add(item.getName().trim().toLowerCase(Locale.ROOT)))
                throw new BusinessException(ResultCodeEnum.CATEGORY_NAME_TAKEN);
        Set<Long> kept = items.stream().map(SaveCategoriesDTO.Item::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        for (BoardCategory old : mapper.all()) {
            if (!kept.contains(old.getId())) {
                mapper.empty(old.getId());
                mapper.deleteById(old.getId());
            } else {
                // 两个分类互换名字时，中途会重名，先腾开
                old.setName("#" + old.getId());
                mapper.updateById(old);
            }
        }
        for (int i = 0; i < items.size(); i++) {
            BoardCategory category = new BoardCategory();
            category.setId(items.get(i).getId());
            category.setName(items.get(i).getName().trim());
            category.setSort(i);
            if (category.getId() == null)
                mapper.insert(category);
            else if (mapper.updateById(category) == 0)
                throw new BusinessException(ResultCodeEnum.CATEGORY_NOT_FOUND);
        }
        return mapper.all();
    }
}
