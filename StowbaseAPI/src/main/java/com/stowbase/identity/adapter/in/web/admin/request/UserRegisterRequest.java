package com.stowbase.identity.adapter.in.web.admin.request;

import com.stowbase.identity.user.entity.User;
import com.stowbase.identity.user.enums.RoleType;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.hibernate.validator.constraints.CodePointLength;
import org.springframework.web.multipart.MultipartFile;

/**
 * bean validation만 갖는 순수 DTO — 국가코드/전화번호 정규화·동반 필수 검증은 application AdminRegisterUserCommand 소유.
 */
@Getter
@AllArgsConstructor
public class UserRegisterRequest {
    @NotBlank
    @Schema(title = "Account email", description = "Sign-in email address for the Stowbase account.")
    private String ui; // userId

    @NotBlank
    @Schema(
            title = "Password",
            description =
                    "Account password: 8–64 characters, including uppercase and lowercase letters, a number and a symbol.")
    private String encPwd; // encPwd

    @NotBlank
    @CodePointLength(
            min = 1,
            max = User.USER_NAME_MAX_LENGTH,
            message = "{jakarta.validation.constraints.Size.message}")
    @Schema(
            title = "Display name",
            description = "Name that Stowbase displays for this user.",
            maxLength = User.USER_NAME_MAX_LENGTH)
    private String un; // userName

    @PositiveOrZero
    @Schema(
            title = "Storage quota (bytes)",
            description =
                    "Total storage allowance for this user in bytes. USER accounts require a positive quota; ADMIN-only accounts use no user quota.")
    private Long tq; // totalQuotaByte

    @NotEmpty
    @ArraySchema(
            arraySchema =
                    @Schema(
                            title = "Account roles",
                            description =
                                    "Add USER and/or ADMIN for this account. Tenant-admin APIs do not assign SUPER_ADMIN or ANONYMOUS."),
            schema =
                    @Schema(
                            title = "Account role",
                            description = "USER or ADMIN. Tenant-admin APIs do not grant SUPER_ADMIN or ANONYMOUS."))
    private List<RoleType> roles; // 부여할 역할 전부(USER·ADMIN, 쉼표 구분)

    @Schema(title = "Profile image file", description = "Choose a local image to use as the user's profile picture.")
    private MultipartFile pif; // profileImageFile

    @Schema(
            title = "Country calling code",
            description = "Country calling code for the phone number. Send this together with pn, or omit both.")
    private String ct; // countryCode

    @Schema(
            title = "Phone number",
            description = "User's phone number. Send this together with the country calling code ct, or omit both.")
    private String pn; // phoneNumber
}
