package com.yugao.dto.permission;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class AddNewRoleDTO {

    @NotBlank(message = "Role name cannot be empty")
    @Size(max = 20, message = "Role name is too long")
    private String roleName;

    @Size(max = 100, message = "Role description is too long")
    private String roleDescription;

    private List<Long> permissionIds;

}
