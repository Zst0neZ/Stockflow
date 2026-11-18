package com.stockflow.backend.user;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateRolesRequest(
        @NotEmpty(message = "至少选择一个角色")
        @Size(max = 3, message = "最多选择三个角色")
        List<@NotNull(message = "角色不能为空")
                @Pattern(regexp = "admin|operator|viewer", message = "角色只能是 admin、operator 或 viewer")
                String> roles
) {
}
