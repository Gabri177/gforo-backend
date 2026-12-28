package com.yugao.dto.permission;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class UpdateRolePermissionDTO {

    @NotNull(message = "Role ID cannot be null")
    private Long roleId;

    @NotBlank(message = "Role name cannot be blank")
    @Size(max = 20, message = "Role name is too long")
    private String roleName;

    @Size(max = 100, message = "Role description is too long")
    private String roleDescription;

    private List<Long> permissionIds;
}
