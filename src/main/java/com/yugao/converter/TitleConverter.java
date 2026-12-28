package com.yugao.converter;

import com.yugao.domain.file.UploadSize;
import com.yugao.domain.title.Title;
import com.yugao.dto.title.AddTitleDTO;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.vo.title.SimpleTitleVO;
import com.yugao.vo.title.TitleVO;

public class TitleConverter {

    public static TitleVO toTitleVO(Title title){
        return toTitleVO(title, title.uploadSize());
    }

    /** size 是有了它能传多大：等级要算上下面几级的，见 UploadSettings.byLevel */
    public static TitleVO toTitleVO(Title title, UploadSize size){

        TitleVO titleVO = new TitleVO();
        titleVO.setId(title.getId());
        titleVO.setName(title.getName());
        titleVO.setDescription(title.getDescription());
        titleVO.setConditionType(title.getConditionType());
        titleVO.setConditionValue(title.getConditionValue());
        titleVO.setIconUrl(title.getIconUrl());
        titleVO.setEffect(title.getEffect());
        titleVO.setImageMb(size.imageMb());
        titleVO.setFileMb(size.fileMb());
        titleVO.setSpaceMb(size.spaceMb());
        titleVO.setBuildin(title.getBuildin());
        return titleVO;
    }

    public static SimpleTitleVO toSimpleTitleVO(Title title){
        SimpleTitleVO simpleTitleVO = new SimpleTitleVO();
        if (title == null) {
            return simpleTitleVO;
        }
        simpleTitleVO.setId(title.getId());
        simpleTitleVO.setTitleName(title.getName());
        simpleTitleVO.setTitleDesc(title.getDescription());
        simpleTitleVO.setConditionType(title.getConditionType());
        simpleTitleVO.setIconUrl(title.getIconUrl());
        simpleTitleVO.setEffect(title.getEffect());
        return simpleTitleVO;
    }

    public static Title toTitle(AddTitleDTO dto){
        Title title = new Title();
        title.setName(dto.getName().trim());
        title.setDescription(dto.getDescription() == null ? "" : dto.getDescription().trim());
        title.setConditionType(dto.getConditionType() != null ? dto.getConditionType()
                : dto.getConditionValue() == null ? TitleConditionTypeEnum.SYSTEM : TitleConditionTypeEnum.EXP);
        title.setConditionValue(dto.getConditionValue());
        title.setIconUrl(dto.getIconUrl());
        title.setEffect(dto.getEffect());
        return title;
    }

}
