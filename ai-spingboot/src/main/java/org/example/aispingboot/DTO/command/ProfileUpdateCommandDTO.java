package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

// 个人资料更新请求
@Data
public class ProfileUpdateCommandDTO {
    @Size(max = 50, message = "昵称不能超过50个字符")
    private String nickname;

    @Size(max = 50, message = "角色标签不能超过50个字符")
    private String role;

    @Size(max = 50, message = "身份不能超过50个字符")
    private String identity;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    @Size(max = 20, message = "手机号不能超过20个字符")
    private String phone;

    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱不能超过100个字符")
    private String email;

    @Size(max = 20, message = "对话风格不能超过20个字符")
    private String consultationMode;

    private Boolean reminder;

    private Boolean anonymous;
}
