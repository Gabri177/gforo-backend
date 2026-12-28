package com.yugao.controller.title;

import com.yugao.util.security.SecurityUtils;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.title.AddTitleDTO;
import com.yugao.dto.title.UpdateTitleDTO;
import com.yugao.result.ResultFormat;
import com.yugao.service.business.title.TitleBusinessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/title")
@RequiredArgsConstructor
public class TitleController {

    private final TitleBusinessService titleBusinessService;
    private final AutoBadges autoBadges;

    @PreAuthorize("hasAnyAuthority('title:list:own')")
    @GetMapping("/my")
    public ResponseEntity<ResultFormat> getMyTitles() {

        return titleBusinessService.getUserTitleList(null);
    }

    @PreAuthorize("hasAnyAuthority('title:update:own')")
    @PutMapping("/my/{titleId}")
    public ResponseEntity<ResultFormat> setMyTitle(
            @PathVariable Long titleId) {

        return titleBusinessService.setUserTitle(titleId);
    }

    /** 别人主页上的勋章，登录了就能看 */
    @GetMapping("/user/{userId}")
    public ResponseEntity<ResultFormat> getUserTitles(
            @PathVariable Long userId) {

        return titleBusinessService.getUserTitleList(userId);
    }

    /** 还没得到的自动徽章，和现在做到多少 */
    @GetMapping("/goals")
    public ResponseEntity<ResultFormat> goals() {
        return ResultResponse.success(autoBadges.goals(SecurityUtils.mustGetLoginUserId()));
    }

    @GetMapping("/exp-levels")
    public ResponseEntity<ResultFormat> getExpTitleLevels() {

        return titleBusinessService.getExpTitleList();
    }


    @PreAuthorize("hasAnyAuthority('title:list:any')")
    @GetMapping("/list")
    public ResponseEntity<ResultFormat> getTitleListWithoutExp() {

        return titleBusinessService.getTitleListWithoutExp();
    }

    /** 所有称号，包括等级，还有各有多少人有 */
    @PreAuthorize("hasAnyAuthority('title:list:any')")
    @GetMapping("/all")
    public ResponseEntity<ResultFormat> getAllTitles() {

        return titleBusinessService.getAllTitles();
    }

    /** 谁有这个称号；填了 keyword 就是按名字找人，看看有没有 */
    @PreAuthorize("hasAnyAuthority('title:user-info:any')")
    @GetMapping("/{titleId}/people")
    public ResponseEntity<ResultFormat> getTitlePeople(
            @PathVariable Long titleId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer currentPage,
            @RequestParam(defaultValue = "20") Integer pageSize) {

        return titleBusinessService.getTitlePeople(titleId, keyword, Math.max(1, currentPage), Math.max(1, Math.min(pageSize, 50)));
    }

    @Logged(AdminActionEnum.TITLE_UPDATE)
    @PreAuthorize("hasAnyAuthority('title:update:any')")
    @PutMapping("/update")
    public ResponseEntity<ResultFormat> updateTitle(
            @Validated @RequestBody UpdateTitleDTO dto
    ) {

        return titleBusinessService.updateTitle(dto);
    }

    @Logged(AdminActionEnum.TITLE_DELETE)
    @PreAuthorize("hasAnyAuthority('title:delete:any')")
    @DeleteMapping("/{titleId}")
    public ResponseEntity<ResultFormat> deleteTitle(
            @PathVariable Long titleId) {

        return titleBusinessService.deleteTitle(titleId);
    }

    @Logged(AdminActionEnum.TITLE_GRANT)
    @PreAuthorize("hasAnyAuthority('title:grant:any')")
    @PutMapping("/grant/{userId}/{titleId}")
    public ResponseEntity<ResultFormat> grantTitle(
            @PathVariable Long userId,
            @PathVariable Long titleId) {

        return titleBusinessService.grantTitle(userId, titleId);
    }

    /** 收回，不通知对方 */
    @Logged(AdminActionEnum.TITLE_REVOKE)
    @PreAuthorize("hasAnyAuthority('title:grant:any')")
    @DeleteMapping("/grant/{userId}/{titleId}")
    public ResponseEntity<ResultFormat> revokeTitle(
            @PathVariable Long userId,
            @PathVariable Long titleId) {

        return titleBusinessService.revokeTitle(userId, titleId);
    }

    @Logged(AdminActionEnum.TITLE_ADD)
    @PreAuthorize("hasAnyAuthority('title:add:any')")
    @PostMapping("/add")
    public ResponseEntity<ResultFormat> addTitle(
            @Validated @RequestBody AddTitleDTO dto
            ) {

        return titleBusinessService.addTitle(dto);
    }
}
