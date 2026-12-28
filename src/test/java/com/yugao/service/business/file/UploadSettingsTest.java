package com.yugao.service.business.file;

import com.yugao.domain.file.UploadSize;
import com.yugao.domain.system.SystemSetting;
import com.yugao.domain.title.Title;
import com.yugao.dto.system.UploadLimitsDTO;
import com.yugao.dto.system.UploadLimitsDTO.Change;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.mapper.title.TitleMapper;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.vo.file.FileLimitVO;
import com.yugao.vo.file.NextLevelVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UploadSettingsTest {

    private static final long ME = 5, MB = 1024 * 1024;
    private static final int MOST = 1024;

    @Mock
    private SystemSettingMapper settings;
    @Mock
    private TitleMapper titles;
    @InjectMocks
    private UploadSettings uploads;

    private final Map<String, String> saved = new HashMap<>();
    private AdminNote note;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(uploads, "maxFileMb", MOST);
        saved.putAll(Map.of(UploadSettings.IMAGE, "10", UploadSettings.FILE, "50", UploadSettings.SPACE, "500"));
        when(settings.selectByIds(any())).thenAnswer(call -> saved.entrySet().stream()
                .filter(entry -> call.<Collection<?>>getArgument(0).contains(entry.getKey())).map(entry -> {
                    SystemSetting row = new SystemSetting();
                    row.setSettingKey(entry.getKey());
                    row.setSettingValue(entry.getValue());
                    return row;
                }).toList());
        titles(level(1, 0, size(null, 50, 500)), level(2, 100, size(null, 100, null)), level(3, 300, size(20, 80, 2000)),
                award(9, size(null, 300, null)));
        note = AdminNote.open();
    }

    @AfterEach
    void tearDown() {
        AdminNote.close();
    }

    private void titles(Title... all) {
        when(titles.selectWithLimits()).thenReturn(List.of(all));
        when(titles.selectWithLimitsForUpdate()).thenReturn(List.of(all));
    }

    private static UploadSize size(Integer image, Integer file, Integer space) {
        return new UploadSize(image, file, space);
    }

    private static Title level(long id, int exp, UploadSize size) {
        Title title = new Title();
        title.setId(id);
        title.setName("级" + id);
        title.setConditionType(TitleConditionTypeEnum.EXP);
        title.setConditionValue(exp);
        title.setImageMb(size.imageMb());
        title.setFileMb(size.fileMb());
        title.setSpaceMb(size.spaceMb());
        return title;
    }

    private static Title award(long id, UploadSize size) {
        Title title = level(id, 0, size);
        title.setConditionType(TitleConditionTypeEnum.SYSTEM);
        title.setConditionValue(null);
        return title;
    }

    private UploadLimitsDTO change(UploadSize start, Change... changes) {
        return new UploadLimitsDTO(uploads.view().version(), start, Arrays.asList(changes));
    }

    private static final UploadSize START = size(10, 50, 500);

    private void refused(ResultCodeEnum code, UploadLimitsDTO dto) {
        assertEquals(code, assertThrows(BusinessException.class, () -> uploads.save(dto, ME)).getResultCode());
        verify(titles, never()).updateUploadSize(anyLong(), any());
        verify(settings, never()).upsert(anyString(), anyString(), anyLong());
    }

    @Test
    void theLargestOfAllTitlesCountsForEachOfTheThree() {
        assertEquals(START, uploads.of(ME));
        when(titles.selectUploadSize(ME)).thenReturn(size(null, 300, 400));
        assertEquals(size(10, 300, 500), uploads.of(ME));
        // 数据库里写得再大，也不超过一次最多能传的
        when(titles.selectUploadSize(ME)).thenReturn(size(5000, 5000, 9000));
        assertEquals(size(MOST, MOST, 9000), uploads.of(ME));
    }

    @Test
    void anEmptyLevelFollowsTheOneBelowAndNoLevelGetsLess() {
        assertEquals(Map.of(1L, size(10, 50, 500), 2L, size(10, 100, 500), 3L, size(20, 100, 2000)), uploads.byLevel());
    }

    @Test
    void theNextLevelIsTheFirstThatGivesMoreForEachOfTheThree() {
        UploadSize mine = size(10, 100, 500);
        when(titles.selectAhead(ME, mine)).thenReturn(List.of(new TitleMapper.Ahead("三级", null, 100, 900, 200L),
                new TitleMapper.Ahead("四级", 10, 4000, null, 700L)));
        assertEquals(new FileLimitVO.Next(null, new NextLevelVO("四级", MOST * MB, 700), new NextLevelVO("三级", 900 * MB, 200)), uploads.next(ME, mine));
        // 已经是一次最多能传的了，后面写得再大也没有用
        UploadSize top = size(MOST, MOST, 500);
        when(titles.selectAhead(ME, top)).thenReturn(List.of(new TitleMapper.Ahead("四级", 4000, 4000, null, 700L)));
        assertEquals(new FileLimitVO.Next(null, null, null), uploads.next(ME, top));
    }

    @Test
    void savesOnlyWhatChangedAndNotesOldAndNewNumbers() {
        uploads.save(change(size(10, 60, 500), new Change(2L, null, 100, null), new Change(3L, 20, null, 2000)), ME);
        verify(titles).updateUploadSize(3L, size(20, null, 2000));
        verify(titles, never()).updateUploadSize(2L, size(null, 100, null));
        verify(settings).upsert(UploadSettings.FILE, "60", ME);
        assertEquals(List.of(Map.of("before", List.of(10, 50, 500), "after", List.of(10, 60, 500)),
                Map.of("name", "级3", "before", List.of(20, 80, 2000), "after", Arrays.asList(20, null, 2000))), note.getDetail().get("sizes"));
    }

    @Test
    void savingWithoutAChangeLeavesNoTrace() {
        uploads.save(change(START, new Change(2L, null, 100, null)), ME);
        verify(settings, never()).upsert(anyString(), anyString(), anyLong());
        assertTrue(note.isSkipped());
        assertNull(note.getDetail().get("sizes"));
    }

    @Test
    void somebodyElseChangedItFirst() {
        UploadLimitsDTO mine = change(size(10, 60, 500));
        titles(level(1, 0, size(null, 55, 500)));
        refused(ResultCodeEnum.UPLOAD_LIMITS_CHANGED, mine);
        // 少了一级也是有人改过
        UploadLimitsDTO again = change(size(10, 60, 500));
        titles();
        refused(ResultCodeEnum.UPLOAD_LIMITS_CHANGED, again);
    }

    @Test
    void refusesNumbersOutOfRangeAndUnknownTitles() {
        refused(ResultCodeEnum.UPLOAD_LIMIT_RANGE, change(size(10, null, 500)));
        refused(ResultCodeEnum.UPLOAD_LIMIT_RANGE, change(size(0, 50, 500)));
        refused(ResultCodeEnum.UPLOAD_LIMIT_RANGE, change(START, new Change(2L, null, MOST + 1, null)));
        refused(ResultCodeEnum.UPLOAD_LIMIT_RANGE, change(START, new Change(2L, null, null, UploadSettings.MAX_SPACE_MB + 1)));
        refused(ResultCodeEnum.PARAMETER_ERROR, change(START, new Change(77L, null, 1, null)));
        refused(ResultCodeEnum.PARAMETER_ERROR, change(START, new Change(2L, null, 1, null), new Change(2L, null, 2, null)));
    }

    @Test
    void aBrokenStartValueIsTheSmallestNotUnlimited() {
        saved.put(UploadSettings.FILE, "many");
        saved.remove(UploadSettings.SPACE);
        assertEquals(size(10, 1, 1), uploads.of(ME));
    }
}
